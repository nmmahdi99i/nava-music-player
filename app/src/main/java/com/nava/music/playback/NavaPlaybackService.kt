package com.nava.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.nava.music.MainActivity
import com.nava.music.NavaApplication
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.SmartPlaylistType
import com.nava.music.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NavaPlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var serviceCreatedAtMs: Long = 0L

    private val sessionCallback = object : MediaSession.Callback {
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            return serviceScope.future {
                buildResumptionMediaItems()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceCreatedAtMs = System.currentTimeMillis()

        val container = (application as NavaApplication).container

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // اتصال اکولایزر و تقویت باس به سشن صوتی پلیر
        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId != 0) {
            container.audioEffectsManager.attachToSession(player.audioSessionId)
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
                    container.audioEffectsManager.attachToSession(audioSessionId)
                }
            }
        })

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(sessionCallback)
            .build()

        registerBluetoothAutoPlayMonitor()
    }

    private fun registerBluetoothAutoPlayMonitor() {
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = manager

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                // نادیده گرفتن رویداد اولیه هنگام ساخت سرویس
                if (System.currentTimeMillis() - serviceCreatedAtMs < 1_800L) return
                val hasBluetoothOutput = addedDevices?.any { dev ->
                    dev.isSink && (
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                        )
                } == true

                if (!hasBluetoothOutput) return

                serviceScope.launch {
                    val container = (application as NavaApplication).container
                    val settings = container.settingsRepository.getCurrentSettings()
                    if (!settings.autoPlayOnBluetooth) return@launch

                    val player = mediaSession?.player ?: return@launch
                    if (player.isPlaying) return@launch

                    if (player.mediaItemCount > 0) {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        player.play()
                    } else {
                        val resumed = buildResumptionMediaItems()
                        if (resumed.mediaItems.isNotEmpty()) {
                            player.setMediaItems(
                                resumed.mediaItems,
                                resumed.startIndex,
                                resumed.startPositionMs
                            )
                            player.prepare()
                            player.play()
                        }
                    }
                }
            }
        }
        audioDeviceCallback = callback
        manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    private suspend fun buildResumptionMediaItems(): MediaSession.MediaItemsWithStartPosition {
        val container = (application as NavaApplication).container
        val allTracks = container.musicRepository.getTracksSnapshotForService()
        if (allTracks.isEmpty()) {
            return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
        }

        val saved = container.settingsRepository.getPersistedPlaybackState()
        val source = PlaybackSource(
            type = saved.sourceType,
            sourceId = saved.sourceId,
            sourceTitle = saved.sourceTitle
        )

        val sourceTracks = resolveSourceTracks(source, allTracks)
        val effectiveList = if (saved.lastTrackId != -1L && sourceTracks.any { it.id == saved.lastTrackId }) {
            sourceTracks
        } else {
            allTracks
        }

        val startIndex = when {
            saved.lastTrackId == -1L -> 0
            effectiveList.getOrNull(saved.lastQueueIndex)?.id == saved.lastTrackId -> saved.lastQueueIndex
            else -> effectiveList.indexOfFirst { it.id == saved.lastTrackId }.coerceAtLeast(0)
        }

        val targetTrack = effectiveList[startIndex]
        val safePos = saved.lastPositionMs.coerceIn(0L, targetTrack.durationMs.coerceAtLeast(0L))

        val mediaItems = withContext(Dispatchers.IO) {
            effectiveList.map { buildMediaItemForTrack(it) }
        }
        return MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, safePos)
    }

    private suspend fun resolveSourceTracks(
        source: PlaybackSource,
        fallbackAll: List<Track>
    ): List<Track> {
        val repo = (application as NavaApplication).container.musicRepository
        return try {
            when (source.type) {
                PlaybackSourceType.ALL_TRACKS -> fallbackAll
                PlaybackSourceType.FAVORITES -> repo.favoriteTracks.first()
                PlaybackSourceType.PLAYLIST -> {
                    val id = source.sourceId.toLongOrNull() ?: return fallbackAll
                    repo.observePlaylistTracks(id).first()
                }
                PlaybackSourceType.SMART_PLAYLIST -> {
                    val smart = SmartPlaylistType.fromKey(source.sourceId) ?: return fallbackAll
                    repo.observeSmartPlaylistTracks(smart).first()
                }
                PlaybackSourceType.FOLDER -> repo.observeFolderTracks(source.sourceId).first()
                PlaybackSourceType.SEARCH -> fallbackAll
            }.ifEmpty { fallbackAll }
        } catch (_: Throwable) {
            fallbackAll
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        audioDeviceCallback?.let { cb ->
            try {
                audioManager?.unregisterAudioDeviceCallback(cb)
            } catch (_: Throwable) {
            }
        }
        audioDeviceCallback = null
        audioManager = null

        (application as? NavaApplication)?.container?.audioEffectsManager?.release()

        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }
}
