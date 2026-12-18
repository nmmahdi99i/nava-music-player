package com.nava.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nava.music.MainActivity
import com.nava.music.NavaApplication
import com.nava.music.data.local.prefs.LastTrackSnapshot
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NavaPlaybackService : MediaLibraryService() {

    companion object {
        private const val LIBRARY_ROOT_ID = "nava_library_root"
        private const val RECENT_ROOT_ID = "nava_recent_root"
        private const val RESUME_WAKELOCK_TAG = "Nava:NotificationResume"
        private const val RESUME_WAKELOCK_TIMEOUT_MS = 4_000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var exoPlayer: ExoPlayer? = null
    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var resumeWakeLock: PowerManager.WakeLock? = null
    private var serviceCreatedAtMs: Long = 0L
    private var isHydratingQueue: Boolean = false
    private var resumingFromSnapshotTrackId: Long? = null
    private var hasAttemptedResumptionFallback: Boolean = false

    private val librarySessionCallback = object : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            val playerCommands = base.availablePlayerCommands
                .buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_SET_MEDIA_ITEM)
                .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(base.availableSessionCommands)
                .setAvailablePlayerCommands(playerCommands)
                .build()
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val isRecent = params?.isRecent == true
            val rootId = if (isRecent) RECENT_ROOT_ID else LIBRARY_ROOT_ID
            val rootItem = MediaItem.Builder()
                .setMediaId(rootId)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            val responseParams = LibraryParams.Builder()
                .setRecent(isRecent)
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, responseParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == RECENT_ROOT_ID || parentId == LIBRARY_ROOT_ID) {
                val recentItem = buildInstantRecentMediaItem()
                if (recentItem != null) {
                    return Futures.immediateFuture(
                        LibraryResult.ofItemList(ImmutableList.of(recentItem), params)
                    )
                }
                return serviceScope.future {
                    val resumed = buildResumptionMediaItems()
                    val firstItem = resumed.mediaItems.getOrNull(resumed.startIndex)
                        ?: resumed.mediaItems.firstOrNull()
                    val resultList = if (firstItem != null) {
                        ImmutableList.of(firstItem)
                    } else {
                        ImmutableList.of()
                    }
                    LibraryResult.ofItemList(resultList, params)
                }
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
        }

        private fun superGetItemFallback(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = super.onGetItem(session, browser, mediaId)

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val syncItem = resolveMediaItemByIdSync(mediaId)
            if (syncItem != null) {
                return Futures.immediateFuture(LibraryResult.ofItem(syncItem, null))
            }
            return serviceScope.future {
                val resolved = resolveMediaItemByIdAsync(mediaId)
                if (resolved != null) {
                    LibraryResult.ofItem(resolved, null)
                } else {
                    superGetItemFallback(session, browser, mediaId).await()
                }
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) {
                return Futures.immediateFuture(mediaItems)
            }
            val syncResolved = mediaItems.map { item ->
                if (item.localConfiguration != null) item else resolveMediaItemByIdSync(item.mediaId)
            }
            if (syncResolved.all { it != null }) {
                return Futures.immediateFuture(syncResolved.filterNotNull())
            }
            return serviceScope.future {
                mediaItems.mapIndexed { idx, item ->
                    syncResolved[idx] ?: resolveMediaItemByIdAsync(item.mediaId) ?: item
                }
            }
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (mediaItems.all { it.localConfiguration != null }) {
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
                )
            }
            return serviceScope.future {
                val resolved = mediaItems.map { item ->
                    if (item.localConfiguration != null) item
                    else resolveMediaItemByIdSync(item.mediaId) ?: resolveMediaItemByIdAsync(item.mediaId) ?: item
                }
                val safeStartIdx = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
                val targetItem = resolved.getOrNull(safeStartIdx)
                val targetTrackId = targetItem?.mediaId?.toLongOrNull()

                val container = (application as NavaApplication).container
                val savedSync = container.settingsRepository.getPersistedPlaybackStateSync()
                val snapshotDur = container.settingsRepository.getLastTrackSnapshotSync()?.durationMs ?: 0L

                val effectiveStartPos = if (startPositionMs == C.TIME_UNSET &&
                    targetTrackId != null &&
                    targetTrackId == savedSync.lastTrackId
                ) {
                    resolveSafeResumePosition(savedSync, snapshotDur)
                } else {
                    startPositionMs
                }

                exoPlayer?.let { player ->
                    player.volume = 1.0f
                    applyRepeatMode(player, savedSync.repeatMode)
                    if (resolved.size == 1 && targetTrackId != null) {
                        scheduleQueueHydration(player, targetTrackId, savedSync)
                    }
                }
                MediaSession.MediaItemsWithStartPosition(resolved, safeStartIdx, effectiveStartPos)
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            acquireBriefWakeLock()
            val container = (application as NavaApplication).container
            val savedSync = container.settingsRepository.getPersistedPlaybackStateSync()

            val instantItem = buildInstantRecentMediaItem()
            val instantTrackId = instantItem?.mediaId?.toLongOrNull()
            if (instantItem != null && instantTrackId != null) {
                val snapshotDur = container.settingsRepository.getLastTrackSnapshotSync()?.durationMs ?: 0L
                val safePos = resolveSafeResumePosition(savedSync, snapshotDur)
                resumingFromSnapshotTrackId = instantTrackId
                hasAttemptedResumptionFallback = false
                exoPlayer?.let { player ->
                    player.volume = 1.0f
                    applyRepeatMode(player, savedSync.repeatMode)
                    scheduleQueueHydration(player, instantTrackId, savedSync)
                }
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(listOf(instantItem), 0, safePos)
                )
            }

            return serviceScope.future {
                val saved = container.settingsRepository.getPersistedPlaybackState()
                val resumed = buildResumptionMediaItems()
                if (resumed.mediaItems.isNotEmpty()) {
                    exoPlayer?.let { player ->
                        player.volume = 1.0f
                        applyRepeatMode(player, saved.repeatMode)
                    }
                }
                resumed
            }
        }
    }

    private fun resolveSafeResumePosition(
        savedSync: PersistedPlaybackState,
        snapshotDurationMs: Long
    ): Long {
        return if (snapshotDurationMs > 0L) {
            savedSync.lastPositionMs.coerceIn(0L, snapshotDurationMs)
        } else {
            savedSync.lastPositionMs.coerceAtLeast(0L)
        }
    }

    private fun preloadSavedSessionSync(autoPlay: Boolean): Boolean {
        val player = exoPlayer ?: return false
        val container = (application as? NavaApplication)?.container ?: return false
        val savedSync = container.settingsRepository.getPersistedPlaybackStateSync()
        val instantItem = buildInstantRecentMediaItem() ?: return false
        val instantTrackId = instantItem.mediaId.toLongOrNull() ?: return false

        val snapshotDur = container.settingsRepository.getLastTrackSnapshotSync()?.durationMs ?: 0L
        val safePos = resolveSafeResumePosition(savedSync, snapshotDur)

        resumingFromSnapshotTrackId = instantTrackId
        hasAttemptedResumptionFallback = false
        player.volume = 1.0f
        player.setMediaItem(instantItem, safePos)
        applyRepeatMode(player, savedSync.repeatMode)
        if (autoPlay) {
            player.prepare()
            player.play()
        }
        scheduleQueueHydration(player, instantTrackId, savedSync)
        return true
    }

    private fun acquireBriefWakeLock() {
        try {
            val lock = resumeWakeLock ?: run {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
                pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, RESUME_WAKELOCK_TAG).apply {
                    setReferenceCounted(false)
                }.also { resumeWakeLock = it }
            }
            lock.acquire(RESUME_WAKELOCK_TIMEOUT_MS)
        } catch (_: Throwable) {
        }
    }

    private fun buildMediaItemFromSnapshot(snap: LastTrackSnapshot): MediaItem {
        val parsedUri = Uri.parse(snap.contentUri)
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(snap.title)
            .setArtist(snap.artist)
            .setAlbumTitle(snap.album)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)

        if (snap.artworkUri.isNotBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(snap.artworkUri))
        }

        val requestMetadata = MediaItem.RequestMetadata.Builder()
            .setMediaUri(parsedUri)
            .build()

        return MediaItem.Builder()
            .setMediaId(snap.trackId.toString())
            .setUri(parsedUri)
            .setRequestMetadata(requestMetadata)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private fun buildQuickPlayableMediaItem(track: Track): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUri)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        val requestMetadata = MediaItem.RequestMetadata.Builder()
            .setMediaUri(track.contentUri)
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.contentUri)
            .setRequestMetadata(requestMetadata)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun buildInstantRecentMediaItem(): MediaItem? {
        val container = (application as? NavaApplication)?.container ?: return null
        val snapshot = container.settingsRepository.getLastTrackSnapshotSync()
        if (snapshot != null) {
            return buildMediaItemFromSnapshot(snapshot)
        }

        val savedSync = container.settingsRepository.getPersistedPlaybackStateSync()
        val quickPool = if (savedSync.sourceType == PlaybackSourceType.HIDDEN_TRACKS) {
            container.musicRepository.hiddenTracks.value
        } else {
            container.musicRepository.tracks.value
        }
        val target = if (savedSync.lastTrackId != -1L) {
            quickPool.firstOrNull { it.id == savedSync.lastTrackId } ?: quickPool.firstOrNull()
        } else {
            quickPool.firstOrNull()
        } ?: return null

        return buildQuickPlayableMediaItem(target)
    }

    private fun resolveMediaItemByIdSync(mediaId: String): MediaItem? {
        val id = mediaId.toLongOrNull() ?: return null
        val container = (application as? NavaApplication)?.container ?: return null
        val snap = container.settingsRepository.getLastTrackSnapshotSync()
        if (snap != null && snap.trackId == id) {
            return buildMediaItemFromSnapshot(snap)
        }
        val track = container.musicRepository.tracks.value.firstOrNull { it.id == id }
            ?: container.musicRepository.hiddenTracks.value.firstOrNull { it.id == id }
        return track?.let { buildQuickPlayableMediaItem(it) }
    }

    private suspend fun resolveMediaItemByIdAsync(mediaId: String): MediaItem? {
        val id = mediaId.toLongOrNull() ?: return null
        val container = (application as? NavaApplication)?.container ?: return null
        val allTracks = container.musicRepository.getTracksSnapshotForService()
        val found = allTracks.firstOrNull { it.id == id }
            ?: container.musicRepository.getHiddenTracksSnapshot().firstOrNull { it.id == id }
        return found?.let { buildMediaItemForTrack(it, includeArtworkData = true) }
    }

    private fun scheduleQueueHydration(
        player: ExoPlayer,
        anchorTrackId: Long,
        saved: PersistedPlaybackState
    ) {
        if (isHydratingQueue) return
        isHydratingQueue = true
        serviceScope.launch {
            try {
                // Allow Media3 to finish setting the resumed item, preparing, starting playback,
                // and promoting the service to foreground before hydrating surrounding queue items.
                delay(400L)
                val container = (application as NavaApplication).container
                val allTracks = container.musicRepository.getTracksSnapshotForService()
                val source = PlaybackSource(saved.sourceType, saved.sourceId, saved.sourceTitle)
                val sourceTracks = resolveSourceTracks(source, allTracks)
                val effectiveList = when {
                    sourceTracks.any { it.id == anchorTrackId } -> sourceTracks
                    allTracks.any { it.id == anchorTrackId } -> allTracks
                    else -> return@launch
                }

                val targetIdx = effectiveList.indexOfFirst { it.id == anchorTrackId }
                if (targetIdx < 0 || effectiveList.size <= 1) return@launch

                val beforeItems = withContext(Dispatchers.IO) {
                    if (targetIdx > 0) {
                        effectiveList.subList(0, targetIdx)
                            .map { buildMediaItemForTrack(it, includeArtworkData = false) }
                    } else emptyList()
                }
                val afterItems = withContext(Dispatchers.IO) {
                    if (targetIdx + 1 < effectiveList.size) {
                        effectiveList.subList(targetIdx + 1, effectiveList.size)
                            .map { buildMediaItemForTrack(it, includeArtworkData = false) }
                    } else emptyList()
                }

                if (player.mediaItemCount == 1 &&
                    player.currentMediaItem?.mediaId == anchorTrackId.toString()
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
        player.shuffleModeEnabled = false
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
                    resumingFromSnapshotTrackId = null
                    hasAttemptedResumptionFallback = false
                    if (player.volume < 0.99f) {
                        player.volume = 1.0f
                    }
                }
                if (player.mediaItemCount > 0) {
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

            override fun onPlayerError(error: PlaybackException) {
                if (resumingFromSnapshotTrackId != null && !hasAttemptedResumptionFallback) {
                    hasAttemptedResumptionFallback = true
                    resumingFromSnapshotTrackId = null
                    serviceScope.launch {
                        try {
                            val saved = container.settingsRepository.getPersistedPlaybackState()
                            val resumed = buildResumptionMediaItems()
                            if (resumed.mediaItems.isNotEmpty()) {
                                player.volume = 1.0f
                                player.setMediaItems(
                                    resumed.mediaItems,
                                    resumed.startIndex,
                                    resumed.startPositionMs
                                )
                                applyRepeatMode(player, saved.repeatMode)
                                player.prepare()
                                player.play()
                            }
                        } catch (_: Throwable) {
                        }
                    }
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

        // Pass ExoPlayer directly (no ForwardingPlayer wrapper) and leave the player empty on
        // cold start so Media3 1.5.1 cleanly triggers onPlaybackResumption() and promotes the
        // service to foreground on notification / MediaButtonReceiver play actions.
        mediaLibrarySession = MediaLibrarySession.Builder(this, player, librarySessionCallback)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()

        registerBluetoothAutoPlayMonitor()
    }

    private fun persistServicePlayerSnapshot(player: ExoPlayer, commit: Boolean = false) {
        val currentItem = player.currentMediaItem ?: return
        val trackId = currentItem.mediaId.toLongOrNull() ?: return
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val queueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val container = (application as? NavaApplication)?.container ?: return

        val uriStr = currentItem.localConfiguration?.uri?.toString().orEmpty()
        val meta = currentItem.mediaMetadata
        val dur = player.duration.takeIf { it > 0L } ?: 0L
        if (uriStr.isNotBlank()) {
            container.settingsRepository.saveLastTrackSnapshotSync(
                trackId = trackId,
                contentUri = uriStr,
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                album = meta.albumTitle?.toString().orEmpty(),
                artworkUri = meta.artworkUri?.toString().orEmpty(),
                durationMs = dur,
                commit = commit
            )
        }

        val prevSync = container.settingsRepository.getPersistedPlaybackStateSync()
        val source = PlaybackSource(prevSync.sourceType, prevSync.sourceId, prevSync.sourceTitle)
        container.settingsRepository.mirrorPlaybackSessionSync(
            trackId = trackId,
            positionMs = positionMs,
            source = source,
            shuffleEnabled = prevSync.shuffleEnabled,
            repeatMode = prevSync.repeatMode,
            queueIndex = queueIndex,
            commit = commit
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
                    player.volume = 1.0f
                    if (player.mediaItemCount > 0) {
                        if (player.playbackState == Player.STATE_ENDED) {
                            player.seekTo(player.currentMediaItemIndex.coerceAtLeast(0), 0L)
                            player.prepare()
                        } else if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        player.play()
                    } else if (!preloadSavedSessionSync(autoPlay = true)) {
                        val savedSync = container.settingsRepository.getPersistedPlaybackStateSync()
                        val resumed = buildResumptionMediaItems()
                        if (resumed.mediaItems.isNotEmpty()) {
                            player.setMediaItems(resumed.mediaItems, resumed.startIndex, resumed.startPositionMs)
                            applyRepeatMode(player, savedSync.repeatMode)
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
            effectiveList.mapIndexed { idx, track ->
                buildMediaItemForTrack(track, includeArtworkData = (idx == startIndex))
            }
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player != null && player.mediaItemCount > 0) {
            persistServicePlayerSnapshot(player, commit = true)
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
        exoPlayer?.let { persistServicePlayerSnapshot(it, commit = true) }
        audioDeviceCallback?.let { cb ->
            try {
                audioManager?.unregisterAudioDeviceCallback(cb)
            } catch (_: Throwable) {
            }
        }
        audioDeviceCallback = null
        audioManager = null

        try {
            if (resumeWakeLock?.isHeld == true) {
                resumeWakeLock?.release()
            }
        } catch (_: Throwable) {
        }
        resumeWakeLock = null

        (application as? NavaApplication)?.container?.audioEffectsManager?.release()

        mediaLibrarySession?.release()
        mediaLibrarySession = null
        exoPlayer?.release()
        exoPlayer = null
        serviceScope.cancel()
        super.onDestroy()
    }
}
