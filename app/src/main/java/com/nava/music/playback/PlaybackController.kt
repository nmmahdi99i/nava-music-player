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

class PlaybackController(
    private val context: Context,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope
) {

    companion object {
        private const val EXTRA_TRACK_ID = "nava_track_id"
        private const val POSITION_POLL_INTERVAL_MS = 250L
        private const val PERSIST_INTERVAL_TICKS = 12 // ~3 seconds
        private const val QUALIFIED_PLAY_MIN_MS = 20_000L
        private const val QUALIFIED_PLAY_RATIO = 0.30
    }

    private val shuffleEngine = ShuffleEngine()

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private var controller: MediaController? = null
    private var currentSettings: AppSettings = AppSettings()
    private var userRepeatMode: RepeatModeState = RepeatModeState.OFF
    private var hasRestoredSession: Boolean = false
    private var isInternalQueueMutation: Boolean = false

    // Qualified play tracking (20 seconds or 30% of track duration)
    private var trackedPlayTrackId: Long = -1L
    private var accumulatedPlayMs: Long = 0L
    private var qualifiedPlayRecordedForCurrent: Boolean = false
    private var persistTickCounter: Int = 0

    private var positionTickerJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startPositionTicker()
            } else {
                persistCurrentPositionAsync()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (isInternalQueueMutation) return
            val player = controller ?: return
            val newIndex = player.currentMediaItemIndex
            val queue = shuffleEngine.getQueue()
            val newTrack = queue.getOrNull(newIndex)

            // Reset qualified play counter for the newly active track
            resetPlayQualification(newTrack?.id ?: -1L)

            // Check if a manually queued Play Next item in SEARCH_ISOLATED has now started
            val state = _uiState.value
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
                    _uiState.update { it.copy(durationMs = dur) }
                }

                Player.STATE_ENDED -> {
                    // Handle true no-repeat reshuffle when RepeatMode.ALL wraps in Shuffle mode
                    if (state.playbackContext == PlaybackContext.NORMAL &&
                        state.shuffleEnabled &&
                        userRepeatMode == RepeatModeState.ALL &&
                        state.queue.size > 1
                    ) {
                        val lastId = state.currentTrack?.id ?: -1L
                        scope.launch(Dispatchers.Main) {
                            reshuffleAndRestartCycle(lastId)
                        }
                    } else if (state.playbackContext == PlaybackContext.SEARCH_ISOLATED &&
                        currentSettings.searchPlaybackMode == SearchPlaybackMode.STOP_AFTER_TRACK
                    ) {
                        // Cleanly stop at beginning of track, ready for user replay
                        player.pause()
                        player.seekTo(player.currentMediaItemIndex, 0L)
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

    private fun connectToService() {
        scope.launch(Dispatchers.Main) {
            try {
                val sessionToken = SessionToken(
                    context,
                    ComponentName(context, NavaPlaybackService::class.java)
                )
                val mediaController = MediaController.Builder(context, sessionToken)
                    .buildAsync()
                    .await()

                controller = mediaController
                mediaController.addListener(playerListener)
                mediaController.shuffleModeEnabled = false

                // Attempt session restoration once library has tracks
                restoreLastSessionWhenReady()
                startPositionTicker()
            } catch (_: Exception) {
                // Retry once after short delay if service was still booting
                delay(1_000L)
                if (controller == null) {
                    connectToService()
                }
            }
        }
    }

    private fun observeSettingsChanges() {
        scope.launch(Dispatchers.Main) {
            settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                val player = controller ?: return@collectLatest
                val state = _uiState.value
                // React immediately if user changes Search Playback Behavior while in SEARCH_ISOLATED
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

                    _uiState.update { state ->
                        state.copy(
                            queue = syncedQueue,
                            currentTrack = newCurrent
                        )
                    }

                    // If current track metadata or artwork changed, update Media3 notification metadata in-place
                    if (oldCurrent != null && newCurrent != null &&
                        (oldCurrent.title != newCurrent.title ||
                            oldCurrent.artist != newCurrent.artist ||
                            oldCurrent.album != newCurrent.album ||
                            oldCurrent.customArtworkPath != newCurrent.customArtworkPath)
                    ) {
                        val player = controller
                        if (player != null && curIdx in 0 until player.mediaItemCount) {
                            val updatedMediaItem = withContext(Dispatchers.IO) {
                                buildMediaItem(newCurrent)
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

        // If service already holds active playback (e.g., Activity recreated while playing), do not overwrite
        if (player.mediaItemCount > 0) {
            hasRestoredSession = true
            return
        }

        val allTracks = musicRepository.tracks.value
        if (allTracks.isEmpty()) return

        val saved = settingsRepository.getPersistedPlaybackState()
        hasRestoredSession = true

        userRepeatMode = saved.repeatMode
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
        val trackIndex = effectiveList.indexOfFirst { it.id == saved.lastTrackId }
        if (trackIndex == -1) return

        val (queue, activeIndex) = shuffleEngine.buildQueue(
            sourceTracks = effectiveList,
            startIndex = trackIndex,
            enableShuffle = saved.shuffleEnabled
        )
        val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItem(it) } }
        val activeTrack = queue.getOrNull(activeIndex)
        val safePosition = saved.lastPositionMs.coerceIn(0L, (activeTrack?.durationMs ?: Long.MAX_VALUE))

        isInternalQueueMutation = true
        try {
            player.setMediaItems(mediaItems, activeIndex, safePosition)
            player.playWhenReady = false
            applyNormalPlayerRepeatMode(player)
            player.prepare()
        } finally {
            isInternalQueueMutation = false
        }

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
            PlaybackSourceType.SEARCH -> fallbackAllTracks
        }.ifEmpty { fallbackAllTracks }
    }

    // ==================== Public Playback Actions ====================

    /**
     * Plays a track from any normal source (All Tracks, Playlist, Smart Playlist, Favorites, Folder).
     * Automatically exits SEARCH_ISOLATED mode and restores the user's normal repeat preference.
     */
    fun playFromList(
        tracks: List<Track>,
        startIndex: Int,
        source: PlaybackSource,
        forceShuffle: Boolean? = null
    ) {
        if (tracks.isEmpty()) return
        val safeStart = startIndex.coerceIn(0, tracks.lastIndex)

        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val enableShuffle = forceShuffle ?: _uiState.value.shuffleEnabled
            val (queue, activeIndex) = shuffleEngine.buildQueue(
                sourceTracks = tracks,
                startIndex = safeStart,
                enableShuffle = enableShuffle
            )
            val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItem(it) } }
            val activeTrack = queue.getOrNull(activeIndex)

            isInternalQueueMutation = true
            try {
                player.setMediaItems(mediaItems, activeIndex, 0L)
                applyNormalPlayerRepeatMode(player)
                player.prepare()
                player.play()
            } finally {
                isInternalQueueMutation = false
            }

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

    /**
     * Plays a track selected from Search results.
     * Applies Smart Search Playback Behavior (SEARCH_ISOLATED) when enabled in Settings.
     */
    fun playFromSearch(
        selectedTrack: Track,
        searchResults: List<Track>,
        query: String
    ) {
        val settings = currentSettings
        val source = PlaybackSource(
            type = PlaybackSourceType.SEARCH,
            sourceId = query,
            sourceTitle = query
        )

        if (!settings.searchPlaybackEnabled || settings.searchPlaybackMode == SearchPlaybackMode.NORMAL) {
            val index = searchResults.indexOfFirst { it.id == selectedTrack.id }.coerceAtLeast(0)
            playFromList(
                tracks = searchResults.ifEmpty { listOf(selectedTrack) },
                startIndex = index,
                source = source
            )
            return
        }

        // Enter SEARCH_ISOLATED mode with only the selected track in the active queue
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val (queue, activeIndex) = shuffleEngine.buildQueue(
                sourceTracks = listOf(selectedTrack),
                startIndex = 0,
                enableShuffle = false
            )
            val mediaItems = withContext(Dispatchers.IO) { queue.map { buildMediaItem(it) } }

            isInternalQueueMutation = true
            try {
                player.setMediaItems(mediaItems, activeIndex, 0L)
                applySearchIsolationPlayerMode(player, hasPendingPlayNext = false)
                player.prepare()
                player.play()
            } finally {
                isInternalQueueMutation = false
            }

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
                    playbackSource = source,
                    hasPlayNextPendingInIsolation = false
                )
            }

            persistCurrentSessionAsync()
        }
    }

    /**
     * Inserts [track] immediately after the currently playing track (currentIndex + 1).
     * Works seamlessly in Normal mode, Shuffle mode, AND SEARCH_ISOLATED mode.
     */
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
            val mediaItem = withContext(Dispatchers.IO) { buildMediaItem(track) }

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

                // If we were in SEARCH_ISOLATED mode (e.g., repeating current search track),
                // release REPEAT_MODE_ONE so the newly queued Play Next track actually plays next!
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

    fun togglePlayPause() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            if (player.isPlaying) {
                player.pause()
            } else {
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
            _uiState.update { it.copy(positionMs = clamped) }
            persistCurrentPositionAsync()
        }
    }

    fun skipToNext() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (state.queue.isEmpty()) return@launch

            if (state.currentIndex + 1 < state.queue.size) {
                player.seekToDefaultPosition(state.currentIndex + 1)
                if (!player.isPlaying) player.play()
            } else if (state.playbackContext == PlaybackContext.NORMAL &&
                userRepeatMode == RepeatModeState.ALL
            ) {
                if (state.shuffleEnabled && state.queue.size > 1) {
                    reshuffleAndRestartCycle(state.currentTrack?.id ?: -1L)
                } else {
                    player.seekToDefaultPosition(0)
                    if (!player.isPlaying) player.play()
                }
            }
        }
    }

    fun skipToPrevious() {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (state.queue.isEmpty()) return@launch

            // Standard music player UX: restart current track if > 3 seconds in
            if (player.currentPosition > 3_000L) {
                player.seekTo(0L)
                _uiState.update { it.copy(positionMs = 0L) }
            } else if (state.currentIndex > 0) {
                player.seekToDefaultPosition(state.currentIndex - 1)
                if (!player.isPlaying) player.play()
            } else if (state.playbackContext == PlaybackContext.NORMAL &&
                userRepeatMode == RepeatModeState.ALL
            ) {
                player.seekToDefaultPosition(state.queue.lastIndex)
                if (!player.isPlaying) player.play()
            } else {
                player.seekTo(0L)
                _uiState.update { it.copy(positionMs = 0L) }
            }
        }
    }

    /**
     * Used directly by NowPlaying HorizontalPager when user swipes between album covers.
     */
    fun skipToQueueIndex(index: Int) {
        scope.launch(Dispatchers.Main) {
            val player = controller ?: return@launch
            val state = _uiState.value
            if (index !in state.queue.indices || index == state.currentIndex) return@launch
            player.seekToDefaultPosition(index)
            if (!player.isPlaying) {
                player.play()
            }
        }
    }

    /**
     * Toggles true shuffle without interrupting the currently playing track.
     */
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
                newQueue.subList(0, newCurrentIdx).map { buildMediaItem(it) }
            }
            val afterItems = withContext(Dispatchers.IO) {
                if (newCurrentIdx + 1 < newQueue.size) {
                    newQueue.subList(newCurrentIdx + 1, newQueue.size).map { buildMediaItem(it) }
                } else emptyList()
            }

            // Mutate around the currently playing item so audio NEVER stutters
            isInternalQueueMutation = true
            try {
                if (oldCurrentIdx + 1 < player.mediaItemCount) {
                    player.removeMediaItems(oldCurrentIdx + 1, player.mediaItemCount)
                }
                if (oldCurrentIdx > 0) {
                    player.removeMediaItems(0, oldCurrentIdx)
                }
                // Now current track sits alone at index 0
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

            // If user manually changes repeat mode, respect it and exit search isolation lock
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

    // ==================== Internal Helpers ====================

    private suspend fun reshuffleAndRestartCycle(lastPlayedTrackId: Long) {
        val player = controller ?: return
        val newCycle = shuffleEngine.reshuffleForNewCycle(lastPlayedTrackId)
        if (newCycle.isEmpty()) return
        val mediaItems = withContext(Dispatchers.IO) { newCycle.map { buildMediaItem(it) } }
        val firstTrack = newCycle.first()

        isInternalQueueMutation = true
        try {
            player.setMediaItems(mediaItems, 0, 0L)
            applyNormalPlayerRepeatMode(player)
            player.prepare()
            player.play()
        } finally {
            isInternalQueueMutation = false
        }

        resetPlayQualification(firstTrack.id)
        _uiState.update {
            it.copy(
                queue = newCycle,
                currentIndex = 0,
                currentTrack = firstTrack,
                isPlaying = true,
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
            // In Shuffle + Repeat ALL, let STATE_ENDED fire so we generate a fresh no-repeat cycle
            RepeatModeState.ALL -> if (isShuffled) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
        }
    }

    private fun applySearchIsolationPlayerMode(player: Player, hasPendingPlayNext: Boolean) {
        if (hasPendingPlayNext) {
            // Allow advancing to the manually queued Play Next track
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

                    _uiState.update { it.copy(positionMs = pos, durationMs = dur) }

                    // Track qualified playback duration (20s or 30% of track length)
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
        val pos = controller?.currentPosition?.coerceAtLeast(0L) ?: state.positionMs
        scope.launch(Dispatchers.IO) {
            settingsRepository.savePlaybackSession(
                trackId = track.id,
                positionMs = pos,
                source = state.playbackSource,
                shuffleEnabled = state.shuffleEnabled,
                repeatMode = userRepeatMode
            )
        }
    }

    private fun persistCurrentPositionAsync() {
        val pos = controller?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        if (_uiState.value.currentTrack == null) return
        scope.launch(Dispatchers.IO) {
            settingsRepository.savePlaybackPositionOnly(pos)
        }
    }

    private fun buildMediaItem(track: Track): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setExtras(Bundle().apply { putLong(EXTRA_TRACK_ID, track.id) })

        val customArtFile = track.customArtworkPath?.let(::File)?.takeIf { it.exists() }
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
}
