package com.nava.music.ui.viewmodel

import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nava.music.data.backup.BackupManager
import com.nava.music.data.local.LyricsHelper
import com.nava.music.data.local.prefs.SettingsRepository
import com.nava.music.data.playlist.M3uExportResult
import com.nava.music.data.playlist.M3uImportResult
import com.nava.music.data.playlist.M3uPlaylistManager
import com.nava.music.data.repository.MusicRepository
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.AudioFolder
import com.nava.music.domain.model.EqualizerUiState
import com.nava.music.domain.model.FolderFilterMode
import com.nava.music.domain.model.LocateTrackRequest
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.PlaybackUiState
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.SmartPlaylistType
import com.nava.music.domain.model.ThemeMode
import com.nava.music.domain.model.Track
import com.nava.music.domain.model.UserPlaylist
import com.nava.music.playback.AudioEffectsManager
import com.nava.music.playback.PlaybackController
import com.nava.music.ui.theme.AppStrings
import com.nava.music.ui.theme.EnglishStrings
import com.nava.music.ui.theme.PersianStrings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BottomNavTab {
    TRACKS,
    PLAYLISTS,
    FOLDERS,
    QUIZ
}

@Immutable
sealed interface DetailDestination {
    data object Favorites : DetailDestination
    data object HiddenTracks : DetailDestination
    data class SmartPlaylist(val type: SmartPlaylistType) : DetailDestination
    data class UserPlaylistDetail(val playlistId: Long, val title: String) : DetailDestination
    data class FolderDetail(val relativePath: String, val displayName: String) : DetailDestination
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackController: PlaybackController,
    private val backupManager: BackupManager,
    private val audioEffectsManager: AudioEffectsManager,
    private val lyricsHelper: LyricsHelper,
    private val m3uPlaylistManager: M3uPlaylistManager
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = settingsRepository.getInitialSettingsSync()
    )

    val tracks: StateFlow<List<Track>> = musicRepository.tracks
    val isRefreshing: StateFlow<Boolean> = musicRepository.isRefreshing
    val hasCompletedInitialLoad: StateFlow<Boolean> = musicRepository.hasCompletedInitialLoad
    val favoriteTracks: StateFlow<List<Track>> = musicRepository.favoriteTracks
    val hiddenTracks: StateFlow<List<Track>> = musicRepository.hiddenTracks
    val onboardingCompleted: StateFlow<Boolean> = settingsRepository.onboardingCompleted
    val quizHighScore: StateFlow<Int> = settingsRepository.quizHighScore
    val quizBestStreak: StateFlow<Int> = settingsRepository.quizBestStreak
    val userPlaylists: StateFlow<List<UserPlaylist>> = musicRepository.userPlaylists
    val visibleFolders: StateFlow<List<AudioFolder>> = musicRepository.visibleFolders
    val allDeviceFolders: StateFlow<List<AudioFolder>> = musicRepository.allDeviceFolders
    val playbackState: StateFlow<PlaybackUiState> = playbackController.uiState
    val playbackPositionMs: StateFlow<Long> = playbackController.playbackPositionMs
    val equalizerState: StateFlow<EqualizerUiState> = audioEffectsManager.state

    private val _isGuideReplayOpen = MutableStateFlow(false)
    val isGuideReplayOpen: StateFlow<Boolean> = _isGuideReplayOpen.asStateFlow()

    private val _activeTab = MutableStateFlow(BottomNavTab.TRACKS)
    val activeTab: StateFlow<BottomNavTab> = _activeTab.asStateFlow()

    private val _detailDestination = MutableStateFlow<DetailDestination?>(null)
    val detailDestination: StateFlow<DetailDestination?> = _detailDestination.asStateFlow()

    private val _isSettingsOpen = MutableStateFlow(false)
    val isSettingsOpen: StateFlow<Boolean> = _isSettingsOpen.asStateFlow()

    private val _isNowPlayingOpen = MutableStateFlow(false)
    val isNowPlayingOpen: StateFlow<Boolean> = _isNowPlayingOpen.asStateFlow()

    private val _editingTrack = MutableStateFlow<Track?>(null)
    val editingTrack: StateFlow<Track?> = _editingTrack.asStateFlow()

    private val _detailsTrack = MutableStateFlow<Track?>(null)
    val detailsTrack: StateFlow<Track?> = _detailsTrack.asStateFlow()

    private val _addToPlaylistTrack = MutableStateFlow<Track?>(null)
    val addToPlaylistTrack: StateFlow<Track?> = _addToPlaylistTrack.asStateFlow()

    private val _isBatchAddToPlaylistOpen = MutableStateFlow(false)
    val isBatchAddToPlaylistOpen: StateFlow<Boolean> = _isBatchAddToPlaylistOpen.asStateFlow()

    private val _isInlineSearchActive = MutableStateFlow(false)
    val isInlineSearchActive: StateFlow<Boolean> = _isInlineSearchActive.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val searchResults: StateFlow<List<Track>> = _searchQuery
        .flatMapLatest { query -> musicRepository.searchTracks(query) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _selectedTrackIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedTrackIds: StateFlow<Set<Long>> = _selectedTrackIds.asStateFlow()

    private val _pendingDeleteTracks = MutableStateFlow<List<Track>>(emptyList())
    val pendingDeleteTracks: StateFlow<List<Track>> = _pendingDeleteTracks.asStateFlow()

    private val _currentLyrics = MutableStateFlow<String?>(null)
    val currentLyrics: StateFlow<String?> = _currentLyrics.asStateFlow()

    private val _isLyricsLoading = MutableStateFlow(false)
    val isLyricsLoading: StateFlow<Boolean> = _isLyricsLoading.asStateFlow()

    private val _locateRequest = MutableStateFlow<LocateTrackRequest?>(null)
    val locateRequest: StateFlow<LocateTrackRequest?> = _locateRequest.asStateFlow()

    private val _highlightedTrackId = MutableStateFlow<Long?>(null)
    val highlightedTrackId: StateFlow<Long?> = _highlightedTrackId.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var highlightJob: Job? = null

    private fun currentStrings(): AppStrings =
        if (settings.value.language == AppLanguage.FA) PersianStrings else EnglishStrings

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    // ==================== Onboarding & Guide ====================

    fun completeOnboarding() {
        settingsRepository.setOnboardingCompleted(true)
        _isGuideReplayOpen.value = false
    }

    fun openAppGuide() {
        _isNowPlayingOpen.value = false
        _isGuideReplayOpen.value = true
    }

    fun closeAppGuide() {
        _isGuideReplayOpen.value = false
    }

    // ==================== Navigation ====================

    fun selectTab(tab: BottomNavTab) {
        _isSettingsOpen.value = false
        _detailDestination.value = null
        clearSelection()
        if (tab != BottomNavTab.TRACKS) {
            _isInlineSearchActive.value = false
        }
        _activeTab.value = tab
    }

    fun openDetail(destination: DetailDestination) {
        _isSettingsOpen.value = false
        clearSelection()
        _detailDestination.value = destination
    }

    fun closeDetail() {
        clearSelection()
        _detailDestination.value = null
    }

    fun openSettings() {
        _isNowPlayingOpen.value = false
        clearSelection()
        _isSettingsOpen.value = true
    }

    fun closeSettings() {
        _isSettingsOpen.value = false
    }

    fun openNowPlaying() {
        if (playbackState.value.currentTrack != null) {
            _isNowPlayingOpen.value = true
        }
    }

    fun collapseNowPlaying() {
        _isNowPlayingOpen.value = false
    }

    fun openMetadataEditor(track: Track) {
        _editingTrack.value = track
    }

    fun closeMetadataEditor() {
        _editingTrack.value = null
    }

    fun openTrackDetails(track: Track) {
        _detailsTrack.value = track
    }

    fun closeTrackDetails() {
        _detailsTrack.value = null
    }

    fun openAddToPlaylist(track: Track) {
        _addToPlaylistTrack.value = track
    }

    fun closeAddToPlaylist() {
        _addToPlaylistTrack.value = null
    }

    fun openBatchAddToPlaylist() {
        if (_selectedTrackIds.value.isNotEmpty()) {
            _isBatchAddToPlaylistOpen.value = true
        }
    }

    fun closeBatchAddToPlaylist() {
        _isBatchAddToPlaylistOpen.value = false
    }

    fun openInlineSearch() {
        clearSelection()
        _activeTab.value = BottomNavTab.TRACKS
        _detailDestination.value = null
        _isInlineSearchActive.value = true
    }

    fun closeInlineSearch() {
        _isInlineSearchActive.value = false
        _searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun refreshLibrary() {
        musicRepository.refreshLibrary()
    }

    fun ensurePlaybackConnected() {
        playbackController.ensureConnected()
    }

    fun pauseMainPlaybackForQuiz() {
        playbackController.pauseIfPlaying()
    }

    fun recordQuizResult(score: Int, bestStreak: Int): Boolean {
        return settingsRepository.recordQuizResult(score, bestStreak)
    }

    // ==================== Hidden Tracks ====================

    fun hideTrack(track: Track) {
        viewModelScope.launch {
            musicRepository.hideTrack(track.id)
            if (playbackState.value.playbackSource.type != PlaybackSourceType.HIDDEN_TRACKS) {
                playbackController.handleDeletedTracks(setOf(track.id))
            }
            emitMessage(currentStrings().trackHiddenMessage(track.title))
        }
    }

    fun hideSelectedTracks() {
        val ids = _selectedTrackIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            musicRepository.hideTracks(ids)
            if (playbackState.value.playbackSource.type != PlaybackSourceType.HIDDEN_TRACKS) {
                playbackController.handleDeletedTracks(ids.toSet())
            }
            clearSelection()
            emitMessage(currentStrings().tracksHiddenMessage(ids.size))
        }
    }

    fun unhideTrack(track: Track) {
        viewModelScope.launch {
            musicRepository.unhideTrack(track.id)
            emitMessage(currentStrings().trackUnhiddenMessage(track.title))
        }
    }

    // ==================== Multi-Select ====================

    fun toggleTrackSelection(trackId: Long) {
        _selectedTrackIds.update { current ->
            if (trackId in current) current - trackId else current + trackId
        }
    }

    fun selectAllTracks(ids: List<Long>) {
        _selectedTrackIds.value = ids.toSet()
    }

    fun clearSelection() {
        _selectedTrackIds.value = emptySet()
    }

    fun addSelectedTracksToPlaylist(playlist: UserPlaylist) {
        val ids = _selectedTrackIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            musicRepository.addTracksToPlaylist(playlist.id, ids)
            emitMessage(currentStrings().addedTracksToPlaylist(ids.size, playlist.name))
            clearSelection()
        }
    }

    fun createPlaylistWithSelected(name: String) {
        val ids = _selectedTrackIds.value.toList()
        val trimmed = name.trim()
        if (trimmed.isEmpty() || ids.isEmpty()) return
        viewModelScope.launch {
            val playlistId = musicRepository.createPlaylist(trimmed)
            musicRepository.addTracksToPlaylist(playlistId, ids)
            emitMessage(currentStrings().addedTracksToPlaylist(ids.size, trimmed))
            clearSelection()
        }
    }

    // ==================== Device File Deletion ====================

    fun requestDeleteTracks(tracksToDelete: List<Track>) {
        if (tracksToDelete.isNotEmpty()) {
            _pendingDeleteTracks.value = tracksToDelete
        }
    }

    fun dismissDeleteRequest() {
        _pendingDeleteTracks.value = emptyList()
    }

    fun createDeleteIntentSender(trackIds: List<Long>): IntentSender? =
        musicRepository.createMediaStoreDeleteIntentSender(trackIds)

    fun executeLegacyDelete(trackIds: List<Long>) {
        viewModelScope.launch {
            val count = musicRepository.deleteTracksLegacy(trackIds)
            if (count > 0) {
                finalizeDeletedTracks(trackIds)
            } else {
                emitMessage(currentStrings().deleteFailed)
            }
            dismissDeleteRequest()
        }
    }

    fun finalizeDeletedTracks(trackIds: List<Long>) {
        viewModelScope.launch {
            playbackController.handleDeletedTracks(trackIds.toSet())
            musicRepository.cleanupAfterDeviceDelete(trackIds)
            clearSelection()
            dismissDeleteRequest()
            emitMessage(currentStrings().tracksDeletedSuccess(trackIds.size))
        }
    }

    // ==================== Locate Current Track ====================

    fun locateCurrentTrack() {
        val state = playbackState.value
        val currentTrack = state.currentTrack ?: return
        val source = state.playbackSource

        _isNowPlayingOpen.value = false
        _isSettingsOpen.value = false
        clearSelection()

        when (source.type) {
            PlaybackSourceType.ALL_TRACKS -> {
                _detailDestination.value = null
                _isInlineSearchActive.value = false
                _activeTab.value = BottomNavTab.TRACKS
            }

            PlaybackSourceType.FAVORITES -> {
                _activeTab.value = BottomNavTab.PLAYLISTS
                _detailDestination.value = DetailDestination.Favorites
            }

            PlaybackSourceType.SMART_PLAYLIST -> {
                val smartType = SmartPlaylistType.fromKey(source.sourceId)
                if (smartType != null) {
                    _activeTab.value = BottomNavTab.PLAYLISTS
                    _detailDestination.value = DetailDestination.SmartPlaylist(smartType)
                } else {
                    _detailDestination.value = null
                    _activeTab.value = BottomNavTab.TRACKS
                }
            }

            PlaybackSourceType.PLAYLIST -> {
                val playlistId = source.sourceId.toLongOrNull()
                val existingPlaylist = userPlaylists.value.firstOrNull { it.id == playlistId }
                if (playlistId != null && existingPlaylist != null) {
                    _activeTab.value = BottomNavTab.PLAYLISTS
                    _detailDestination.value = DetailDestination.UserPlaylistDetail(
                        playlistId = playlistId,
                        title = existingPlaylist.name
                    )
                } else {
                    emitMessage(currentStrings().trackNotFoundInSource)
                    return
                }
            }

            PlaybackSourceType.FOLDER -> {
                _activeTab.value = BottomNavTab.FOLDERS
                _detailDestination.value = DetailDestination.FolderDetail(
                    relativePath = source.sourceId,
                    displayName = source.sourceTitle.ifBlank { currentStrings().internalStorage }
                )
            }

            PlaybackSourceType.HIDDEN_TRACKS -> {
                _activeTab.value = BottomNavTab.PLAYLISTS
                _detailDestination.value = DetailDestination.HiddenTracks
            }

            PlaybackSourceType.SEARCH -> {
                _detailDestination.value = null
                _activeTab.value = BottomNavTab.TRACKS
                _isInlineSearchActive.value = false
                _locateRequest.value = LocateTrackRequest(
                    trackId = currentTrack.id,
                    source = PlaybackSource(PlaybackSourceType.ALL_TRACKS)
                )
                return
            }
        }

        _locateRequest.value = LocateTrackRequest(
            trackId = currentTrack.id,
            source = source
        )
    }

    fun consumeLocateFound(trackId: Long) {
        _locateRequest.value = null
        triggerTrackHighlight(trackId)
    }

    fun consumeLocateNotFound() {
        _locateRequest.value = null
        emitMessage(currentStrings().trackNotFoundInSource)
    }

    private fun triggerTrackHighlight(trackId: Long) {
        highlightJob?.cancel()
        highlightJob = viewModelScope.launch {
            _highlightedTrackId.value = trackId
            delay(2_000L)
            _highlightedTrackId.value = null
        }
    }

    // ==================== Detail Track Observation ====================

    fun observeTracksForDetail(destination: DetailDestination): Flow<List<Track>> {
        return when (destination) {
            DetailDestination.Favorites -> musicRepository.favoriteTracks
            DetailDestination.HiddenTracks -> musicRepository.hiddenTracks
            is DetailDestination.SmartPlaylist -> musicRepository.observeSmartPlaylistTracks(destination.type)
            is DetailDestination.UserPlaylistDetail -> musicRepository.observePlaylistTracks(destination.playlistId)
            is DetailDestination.FolderDetail -> musicRepository.observeFolderTracks(destination.relativePath)
        }
    }

    fun observeSmartPlaylistTracks(type: SmartPlaylistType): Flow<List<Track>> =
        musicRepository.observeSmartPlaylistTracks(type)

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        musicRepository.observePlaylistTracks(playlistId)

    fun observeFolderTracks(relativePath: String): Flow<List<Track>> =
        musicRepository.observeFolderTracks(relativePath)

    // ==================== Playback Controls ====================

    fun playFromList(
        tracks: List<Track>,
        startIndex: Int,
        source: PlaybackSource,
        forceShuffle: Boolean? = null
    ) {
        playbackController.playFromList(tracks, startIndex, source, forceShuffle)
    }

    fun playFromSearch(track: Track) {
        playbackController.playFromSearch(
            selectedTrack = track,
            searchResults = searchResults.value,
            query = _searchQuery.value
        )
    }

    fun playNext(track: Track) {
        playbackController.playNext(track)
        emitMessage(currentStrings().addedToPlayNext(track.title))
    }

    fun togglePlayPause() = playbackController.togglePlayPause()
    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)
    fun skipToNext() = playbackController.skipToNext()
    fun skipToPrevious() = playbackController.skipToPrevious()
    fun skipToQueueIndex(index: Int, preservePauseState: Boolean = false) =
        playbackController.skipToQueueIndex(index, preservePauseState)
    fun toggleShuffle() = playbackController.toggleShuffle()
    fun cycleRepeatMode() = playbackController.cycleRepeatMode()
    fun setPlaybackSpeed(speed: Float) = playbackController.setPlaybackSpeed(speed)
    fun startSleepTimer(minutes: Int) {
        playbackController.startSleepTimer(minutes)
        emitMessage(currentStrings().sleepTimerSetMinutes(minutes))
    }
    fun setSleepAtEndOfTrack(enabled: Boolean) {
        playbackController.setSleepAtEndOfTrack(enabled)
        if (enabled) emitMessage(currentStrings().sleepAtEndOfTrack)
    }
    fun cancelSleepTimer() {
        playbackController.cancelSleepTimer()
        emitMessage(currentStrings().sleepTimerCancelled)
    }

    // ==================== Equalizer & Lyrics ====================

    fun setEqEnabled(enabled: Boolean) = audioEffectsManager.setEnabled(enabled)
    fun setEqBandLevel(bandIndex: Int, levelMb: Int) = audioEffectsManager.setBandLevel(bandIndex, levelMb)
    fun applyEqPreset(presetIndex: Int) = audioEffectsManager.applyPreset(presetIndex)
    fun setBassBoost(strength: Int) = audioEffectsManager.setBassBoost(strength)

    fun loadLyricsForTrack(track: Track) {
        viewModelScope.launch {
            _isLyricsLoading.value = true
            _currentLyrics.value = lyricsHelper.loadLyrics(track.id, track.contentUri)
            _isLyricsLoading.value = false
        }
    }

    fun saveLyricsForTrack(trackId: Long, text: String) {
        viewModelScope.launch {
            lyricsHelper.saveCustomLyrics(trackId, text)
            _currentLyrics.value = text.trim().ifBlank { null }
            emitMessage(currentStrings().lyricsSaved)
        }
    }

    // ==================== Favorites & Playlists ====================

    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch {
            musicRepository.toggleFavorite(trackId)
        }
    }

    fun createPlaylist(name: String, initialTrackId: Long? = null) {
        viewModelScope.launch {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@launch
            val id = musicRepository.createPlaylist(trimmed)
            if (initialTrackId != null) {
                musicRepository.addTrackToPlaylist(id, initialTrackId)
                emitMessage(currentStrings().addedToPlaylist(trimmed))
            }
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            musicRepository.renamePlaylist(playlistId, newName)
            val currentDetail = _detailDestination.value
            if (currentDetail is DetailDestination.UserPlaylistDetail && currentDetail.playlistId == playlistId) {
                _detailDestination.value = currentDetail.copy(title = newName.trim())
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            musicRepository.deletePlaylist(playlistId)
            val currentDetail = _detailDestination.value
            if (currentDetail is DetailDestination.UserPlaylistDetail && currentDetail.playlistId == playlistId) {
                _detailDestination.value = null
            }
        }
    }

    fun addTrackToPlaylist(playlist: UserPlaylist, trackId: Long) {
        viewModelScope.launch {
            musicRepository.addTrackToPlaylist(playlist.id, trackId)
            emitMessage(currentStrings().addedToPlaylist(playlist.name))
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            musicRepository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun importM3uPlaylist(sourceUri: Uri) {
        viewModelScope.launch {
            val strings = currentStrings()
            val libraryTracks = musicRepository.getTracksSnapshotForService()
            when (
                val result = m3uPlaylistManager.importPlaylistFromUri(
                    sourceUri = sourceUri,
                    availableTracks = libraryTracks,
                    fallbackName = strings.m3uDefaultImportedName
                )
            ) {
                is M3uImportResult.Success -> {
                    emitMessage(
                        strings.m3uImportSuccess(
                            result.playlistName,
                            result.matchedCount,
                            result.totalEntries
                        )
                    )
                }
                is M3uImportResult.NoMatches -> {
                    emitMessage(strings.m3uImportNoMatches(result.totalEntries))
                }
                M3uImportResult.EmptyFile -> {
                    emitMessage(strings.m3uImportEmpty)
                }
                M3uImportResult.Error -> {
                    emitMessage(strings.m3uImportFailed)
                }
            }
        }
    }

    fun exportUserPlaylistToM3u(playlist: UserPlaylist, destinationUri: Uri) {
        viewModelScope.launch {
            val allTracks = musicRepository.getTracksSnapshotForService()
            val playlistTracks = musicRepository.getPlaylistTracksSnapshot(playlist.id, allTracks)
            exportTracksToM3u(playlist.name, playlistTracks, destinationUri)
        }
    }

    fun exportTracksToM3u(playlistName: String, tracksToExport: List<Track>, destinationUri: Uri) {
        viewModelScope.launch {
            val strings = currentStrings()
            when (
                val result = m3uPlaylistManager.exportPlaylistToUri(
                    destinationUri = destinationUri,
                    playlistName = playlistName,
                    tracks = tracksToExport
                )
            ) {
                is M3uExportResult.Success -> emitMessage(strings.m3uExportSuccess(result.playlistName))
                M3uExportResult.EmptyPlaylist -> emitMessage(strings.m3uExportEmpty)
                M3uExportResult.Error -> emitMessage(strings.m3uExportFailed)
            }
        }
    }

    // ==================== Metadata Editor ====================

    fun saveMetadataOverride(
        trackId: Long,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        pickedArtworkUri: Uri?,
        removeCustomArtwork: Boolean
    ) {
        viewModelScope.launch {
            musicRepository.saveMetadataOverride(
                trackId = trackId,
                newTitle = newTitle,
                newArtist = newArtist,
                newAlbum = newAlbum,
                pickedArtworkUri = pickedArtworkUri,
                removeCustomArtwork = removeCustomArtwork
            ).onSuccess {
                emitMessage(currentStrings().metadataSaved)
            }
        }
    }

    fun resetMetadataOverride(trackId: Long) {
        viewModelScope.launch {
            musicRepository.resetMetadataOverride(trackId).onSuccess {
                emitMessage(currentStrings().metadataReset)
            }
        }
    }

    fun createMediaStoreWriteIntentSender(trackId: Long): IntentSender? =
        musicRepository.createMediaStoreWriteIntentSender(trackId)

    fun persistToMediaStoreAfterApproval(
        trackId: Long,
        title: String,
        artist: String,
        album: String
    ) {
        viewModelScope.launch {
            val ok = musicRepository.updateMediaStoreMetadata(trackId, title, artist, album)
            if (ok) {
                musicRepository.refreshLibrary()
                emitMessage(currentStrings().mediaStoreWriteSuccess)
            } else {
                emitMessage(currentStrings().mediaStoreWriteDenied)
            }
        }
    }

    // ==================== Settings & Backup ====================

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { settingsRepository.setLanguage(language) }
    }

    fun setSearchPlaybackEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSearchPlaybackEnabled(enabled) }
    }

    fun setSearchPlaybackMode(mode: SearchPlaybackMode) {
        viewModelScope.launch { settingsRepository.setSearchPlaybackMode(mode) }
    }

    fun setFolderFilterMode(mode: FolderFilterMode) {
        viewModelScope.launch { settingsRepository.setFolderFilterMode(mode) }
    }

    fun toggleFolderPath(normalizedPath: String) {
        viewModelScope.launch { settingsRepository.toggleFolderPath(normalizedPath) }
    }

    fun clearSelectedFolders() {
        viewModelScope.launch { settingsRepository.clearSelectedFolders() }
    }

    fun setMinDurationSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setMinDurationSeconds(seconds) }
    }

    fun setAutoPlayOnBluetooth(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoPlayOnBluetooth(enabled) }
    }

    fun exportBackup(destinationUri: Uri) {
        viewModelScope.launch {
            backupManager.exportBackupToUri(destinationUri)
                .onSuccess { emitMessage(currentStrings().backupExportSuccess) }
                .onFailure { emitMessage(currentStrings().backupError) }
        }
    }

    fun importBackup(sourceUri: Uri) {
        viewModelScope.launch {
            backupManager.importBackupFromUri(sourceUri)
                .onSuccess {
                    musicRepository.refreshLibrary()
                    emitMessage(currentStrings().backupImportSuccess)
                }
                .onFailure { emitMessage(currentStrings().backupError) }
        }
    }

    class Factory(
        private val musicRepository: MusicRepository,
        private val settingsRepository: SettingsRepository,
        private val playbackController: PlaybackController,
        private val backupManager: BackupManager,
        private val audioEffectsManager: AudioEffectsManager,
        private val lyricsHelper: LyricsHelper,
        private val m3uPlaylistManager: M3uPlaylistManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                musicRepository = musicRepository,
                settingsRepository = settingsRepository,
                playbackController = playbackController,
                backupManager = backupManager,
                audioEffectsManager = audioEffectsManager,
                lyricsHelper = lyricsHelper,
                m3uPlaylistManager = m3uPlaylistManager
            ) as T
        }
    }
}
