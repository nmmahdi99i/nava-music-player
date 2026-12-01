package com.nava.music.ui.viewmodel

import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nava.music.data.backup.BackupManager
import com.nava.music.data.local.prefs.SettingsRepository
import com.nava.music.data.repository.MusicRepository
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.AudioFolder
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
import kotlinx.coroutines.launch

enum class BottomNavTab {
    TRACKS,
    PLAYLISTS,
    FOLDERS,
    SEARCH
}

@Immutable
sealed interface DetailDestination {
    data object Favorites : DetailDestination
    data class SmartPlaylist(val type: SmartPlaylistType) : DetailDestination
    data class UserPlaylistDetail(val playlistId: Long, val title: String) : DetailDestination
    data class FolderDetail(val relativePath: String, val displayName: String) : DetailDestination
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackController: PlaybackController,
    private val backupManager: BackupManager
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    val tracks: StateFlow<List<Track>> = musicRepository.tracks
    val favoriteTracks: StateFlow<List<Track>> = musicRepository.favoriteTracks
    val userPlaylists: StateFlow<List<UserPlaylist>> = musicRepository.userPlaylists
    val visibleFolders: StateFlow<List<AudioFolder>> = musicRepository.visibleFolders
    val allDeviceFolders: StateFlow<List<AudioFolder>> = musicRepository.allDeviceFolders
    val playbackState: StateFlow<PlaybackUiState> = playbackController.uiState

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

    private val _addToPlaylistTrack = MutableStateFlow<Track?>(null)
    val addToPlaylistTrack: StateFlow<Track?> = _addToPlaylistTrack.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val searchResults: StateFlow<List<Track>> = _searchQuery
        .flatMapLatest { query -> musicRepository.searchTracks(query) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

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

    // ==================== Navigation ====================

    fun selectTab(tab: BottomNavTab) {
        _isSettingsOpen.value = false
        _detailDestination.value = null
        _activeTab.value = tab
    }

    fun openDetail(destination: DetailDestination) {
        _isSettingsOpen.value = false
        _detailDestination.value = destination
    }

    fun closeDetail() {
        _detailDestination.value = null
    }

    fun openSettings() {
        _isNowPlayingOpen.value = false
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

    fun openAddToPlaylist(track: Track) {
        _addToPlaylistTrack.value = track
    }

    fun closeAddToPlaylist() {
        _addToPlaylistTrack.value = null
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun refreshLibrary() {
        musicRepository.refreshLibrary()
    }

    // ==================== Locate Current Track (Location Pin) ====================

    fun locateCurrentTrack() {
        val state = playbackState.value
        val currentTrack = state.currentTrack ?: return
        val source = state.playbackSource

        // 1. Smoothly collapse Now Playing & Settings
        _isNowPlayingOpen.value = false
        _isSettingsOpen.value = false

        // 2. Navigate directly to exact playback origin
        when (source.type) {
            PlaybackSourceType.ALL_TRACKS -> {
                _detailDestination.value = null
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
                    // Playlist was deleted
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

            PlaybackSourceType.SEARCH -> {
                _detailDestination.value = null
                _activeTab.value = BottomNavTab.SEARCH
                if (source.sourceId.isNotBlank() && _searchQuery.value != source.sourceId) {
                    _searchQuery.value = source.sourceId
                }
            }
        }

        // 3. Emit locate request for destination LazyColumn to center-scroll & glow-highlight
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
            is DetailDestination.SmartPlaylist -> musicRepository.observeSmartPlaylistTracks(destination.type)
            is DetailDestination.UserPlaylistDetail -> musicRepository.observePlaylistTracks(destination.playlistId)
            is DetailDestination.FolderDetail -> musicRepository.observeFolderTracks(destination.relativePath)
        }
    }

    fun observeSmartPlaylistTracks(type: SmartPlaylistType): Flow<List<Track>> =
        musicRepository.observeSmartPlaylistTracks(type)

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
    fun skipToQueueIndex(index: Int) = playbackController.skipToQueueIndex(index)
    fun toggleShuffle() = playbackController.toggleShuffle()
    fun cycleRepeatMode() = playbackController.cycleRepeatMode()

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
        private val backupManager: BackupManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                musicRepository = musicRepository,
                settingsRepository = settingsRepository,
                playbackController = playbackController,
                backupManager = backupManager
            ) as T
        }
    }
}
