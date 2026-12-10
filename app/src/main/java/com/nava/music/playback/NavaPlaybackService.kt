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
import android.os.PowerManager
import android.view.KeyEvent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.nava.music.MainActivity
import com.nava.music.NavaApplication
import com.nava.music.domain.model.PersistedPlaybackState
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.RepeatModeState
import com.nava.music.domain.model.SmartPlaylistType
import com.nava.music.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NavaPlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var serviceCreatedAtMs: Long = 0L
    private var isResumingFromSaved: Boolean = false
    private var isHydratingQueue: Boolean = false

    private val sessionCallback = object : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                .buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(playerCommands)
                .build()
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            acquireBriefWakeLock()
            return serviceScope.future {
                buildResumptionMediaItems()
            }
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            if (handleMediaButtonIntentIfPlay(intent)) {
                return true
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }

    private inner class ResumablePlayer(private val inner: ExoPlayer) : ForwardingPlayer(inner) {

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands()
                .buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            if (command == Player.COMMAND_PLAY_PAUSE || command == Player.COMMAND_PREPARE) {
                return true
            }
            return super.isCommandAvailable(command)
        }

        override fun play() {
            acquireBriefWakeLock()
            if (inner.mediaItemCount == 0) {
                resumeSavedSessionInstantOrAsync(autoPlay = true)
            } else {
                wakeAndPlay(inner)
            }
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) {
                acquireBriefWakeLock()
                if (inner.mediaItemCount == 0) {
                    resumeSavedSessionInstantOrAsync(autoPlay = true)
                    return
                }
                inner.volume = 1.0f
                if (inner.playbackState == Player.STATE_ENDED) {
                    inner.seekTo(inner.currentMediaItemIndex.coerceAtLeast(0), 0L)
                    inner.prepare()
                } else if (inner.playbackState == Player.STATE_IDLE) {
                    inner.prepare()
                }
            }
            super.setPlayWhenReady(playWhenReady)
        }

        override fun prepare() {
            if (inner.mediaItemCount == 0) {
                resumeSavedSessionInstantOrAsync(autoPlay = false)
            } else {
                super.prepare()
            }
        }
    }

    private fun acquireBriefWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nava:NotificationResume")
            lock.setReferenceCounted(false)
            lock.acquire(4_000L)
        } catch (_: Throwable) {
        }
    }

    private fun handleMediaButtonIntentIfPlay(intent: Intent?): Boolean {
        if (intent == null) return false
        val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
        if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN) {
            val isPlayAction = keyEvent.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                keyEvent.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                keyEvent.keyCode == KeyEvent.KEYCODE_HEADSETHOOK

            val player = exoPlayer
            if (isPlayAction && player != null) {
                acquireBriefWakeLock()
                if (player.mediaItemCount == 0) {
                    resumeSavedSessionInstantOrAsync(autoPlay = true)
                    return true
                } else if (!player.isPlaying) {
                    wakeAndPlay(player)
                    return true
                }
            }
        }
        return false
    }

    private fun wakeAndPlay(player: ExoPlayer) {
        player.volume = 1.0f
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(player.currentMediaItemIndex.coerceAtLeast(0), 0L)
            player.prepare()
        } else if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
            player.prepare()
        }
        player.play()
    }

    /**
     * بیدار شدن فوری همگام (زیر ۵ میلی‌ثانیه):
     * ابتدا آخرین آهنگ را مستقیم از کش حافظه و SharedPreferences روی ExoPlayer آماده و پخش می‌کند
     * تا سرویس بلافاصله وارد حالت Foreground شود، سپس بقیه صف را در پس‌زمینه بدون قطع صدا اضافه می‌کند.
     */
    private fun resumeSavedSessionInstantOrAsync(autoPlay: Boolean) {
        val player = exoPlayer ?: return
        val container = (application as NavaApplication).container
        val savedSync = container.settingsRepository.getPersistedPlaybackStateSync()

        // اگر آخرین سشن از بخش آهنگ‌های مخفی بوده، اول در لیست مخفی کش‌شده جستجو کن
        val quickPool = if (savedSync.sourceType == PlaybackSourceType.HIDDEN_TRACKS) {
            container.musicRepository.hiddenTracks.value
        } else {
            container.musicRepository.tracks.value
        }

        if (quickPool.isNotEmpty()) {
            val targetTrack = if (savedSync.lastTrackId != -1L) {
                quickPool.firstOrNull { it.id == savedSync.lastTrackId } ?: quickPool.first()
            } else {
                quickPool.first()
            }
            val safePos = savedSync.lastPositionMs.coerceIn(0L, targetTrack.durationMs.coerceAtLeast(0L))

            player.volume = 1.0f
            player.setMediaItem(buildQuickMediaItem(targetTrack), safePos)
            applyRepeatMode(player, savedSync.repeatMode)
            player.prepare()
            if (autoPlay) {
                player.play()
            }

            hydrateSurroundingQueueAsync(player, targetTrack, savedSync)
            return
        }

        // اگر کش حافظه خالی بود (یا لیست مخفی هنوز لود نشده بود)، بازیابی ناهمگام استاندارد اجرا می‌شود
        if (isResumingFromSaved) return
        isResumingFromSaved = true
        serviceScope.launch {
            try {
                val resumed = buildResumptionMediaItems()
                if (resumed.mediaItems.isNotEmpty()) {
                    val saved = container.settingsRepository.getPersistedPlaybackState()
                    player.volume = 1.0f
                    player.setMediaItems(
                        resumed.mediaItems,
                        resumed.startIndex,
                        resumed.startPositionMs
                    )
                    applyRepeatMode(player, saved.repeatMode)
                    player.prepare()
                    if (autoPlay) {
                        player.play()
                    }
                }
            } catch (_: Throwable) {
            } finally {
                isResumingFromSaved = false
            }
        }
    }

    private fun buildQuickMediaItem(track: Track): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUri)
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.contentUri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun hydrateSurroundingQueueAsync(
        player: ExoPlayer,
        anchorTrack: Track,
        saved: PersistedPlaybackState
    ) {
        if (isHydratingQueue) return
        isHydratingQueue = true
        serviceScope.launch {
            try {
                val container = (application as NavaApplication).container
                val allTracks = container.musicRepository.getTracksSnapshotForService()
                val source = PlaybackSource(saved.sourceType, saved.sourceId, saved.sourceTitle)
                val sourceTracks = resolveSourceTracks(source, allTracks)
                val effectiveList = when {
                    sourceTracks.any { it.id == anchorTrack.id } -> sourceTracks
                    allTracks.any { it.id == anchorTrack.id } -> allTracks
                    else -> return@launch
                }

                val targetIdx = effectiveList.indexOfFirst { it.id == anchorTrack.id }
                if (targetIdx < 0 || effectiveList.size <= 1) return@launch

                val beforeItems = withContext(Dispatchers.IO) {
                    if (targetIdx > 0) effectiveList.subList(0, targetIdx).map { buildMediaItemForTrack(it) }
                    else emptyList()
                }
                val afterItems = withContext(Dispatchers.IO) {
                    if (targetIdx + 1 < effectiveList.size) {
                        effectiveList.subList(targetIdx + 1, effectiveList.size).map { buildMediaItemForTrack(it) }
                    } else emptyList()
                }

                // تنها اگر هنوز همان آهنگ واحد در حال پخش است، آیتم‌های قبل و بعد را بدون وقفه اضافه کن
                if (player.mediaItemCount == 1 &&
                    player.currentMediaItem?.mediaId == anchorTrack.id.toString()
                ) {
                    if (beforeItems.isNotEmpty()) {
                        player.addMediaItems(0, beforeItems)
                    }
                    if (afterItems.isNotEmpty()) {
                        player.addMediaItems(player.mediaItemCount, afterItems)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                isHydratingQueue = false
            }
        }
    }

    private fun applyRepeatMode(player: ExoPlayer, mode: RepeatModeState) {
        player.repeatMode = when (mode) {
            RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            acquireBriefWakeLock()
        }
        return super.onStartCommand(intent, flags, startId)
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
        exoPlayer = player

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId != 0) {
            container.audioEffectsManager.attachToSession(player.audioSessionId)
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
                    container.audioEffectsManager.attachToSession(audioSessionId)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (player.volume < 0.99f) {
                        player.volume = 1.0f
                    }
                } else if (player.mediaItemCount > 0) {
                    persistServicePlayerSnapshot(player)
                }
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                    player.isPlaying &&
                    player.volume < 0.99f
                ) {
                    player.volume = 1.0f
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem != null) {
                    persistServicePlayerSnapshot(player)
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

        val resumablePlayer = ResumablePlayer(player)
        mediaSession = MediaSession.Builder(this, resumablePlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(sessionCallback)
            .build()

        registerBluetoothAutoPlayMonitor()
    }

    private fun persistServicePlayerSnapshot(player: ExoPlayer) {
        val currentItem = player.currentMediaItem ?: return
        val trackId = currentItem.mediaId.toLongOrNull() ?: return
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val queueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val container = (application as? NavaApplication)?.container ?: return

        // ذخیره همگام فوری برای بیدار شدن آنی سرویس
        val prevSync = container.settingsRepository.getPersistedPlaybackStateSync()
        val source = PlaybackSource(prevSync.sourceType, prevSync.sourceId, prevSync.sourceTitle)
        container.settingsRepository.mirrorPlaybackSessionSync(
            trackId = trackId,
            positionMs = positionMs,
            source = source,
            shuffleEnabled = prevSync.shuffleEnabled,
            repeatMode = prevSync.repeatMode,
            queueIndex = queueIndex
        )

        container.applicationScope.launch(Dispatchers.IO) {
            try {
                container.settingsRepository.savePlaybackSession(
                    trackId = trackId,
                    positionMs = positionMs,
                    source = source,
                    shuffleEnabled = prevSync.shuffleEnabled,
                    repeatMode = prevSync.repeatMode,
                    queueIndex = queueIndex
                )
            } catch (_: Throwable) {
            }
        }
    }

    private fun registerBluetoothAutoPlayMonitor() {
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = manager

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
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

                    val player = exoPlayer ?: return@launch
                    if (player.isPlaying) return@launch

                    acquireBriefWakeLock()
                    if (player.mediaItemCount > 0) {
                        wakeAndPlay(player)
                    } else {
                        resumeSavedSessionInstantOrAsync(autoPlay = true)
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
        val saved = container.settingsRepository.getPersistedPlaybackState()

        val source = PlaybackSource(
            type = saved.sourceType,
            sourceId = saved.sourceId,
            sourceTitle = saved.sourceTitle
        )

        val sourceTracks = resolveSourceTracks(source, allTracks)
        val effectiveList = when {
            saved.lastTrackId != -1L && sourceTracks.any { it.id == saved.lastTrackId } -> sourceTracks
            allTracks.isNotEmpty() -> allTracks
            else -> sourceTracks
        }
        if (effectiveList.isEmpty()) {
            return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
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
                PlaybackSourceType.FAVORITES -> repo.getFavoriteTracksSnapshot(fallbackAll)
                PlaybackSourceType.PLAYLIST -> {
                    val id = source.sourceId.toLongOrNull() ?: return fallbackAll
                    repo.getPlaylistTracksSnapshot(id, fallbackAll)
                }
                PlaybackSourceType.SMART_PLAYLIST -> {
                    val smart = SmartPlaylistType.fromKey(source.sourceId) ?: return fallbackAll
                    when (smart) {
                        SmartPlaylistType.MOST_PLAYED -> fallbackAll
                            .filter { it.playCount > 0 }
                            .sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.lastPlayedAt })
                        SmartPlaylistType.RECENTLY_ADDED -> fallbackAll.sortedByDescending { it.dateAddedSec }
                        SmartPlaylistType.RECENTLY_PLAYED -> fallbackAll
                            .filter { it.lastPlayedAt > 0L }
                            .sortedByDescending { it.lastPlayedAt }
                        SmartPlaylistType.FORGOTTEN -> fallbackAll
                    }
                }
                PlaybackSourceType.FOLDER -> fallbackAll.filter {
                    it.relativePath.equals(source.sourceId, ignoreCase = true)
                }
                PlaybackSourceType.HIDDEN_TRACKS -> repo.getHiddenTracksSnapshot()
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
        val player = exoPlayer
        if (player != null && player.mediaItemCount > 0) {
            persistServicePlayerSnapshot(player)
        }
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        exoPlayer?.let { persistServicePlayerSnapshot(it) }
        audioDeviceCallback?.let { cb ->
            try {
                audioManager?.unregisterAudioDeviceCallback(cb)
            } catch (_: Throwable) {
            }
        }
        audioDeviceCallback = null
        audioManager = null

        (application as? NavaApplication)?.container?.audioEffectsManager?.release()

        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        serviceScope.cancel()
        super.onDestroy()
    }
}
