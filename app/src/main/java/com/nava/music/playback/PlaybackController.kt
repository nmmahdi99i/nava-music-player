package com.nava.music.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.nava.music.data.local.prefs.SettingsRepository
import com.nava.music.data.repository.MusicRepository
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.PlaybackContext
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.PlaybackUiState
import com.nava.music.domain.model.RepeatModeState
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.SmartPlaylistType
import com.nava.music.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal const val EXTRA_NAVA_TRACK_ID = "nava_track_id"

internal fun buildMediaItemForTrack(
    track: Track,
    includeArtworkData: Boolean = true
): MediaItem {
    val metadataBuilder = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist)
        .setAlbumTitle(track.album)
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .setExtras(Bundle().apply { putLong(EXTRA_NAVA_TRACK_ID, track.id) })

    val customArtFile = if (includeArtworkData) {
        track.customArtworkPath?.let(::File)?.takeIf { it.exists() }
    } else null
    if (customArtFile != null) {
        try {
            val bytes = customArtFile.readBytes()
            metadataBuilder.setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        } catch (_: Exception) {
            metadataBuilder.setArtworkUri(track.artworkUri)
        }
    } else {
        metadataBuilder.setArtworkUri(track.artworkUri)
    }

    return MediaItem.Builder()
        .setMediaId(track.id.toString())
        .setUri(track.contentUri)
        .setMediaMetadata(metadataBuilder.build())
        .build()
}

class PlaybackController(
    private val context: Context,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope
) {

    companion object {
        private const val POSITION_POLL_INTERVAL_MS = 250L
        private const val PERSIST_INTERVAL_TICKS = 12
        private const val QUALIFIED_PLAY_MIN_MS = 20_000L
        private const val QUALIFIED_PLAY_RATIO = 0.30
        private const val FADE_OUT_WINDOW_MS = 5_000L
    }

    private val shuffleEngine = ShuffleEngine()

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private val _playbackPositionMs = MutableStateFlow(0L)
    val playbackPositionMs: StateFlow<Long> = _playbackPositionMs.asStateFlow()

    private var controller: MediaController? = null
    private var isConnecting: Boolean = false
    private var currentSettings: AppSettings = AppSettings()
    private var userRepeatMode: RepeatModeState = RepeatModeState.OFF
    private var hasRestoredSession: Boolean = false
    private var isInternalQueueMutation: Boolean = false

    private var trackedPlayTrackId: Long = -1L
    private var accumulatedPlayMs: Long = 0L
    private var qualifiedPlayRecordedForCurrent: Boolean = false
    private var persistTickCounter: Int = 0

    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    private fun shouldPreservePlaying(player: Player): Boolean {
        return player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying && sleepTimerJob == null) {
                controller?.let { p -> if (p.volume < 0.99f) p.volume = 1.0f }
            }
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startPositionTicker()
            } else {
                persistCurrentPositionAsync()
            }
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                sleepTimerJob == null
            ) {
                controller?.let { p ->
                    if (p.isPlaying && p.volume < 0.99f) p.volume = 1.0f
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (isInternalQueueMutation) return
            val player = controller ?: return
            val state = _uiState.value

            if (state.sleepAtEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                player.pause()
                player.seekTo(player.currentMediaItemIndex, 0L)
                _playbackPositionMs.value = 0L
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        positionMs = 0L,
                        sleepAtEndOfTrack = false
                    )
                }
                persistCurrentSessionAsync()
                return
            }

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK &&
                state.playbackContext == PlaybackContext.SEARCH_ISOLATED &&
                state.queue.size == 1 &&
                !state.hasPlayNextPendingInIsolation
            ) {
                val keepPlaying = shouldPreservePlaying(player)
                scope.launch(Dispatchers.Main) {
                    exitSearchIsolationAndPlayNext(autoPlay = keepPlaying)
                }
                return
            }

            val newIndex = player.currentMediaItemIndex
            val queue = shuffleEngine.getQueue()
            val newTrack = queue.getOrNull(newIndex)

            val liveMediaId = mediaItem?.mediaId?.toLongOrNull()
            if (liveMediaId != null && newTrack?.id != liveMediaId) {
                scope.launch(Dispatchers.Main) {
                    syncUiFromLiveController(player)
                }
                return
            }

            resetPlayQualification(newTrack?.id ?: -1L)
            _playbackPositionMs.value = 0L

            if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED) {
                val hasMoreItemsAfterCurrent = newIndex < queue.lastIndex
                if (!hasMoreItemsAfterCurrent) {
                    applySearchIsolationPlayerMode(player, hasPendingPlayNext = false)
                }
                _uiState.update {
                    it.copy(
                        currentIndex = newIndex,
                        currentTrack = newTrack,
                        durationMs = newTrack?.durationMs ?: player.duration.coerceAtLeast(0L),
                        positionMs = 0L,
                        hasPlayNextPendingInIsolation = hasMoreItemsAfterCurrent
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        currentIndex = newIndex,
                        currentTrack = newTrack,
                        durationMs = newTrack?.durationMs ?: player.duration.coerceAtLeast(0L),
                        positionMs = 0L
                    )
                }
            }

            persistCurrentSessionAsync()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = controller ?: return
            val state = _uiState.value

            when (playbackState) {
                Player.STATE_READY -> {
                    val dur = player.duration.takeIf { it > 0L }
                        ?: state.currentTrack?.durationMs
                        ?: 0L
                    if (dur != state.durationMs) {
                        _uiState.update { it.copy(durationMs = dur) }
                    }
                }

                Player.STATE_ENDED -> {
                    if (state.sleepAtEndOfTrack) {
                        player.pause()
                        player.seekTo(player.currentMediaItemIndex, 0L)
                        _playbackPositionMs.value = 0L
                        _uiState.update {
                            it.copy(isPlaying = false, positionMs = 0L, sleepAtEndOfTrack = false)
                        }
                    } else if (state.playbackContext == PlaybackContext.NORMAL &&
                        state.shuffleEnabled &&
                        userRepeatMode == RepeatModeState.ALL &&
                        state.queue.size > 1
                    ) {
                        val lastId = state.currentTrack?.id ?: -1L
                        scope.launch(Dispatchers.Main) {
                            reshuffleAndRestartCycle(lastId, autoPlay = true)
                        }
                    } else if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED &&
                        currentSettings.searchPlaybackMode == SearchPlaybackMode.STOP_AFTER_TRACK
                    ) {
                        player.pause()
                        player.seekTo(player.currentMediaItemIndex, 0L)
                        _playbackPositionMs.value = 0L
                        _uiState.update { it.copy(isPlaying = false, positionMs = 0L) }
                    }
                }
            }
        }
    }

    init {
        connectToService()
        observeSettingsChanges()
        observeLibraryMetadataSync()
    }

    fun ensureConnected() {
        val existing = controller
        if (existing != null && existing.isConnected) {
            val isNowPlaying = existing.isPlaying
            val currentPos = existing.currentPosition.coerceAtLeast(0L)
            _playbackPositionMs.value = currentPos

            val liveId = existing.currentMediaItem?.mediaId?.toLongOrNull()
            val needsQueueSync = existing.mediaItemCount > 0 && (
                _uiState.value.queue.isEmpty() ||
                    existing.mediaItemCount != _uiState.value.queue.size ||
                    (liveId != null && liveId != _uiState.value.currentTrack?.id)
                )

            if (needsQueueSync) {
                scope.launch(Dispatchers.Main) {
                    syncUiFromLiveController(existing)
                }
            } else if (isNowPlaying != _uiState.value.isPlaying) {
                _uiState.update { it.copy(isPlaying = isNowPlaying) }
            }
            if (isNowPlaying) startPositionTicker()
            return
        }
        controller = null
        hasRestoredSession = false
        connectToService()
    }

    private suspend fun syncUiFromLiveController(player: MediaController) {
        if (player.mediaItemCount == 0) return
        val allTracks = musicRepository.tracks.value
        val hiddenTracks = musicRepository.hiddenTracks.value
        val byId = HashMap<Long, Track>(allTracks.size + hiddenTracks.size)
        for (t in allTracks) byId[t.id] = t
        for (t in hiddenTracks) byId[t.id] = t

        val activeList = buildList {
            for (i in 0 until player.mediaItemCount) {
                val id = player.getMediaItemAt(i).mediaId.toLongOrNull()
                val t = id?.let { byId[it] }
                if (t != null) add(t)
            }
        }
        if (activeList.isEmpty()) return

        val saved = settingsRepository.getPersistedPlaybackState()
        val activeIdx = player.currentMediaItemIndex.coerceIn(0, activeList.lastIndex)
        val (queue, _) = shuffleEngine.buildQueue(
            sourceTracks = activeList,
            startIndex = activeIdx,
            enableShuffle = false
        )
        val activeTrack = queue.getOrNull(activeIdx)
        val source = PlaybackSource(saved.sourceType, saved.sourceId, saved.sourceTitle)
        val currentPos = player.currentPosition.coerceAtLeast(0L)
        _playbackPositionMs.value = currentPos
        resetPlayQualification(activeTrack?.id ?: -1L)
        _uiState.update {
            it.copy(
                queue = queue,
                currentIndex = activeIdx,
                currentTrack = activeTrack,
                isPlaying = player.isPlaying,
                positionMs = currentPos,
                durationMs = player.duration.takeIf { d -> d > 0L } ?: (activeTrack?.durationMs ?: 0L),
                shuffleEnabled = saved.shuffleEnabled,
                repeatMode = saved.repeatMode,
                playbackContext = PlaybackContext.NORMAL,
                playbackSource = source,
                playbackSpeed = player.playbackParameters.speed
            )
        }
    }

    private fun connectToService() {
        if (isConnecting) return
        isConnecting = true
        scope.launch(Dispatchers.Main) {
            try {
                val sessionToken = SessionToken(
                    context,
                    ComponentName(context, NavaPlaybackService::class.java)
                )
                val mediaController = MediaController.Builder(context, sessionToken)
                    .setListener(object : MediaController.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            this@PlaybackController.controller = null
                            hasRestoredSession = false
                            _uiState.update { it.copy(isPlaying = false) }
                        }
                    })
                    .buildAsync()
                    .await()

                controller = mediaController
                mediaController.addListener(playerListener)
                mediaController.shuffleModeEnabled = false

                restoreLastSessionWhenReady()
                startPositionTicker()
            } catch (_: Exception) {
                delay(1_000L)
                isConnecting = false
                if (controller == null) {
                    connectToService()
                }
                return@launch
            }
            isConnecting = false
        }
    }

    private fun observeSettingsChanges() {
        scope.launch(Dispatchers.Main) {
            settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                val player = controller ?: return@collectLatest
                val state = _uiState.value
                if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED) {
                    if (!settings.searchPlaybackEnabled || settings.searchPlaybackMode == SearchPlaybackMode.NORMAL) {
                        _uiState.update {
                            it.copy(
                                playbackContext = PlaybackContext.NORMAL,
                                hasPlayNextPendingInIsolation = false
                            )
                        }
                        applyNormalPlayerRepeatMode(player)
                    } else {
                        applySearchIsolationPlayerMode(player, state.hasPlayNextPendingInIsolation)
                    }
                }
            }
        }
    }

    private fun observeLibraryMetadataSync() {
        scope.launch(Dispatchers.Default) {
            musicRepository.tracks.collectLatest { visibleTracks ->
                if (visibleTracks.isNotEmpty() && !hasRestoredSession && controller != null) {
                    withContext(Dispatchers.Main) {
                        restoreLastSessionWhenReady()
                    }
                }

                if (shuffleEngine.getQueue().isEmpty()) return@collectLatest
                val byId = visibleTracks.associateBy { it.id }
                val syncedQueue = shuffleEngine.syncTrackMetadata(byId)

                withContext(Dispatchers.Main) {
                    val curIdx = _uiState.value.currentIndex
                    val oldCurrent = _uiState.value.currentTrack
                    val newCurrent = syncedQueue.getOrNull(curIdx)

                    if (syncedQueue != _uiState.value.queue || newCurrent != oldCurrent) {
                        _uiState.update { state ->
                            state.copy(
                                queue = syncedQueue,
                                currentTrack = newCurrent
                            )
                        }
                    }

                    if (oldCurrent != null && newCurrent != null &&
                        (oldCurrent.title != newCurrent.title ||
                            oldCurrent.artist != newCurrent.artist ||
                            oldCurrent.album != newCurrent.album ||
                            oldCurrent.customArtworkPath != newCurrent.customArtworkPath)
                    ) {
                        val player = controller
                        if (player != null && curIdx in 0 until player.mediaItemCount) {
                            val updatedMediaItem = withContext(Dispatchers.IO) {
                                buildMediaItemForTrack(newCurrent)
                            }
                            isInternalQueueMutation = true
                            try {
                                player.replaceMediaItem(curIdx, updatedMediaItem)
                            } finally {
                                isInternalQueueMutation = false
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun restoreLastSessionWhenReady() {
        if (hasRestoredSession) return
        val player = controller ?: return

        val allTracks = musicRepository.tracks.value
        if (allTracks.isEmpty()) return

        val saved = settingsRepository.getPersistedPlaybackState()
        userRepeatMode = saved.repeatMode

        if (player.mediaItemCount > 0) {
            hasRestoredSession = true
            syncUiFromLiveController(player)
            return
        }

        hasRestoredSession = true
        if (saved.lastTrackId == -1L) {
            _uiState.update {
                it.copy(
                    shuffleEnabled = saved.shuffleEnabled,
                    repeatMode = saved.repeatMode
                )
            }
            return
        }

        val source = PlaybackSource(
            type = saved.sourceType,
            sourceId = saved.sourceId,
            sourceTitle = saved.sourceTitle
        )
        val sourceTracks = resolveTracksForSource(source, allTracks)
        val effectiveList = if (sourceTracks.any { it.id == saved.lastTrackId }) {
            sourceTracks
        } else {
            allTracks
        }
        val trackIndex = if (effectiveList.getOrNull(saved.lastQueueIndex)?.id == saved.lastTrackId) {
            saved.lastQueueIndex
        } else {
            effectiveList.indexOfFirst { it.id == saved.lastTrackId }
        }
        if (trackIndex == -1) return

        val (queue, activeIndex) = shuffleEngine.buildQueue(
            sourceTracks = effectiveList,
            startIndex = trackIndex,
            enableShuffle = saved.shuffleEnabled
        )
        val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItemForTrack(it) } }
        val activeTrack = queue.getOrNull(activeIndex)
        val safePosition = saved.lastPositionMs.coerceIn(0L, (activeTrack?.durationMs ?: Long.MAX_VALUE))

        isInternalQueueMutation = true
        try {
            player.volume = 1.0f
            player.setMediaItems(mediaItems, activeIndex, safePosition)
            player.playWhenReady = false
            applyNormalPlayerRepeatMode(player)
            player.prepare()
        } finally {
            isInternalQueueMutation = false
        }

        _playbackPositionMs.value = safePosition
        resetPlayQualification(activeTrack?.id ?: -1L)

        _uiState.update {
            PlaybackUiState(
                queue = queue,
                currentIndex = activeIndex,
                currentTrack = activeTrack,
                isPlaying = false,
                positionMs = safePosition,
                durationMs = activeTrack?.durationMs ?: 0L,
                shuffleEnabled = saved.shuffleEnabled,
                repeatMode = saved.repeatMode,
                playbackContext = PlaybackContext.NORMAL,
                playbackSource = source,
                hasPlayNextPendingInIsolation = false
            )
        }
    }

    private suspend fun resolveTracksForSource(
        source: PlaybackSource,
        fallbackAllTracks: List<Track>
    ): List<Track> {
        return when (source.type) {
            PlaybackSourceType.ALL_TRACKS -> fallbackAllTracks
            PlaybackSourceType.FAVORITES -> musicRepository.favoriteTracks.first()
            PlaybackSourceType.PLAYLIST -> {
                val id = source.sourceId.toLongOrNull() ?: return fallbackAllTracks
                musicRepository.observePlaylistTracks(id).first()
            }
            PlaybackSourceType.SMART_PLAYLIST -> {
                val smartType = SmartPlaylistType.fromKey(source.sourceId) ?: return fallbackAllTracks
                musicRepository.observeSmartPlaylistTracks(smartType).first()
            }
            PlaybackSourceType.FOLDER -> {
                musicRepository.observeFolderTracks(source.sourceId).first()
            }
            PlaybackSourceType.HIDDEN_TRACKS -> musicRepository.getHiddenTracksSnapshot()
            PlaybackSourceType.SEARCH -> fallbackAllTracks
        }.ifEmpty { fallbackAllTracks }
    }

    fun playFromList(
        tracks: List<Track>,
        startIndex: Int,
        source: PlaybackSource,
        forceShuffle: Boolean? = null
    ) {
        if (tracks.isEmpty()) return
        val safeStart = startIndex.coerceIn(0, tracks.lastIndex)

        scope.launch(Dispatchers.Main) {
            if (controller == null || controller?.isConnected != true) {
                ensureConnected()
                delay(250L)
            }
            val player = controller ?: return@launch
            val enableShuffle = forceShuffle ?: _uiState.value.shuffleEnabled
            val (queue, activeIndex) = shuffleEngine.buildQueue(
                sourceTracks = tracks,
                startIndex = safeStart,
                enableShuffle = enableShuffle
            )
            val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItemForTrack(it) } }
            val activeTrack = queue.getOrNull(activeIndex)

            isInternalQueueMutation = true
            try {
                player.volume = 1.0f
                player.setMediaItems(mediaItems, activeIndex, 0L)
                applyNormalPlayerRepeatMode(player)
                player.prepare()
                player.play()
            } finally {
                isInternalQueueMutation = false
            }

            _playbackPositionMs.value = 0L
            resetPlayQualification(activeTrack?.id ?: -1L)

            _uiState.update {
                it.copy(
                    queue = queue,
                    currentIndex = activeIndex,
                    currentTrack = activeTrack,
                    isPlaying = true,
                    positionMs = 0L,
                    durationMs = activeTrack?.durationMs ?: 0L,
                    shuffleEnabled = enableShuffle,
                    repeatMode = userRepeatMode,
                    playbackContext = PlaybackContext.NORMAL,
                    playbackSource = source,
                    hasPlayNextPendingInIsolation = false
                )
            }

            persistCurrentSessionAsync()
        }
    }

    fun playFromSearch(
        selectedTrack: Track,
        searchResults: List<Track>,
        query: String
    ) {
        val settings = currentSettings
        val searchSource = PlaybackSource(
            type = PlaybackSourceType.SEARCH,
            sourceId = query,
            sourceTitle = query
        )

        if (!settings.searchPlaybackEnabled || settings.searchPlaybackMode == SearchPlaybackMode.NORMAL) {
            val allTracks = musicRepository.tracks.value.ifEmpty {
                searchResults.ifEmpty { listOf(selectedTrack) }
            }
            val index = allTracks.indexOfFirst { it.id == selectedTrack.id }.coerceAtLeast(0)
            playFromList(
                tracks = allTracks,
                startIndex = index,
                source = PlaybackSource(PlaybackSourceType.ALL_TRACKS)
            )
            return
        }

        scope.launch(Dispatchers.Main) {
            if (controller == null || controller?.isConnected != true) {
                ensureConnected()
                delay(250L)
            }
            val player = controller ?: return@launch
            val (queue, activeIndex) = shuffleEngine.buildQueue(
                sourceTracks = listOf(selectedTrack),
                startIndex = 0,
                enableShuffle = false
            )
            val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItemForTrack(it) } }

            isInternalQueueMutation = true
            try {
                player.volume = 1.0f
                player.setMediaItems(mediaItems, activeIndex, 0L)
                applySearchIsolationPlayerMode(player, hasPendingPlayNext = false)
                player.prepare()
                player.play()
            } finally {
                isInternalQueueMutation = false
            }

            _playbackPositionMs.value = 0L
            resetPlayQualification(selectedTrack.id)

            _uiState.update {
                it.copy(
                    queue = queue,
                    currentIndex = 0,
                    currentTrack = selectedTrack,
                    isPlaying = true,
                    positionMs = 0L,
                    durationMs = selectedTrack.durationMs,
                    playbackContext = PlaybackContext.SEARCH_ISOLATED,
                    playbackSource = searchSource,
                    hasPlayNextPendingInIsolation = false
                )
            }

            persistCurrentSessionAsync()
        }
    }

    fun playNext(track: Track) {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value

            if (state.queue.isEmpty() || state.currentIndex < 0) {
                playFromList(
                    tracks = listOf(track),
                    startIndex = 0,
                    source = PlaybackSource(PlaybackSourceType.ALL_TRACKS)
                )
                return@launch
            }

            val mutation = shuffleEngine.insertPlayNext(track, state.currentIndex)
            val mediaItem = withContext(Dispatchers.IO) { buildMediaItemForTrack(track) }

            isInternalQueueMutation = true
            try {
                val movedFrom = mutation.movedFromIndex
                if (movedFrom != null) {
                    if (movedFrom != mutation.insertedAtIndex &&
                        movedFrom in 0 until player.mediaItemCount &&
                        mutation.insertedAtIndex in 0 until player.mediaItemCount
                    ) {
                        player.moveMediaItem(movedFrom, mutation.insertedAtIndex)
                    }
                } else {
                    val safeInsertIndex = mutation.insertedAtIndex.coerceIn(0, player.mediaItemCount)
                    player.addMediaItem(safeInsertIndex, mediaItem)
                }

                if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED) {
                    applySearchIsolationPlayerMode(player, hasPendingPlayNext = true)
                }
            } finally {
                isInternalQueueMutation = false
            }

            _uiState.update {
                it.copy(
                    queue = mutation.updatedQueue,
                    hasPlayNextPendingInIsolation = it.playbackContext == PlaybackContext.SEARCH_ISOLATED
                )
            }
        }
    }

    fun handleDeletedTracks(deletedIds: Set<Long>) {
        if (deletedIds.isEmpty()) return
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (state.queue.isEmpty()) return@launch
            if (state.queue.none { it.id in deletedIds }) return@launch

            val wasPlaying = player.isPlaying
            val currentWasDeleted = state.currentTrack?.id in deletedIds
            val remaining = state.queue.filterNot { it.id in deletedIds }

            if (remaining.isEmpty()) {
                isInternalQueueMutation = true
                try {
                    player.stop()
                    player.clearMediaItems()
                } finally {
                    isInternalQueueMutation = false
                }
                shuffleEngine.buildQueue(emptyList(), 0, false)
                _playbackPositionMs.value = 0L
                _uiState.update {
                    PlaybackUiState(
                        shuffleEnabled = it.shuffleEnabled,
                        repeatMode = it.repeatMode,
                        playbackSpeed = it.playbackSpeed
                    )
                }
                return@launch
            }

            val nextIndex = if (currentWasDeleted) {
                state.currentIndex.coerceIn(0, remaining.lastIndex)
            } else {
                remaining.indexOfFirst { it.id == state.currentTrack?.id }.coerceAtLeast(0)
            }

            val (newQueue, activeIdx) = shuffleEngine.buildQueue(
                sourceTracks = remaining,
                startIndex = nextIndex,
                enableShuffle = false
            )
            val mediaItems = withContext(Dispatchers.IO) { newQueue.map { buildMediaItemForTrack(it) } }
            val activeTrack = newQueue.getOrNull(activeIdx)
            val keepPos = if (currentWasDeleted) 0L else player.currentPosition.coerceAtLeast(0L)

            isInternalQueueMutation = true
            try {
                player.setMediaItems(mediaItems, activeIdx, keepPos)
                applyNormalPlayerRepeatMode(player)
                player.prepare()
                if (wasPlaying) player.play() else player.pause()
            } finally {
                isInternalQueueMutation = false
            }

            _playbackPositionMs.value = keepPos
            _uiState.update {
                it.copy(
                    queue = newQueue,
                    currentIndex = activeIdx,
                    currentTrack = activeTrack,
                    isPlaying = wasPlaying,
                    positionMs = keepPos,
                    durationMs = activeTrack?.durationMs ?: 0L
                )
            }
            persistCurrentSessionAsync()
        }
    }

    fun pauseIfPlaying() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            if (player.isPlaying) {
                player.pause()
            }
        }
    }

    fun togglePlayPause() {
        scope.launch(Dispatchers.Main) {
            if (controller == null || controller?.isConnected != true) {
                ensureConnected()
                delay(250L)
            }
            val player = controller ?: return@launch
            if (player.isPlaying) {
                player.pause()
            } else {
                player.volume = 1.0f
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(player.currentMediaItemIndex, 0L)
                }
                if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    player.prepare()
                }
                player.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val duration = _uiState.value.durationMs.coerceAtLeast(0L)
            val clamped = positionMs.coerceIn(0L, duration)
            player.seekTo(clamped)
            _playbackPositionMs.value = clamped
            persistCurrentPositionAsync()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        scope.launch(Dispatchers.Main) {
            controller?.setPlaybackSpeed(clamped)
            _uiState.update { it.copy(playbackSpeed = clamped) }
        }
    }

    fun startSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        val totalMs = minutes.toLong() * 60_000L
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = totalMs,
                sleepAtEndOfTrack = false
            )
        }
        sleepTimerJob = scope.launch(Dispatchers.Main) {
            var remaining = totalMs
            while (remaining > 0L && isActive) {
                val step = if (remaining <= FADE_OUT_WINDOW_MS) 250L else 1_000L
                delay(step)
                remaining = (remaining - step).coerceAtLeast(0L)
                _uiState.update { it.copy(sleepTimerRemainingMs = remaining) }

                if (remaining <= FADE_OUT_WINDOW_MS) {
                    val fraction = (remaining.toFloat() / FADE_OUT_WINDOW_MS.toFloat()).coerceIn(0.05f, 1.0f)
                    controller?.volume = fraction
                }
            }
            if (isActive) {
                controller?.pause()
                controller?.volume = 1.0f
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        sleepTimerRemainingMs = 0L,
                        sleepAtEndOfTrack = false
                    )
                }
                persistCurrentPositionAsync()
            }
        }
    }

    fun setSleepAtEndOfTrack(enabled: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        controller?.volume = 1.0f
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = 0L,
                sleepAtEndOfTrack = enabled
            )
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        controller?.volume = 1.0f
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = 0L,
                sleepAtEndOfTrack = false
            )
        }
    }

    fun skipToNext() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (state.queue.isEmpty()) return@launch
            val keepPlaying = shouldPreservePlaying(player)

            if (state.currentIndex + 1 < state.queue.size) {
                player.seekToDefaultPosition(state.currentIndex + 1)
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                }
                if (keepPlaying) {
                    if (!player.isPlaying) player.play()
                } else {
                    player.pause()
                }
            } else if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED ||
                (state.queue.size == 1 && musicRepository.tracks.value.size > 1)
            ) {
                exitSearchIsolationAndPlayNext(autoPlay = keepPlaying)
            } else if (userRepeatMode == RepeatModeState.ALL) {
                if (state.shuffleEnabled && state.queue.size > 1) {
                    reshuffleAndRestartCycle(state.currentTrack?.id ?: -1L, autoPlay = keepPlaying)
                } else {
                    player.seekToDefaultPosition(0)
                    if (player.playbackState == Player.STATE_IDLE) {
                        player.prepare()
                    }
                    if (keepPlaying) {
                        if (!player.isPlaying) player.play()
                    } else {
                        player.pause()
                    }
                }
            }
        }
    }

    private suspend fun exitSearchIsolationAndPlayNext(autoPlay: Boolean = true) {
        val player = controller ?: return
        val state = _uiState.value
        val currentTrack = state.currentTrack ?: return
        val allTracks = musicRepository.tracks.value
        if (allTracks.isEmpty()) return

        val currentIdxInAll = allTracks.indexOfFirst { it.id == currentTrack.id }
        val nextStartIndex = when {
            allTracks.size == 1 -> 0
            state.shuffleEnabled -> {
                val candidates = allTracks.indices.filter { it != currentIdxInAll }
                candidates.randomOrNull() ?: 0
            }
            currentIdxInAll >= 0 -> (currentIdxInAll + 1) % allTracks.size
            else -> 0
        }

        val (queue, activeIndex) = shuffleEngine.buildQueue(
            sourceTracks = allTracks,
            startIndex = nextStartIndex,
            enableShuffle = state.shuffleEnabled
        )
        val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItemForTrack(it) } }
        val activeTrack = queue.getOrNull(activeIndex)

        isInternalQueueMutation = true
        try {
            player.volume = 1.0f
            player.setMediaItems(mediaItems, activeIndex, 0L)
            player.playWhenReady = autoPlay
            applyNormalPlayerRepeatMode(player)
            player.prepare()
            if (autoPlay) player.play() else player.pause()
        } finally {
            isInternalQueueMutation = false
        }

        _playbackPositionMs.value = 0L
        resetPlayQualification(activeTrack?.id ?: -1L)

        _uiState.update {
            it.copy(
                queue = queue,
                currentIndex = activeIndex,
                currentTrack = activeTrack,
                isPlaying = autoPlay,
                positionMs = 0L,
                durationMs = activeTrack?.durationMs ?: 0L,
                repeatMode = userRepeatMode,
                playbackContext = PlaybackContext.NORMAL,
                playbackSource = PlaybackSource(PlaybackSourceType.ALL_TRACKS),
                hasPlayNextPendingInIsolation = false
            )
        }

        persistCurrentSessionAsync()
    }

    fun skipToPrevious() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (state.queue.isEmpty()) return@launch
            val keepPlaying = shouldPreservePlaying(player)

            if (player.currentPosition > 3_000L) {
                player.seekTo(0L)
                _playbackPositionMs.value = 0L
            } else if (state.currentIndex > 0) {
                player.seekToDefaultPosition(state.currentIndex - 1)
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                }
                if (keepPlaying) {
                    if (!player.isPlaying) player.play()
                } else {
                    player.pause()
                }
            } else if (state.playbackContext == PlaybackContext.NORMAL &&
                userRepeatMode == RepeatModeState.ALL
            ) {
                player.seekToDefaultPosition(state.queue.lastIndex)
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                }
                if (keepPlaying) {
                    if (!player.isPlaying) player.play()
                } else {
                    player.pause()
                }
            } else {
                player.seekTo(0L)
                _playbackPositionMs.value = 0L
            }
        }
    }

    fun skipToQueueIndex(index: Int, preservePauseState: Boolean = false) {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (index !in state.queue.indices || index == state.currentIndex) return@launch
            val keepPlaying = if (preservePauseState) shouldPreservePlaying(player) else true
            player.seekToDefaultPosition(index)
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            if (keepPlaying) {
                if (!player.isPlaying) player.play()
            } else {
                player.pause()
            }
        }
    }

    fun toggleShuffle() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            val newShuffle = !state.shuffleEnabled

            if (state.queue.size <= 1) {
                _uiState.update { it.copy(shuffleEnabled = newShuffle) }
                persistCurrentSessionAsync()
                return@launch
            }

            val oldCurrentIdx = player.currentMediaItemIndex.coerceIn(0, state.queue.lastIndex)
            val (newQueue, newCurrentIdx) = shuffleEngine.setShuffleEnabled(
                enabled = newShuffle,
                currentIndex = oldCurrentIdx
            )

            val beforeItems = withContext(Dispatchers.IO) {
                newQueue.subList(0, newCurrentIdx).map { buildMediaItemForTrack(it) }
            }
            val afterItems = withContext(Dispatchers.IO) {
                if (newCurrentIdx + 1 < newQueue.size) {
                    newQueue.subList(newCurrentIdx + 1, newQueue.size).map { buildMediaItemForTrack(it) }
                } else emptyList()
            }

            isInternalQueueMutation = true
            try {
                if (oldCurrentIdx + 1 < player.mediaItemCount) {
                    player.removeMediaItems(oldCurrentIdx + 1, player.mediaItemCount)
                }
                if (oldCurrentIdx > 0) {
                    player.removeMediaItems(0, oldCurrentIdx)
                }
                if (beforeItems.isNotEmpty()) {
                    player.addMediaItems(0, beforeItems)
                }
                if (afterItems.isNotEmpty()) {
                    player.addMediaItems(newCurrentIdx + 1, afterItems)
                }
                applyNormalPlayerRepeatMode(player)
            } finally {
                isInternalQueueMutation = false
            }

            _uiState.update {
                it.copy(
                    queue = newQueue,
                    currentIndex = newCurrentIdx,
                    currentTrack = newQueue.getOrNull(newCurrentIdx),
                    shuffleEnabled = newShuffle
                )
            }

            persistCurrentSessionAsync()
        }
    }

    fun cycleRepeatMode() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            userRepeatMode = userRepeatMode.next()

            val nextContext = if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED) {
                PlaybackContext.NORMAL
            } else {
                state.playbackContext
            }

            applyNormalPlayerRepeatMode(player)
            _uiState.update {
                it.copy(
                    repeatMode = userRepeatMode,
                    playbackContext = nextContext,
                    hasPlayNextPendingInIsolation = false
                )
            }
            persistCurrentSessionAsync()
        }
    }

    private suspend fun reshuffleAndRestartCycle(lastPlayedTrackId: Long, autoPlay: Boolean = true) {
        val player = controller ?: return
        val newCycle = shuffleEngine.reshuffleForNewCycle(lastPlayedTrackId)
        if (newCycle.isEmpty()) return
        val mediaItems = withContext(Dispatchers.IO) { newCycle.map { buildMediaItemForTrack(it) } }
        val firstTrack = newCycle.first()

        isInternalQueueMutation = true
        try {
            player.volume = 1.0f
            player.setMediaItems(mediaItems, 0, 0L)
            player.playWhenReady = autoPlay
            applyNormalPlayerRepeatMode(player)
            player.prepare()
            if (autoPlay) player.play() else player.pause()
        } finally {
            isInternalQueueMutation = false
        }

        _playbackPositionMs.value = 0L
        resetPlayQualification(firstTrack.id)
        _uiState.update {
            it.copy(
                queue = newCycle,
                currentIndex = 0,
                currentTrack = firstTrack,
                isPlaying = autoPlay,
                positionMs = 0L,
                durationMs = firstTrack.durationMs
            )
        }
        persistCurrentSessionAsync()
    }

    private fun applyNormalPlayerRepeatMode(player: Player) {
        val isShuffled = shuffleEngine.isShuffleEnabled()
        player.repeatMode = when (userRepeatMode) {
            RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeState.ALL -> if (isShuffled) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
        }
    }

    private fun applySearchIsolationPlayerMode(player: Player, hasPendingPlayNext: Boolean) {
        if (hasPendingPlayNext) {
            player.repeatMode = Player.REPEAT_MODE_OFF
            return
        }
        player.repeatMode = when (currentSettings.searchPlaybackMode) {
            SearchPlaybackMode.REPEAT_TRACK -> Player.REPEAT_MODE_ONE
            SearchPlaybackMode.STOP_AFTER_TRACK -> Player.REPEAT_MODE_OFF
            SearchPlaybackMode.NORMAL -> Player.REPEAT_MODE_OFF
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val player = controller
                if (player != null && player.isPlaying) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it > 0L }
                        ?: _uiState.value.currentTrack?.durationMs
                        ?: 0L

                    _playbackPositionMs.value = pos
                    if (dur != _uiState.value.durationMs && dur > 0L) {
                        _uiState.update { it.copy(durationMs = dur) }
                    }

                    val currentTrack = _uiState.value.currentTrack
                    if (currentTrack != null && !qualifiedPlayRecordedForCurrent) {
                        if (trackedPlayTrackId != currentTrack.id) {
                            resetPlayQualification(currentTrack.id)
                        }
                        accumulatedPlayMs += POSITION_POLL_INTERVAL_MS
                        val effectiveDuration = dur.coerceAtLeast(1_000L)
                        val ratioThreshold = (effectiveDuration * QUALIFIED_PLAY_RATIO).toLong().coerceAtLeast(2_000L)
                        val thresholdMs = minOf(QUALIFIED_PLAY_MIN_MS, ratioThreshold)

                        if (accumulatedPlayMs >= thresholdMs) {
                            qualifiedPlayRecordedForCurrent = true
                            val trackIdToRecord = currentTrack.id
                            scope.launch(Dispatchers.IO) {
                                musicRepository.recordQualifiedPlay(trackIdToRecord)
                            }
                        }
                    }

                    persistTickCounter++
                    if (persistTickCounter >= PERSIST_INTERVAL_TICKS) {
                        persistTickCounter = 0
                        persistCurrentPositionAsync()
                    }
                }
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun resetPlayQualification(trackId: Long) {
        trackedPlayTrackId = trackId
        accumulatedPlayMs = 0L
        qualifiedPlayRecordedForCurrent = false
    }

    private fun persistCurrentSessionAsync() {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        val pos = controller?.currentPosition?.coerceAtLeast(0L) ?: _playbackPositionMs.value
        val qIdx = state.currentIndex.coerceAtLeast(0)

        // ذخیره همگام فوری برای دسترسی زیر ۵ میلی‌ثانیه سرویس هنگام بیدار شدن از نوتیفیکیشن
        settingsRepository.saveLastTrackSnapshotSync(
            trackId = track.id,
            contentUri = track.contentUri.toString(),
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUri = track.artworkUri.toString(),
            durationMs = track.durationMs
        )
        settingsRepository.mirrorPlaybackSessionSync(
            trackId = track.id,
            positionMs = pos,
            source = state.playbackSource,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = userRepeatMode,
            queueIndex = qIdx
        )

        scope.launch(Dispatchers.IO) {
            settingsRepository.savePlaybackSession(
                trackId = track.id,
                positionMs = pos,
                source = state.playbackSource,
                shuffleEnabled = state.shuffleEnabled,
                repeatMode = userRepeatMode,
                queueIndex = qIdx
            )
        }
    }

    private fun persistCurrentPositionAsync() {
        val pos = controller?.currentPosition?.coerceAtLeast(0L) ?: _playbackPositionMs.value
        if (_uiState.value.currentTrack == null) return
        scope.launch(Dispatchers.IO) {
            settingsRepository.savePlaybackPositionOnly(pos)
        }
    }
}
