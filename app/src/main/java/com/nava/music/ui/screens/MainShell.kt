package com.nava.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.ui.components.AddToPlaylistDialog
import com.nava.music.ui.components.MiniPlayer
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.viewmodel.BottomNavTab
import com.nava.music.ui.viewmodel.DetailDestination
import com.nava.music.ui.viewmodel.MainViewModel

@Composable
fun MainShell(
    viewModel: MainViewModel
) {
    val strings = LocalStrings.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val favoriteTracks by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val visibleFolders by viewModel.visibleFolders.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val detailDestination by viewModel.detailDestination.collectAsStateWithLifecycle()
    val isSettingsOpen by viewModel.isSettingsOpen.collectAsStateWithLifecycle()
    val isNowPlayingOpen by viewModel.isNowPlayingOpen.collectAsStateWithLifecycle()
    val editingTrack by viewModel.editingTrack.collectAsStateWithLifecycle()
    val addToPlaylistTrack by viewModel.addToPlaylistTrack.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val locateRequest by viewModel.locateRequest.collectAsStateWithLifecycle()
    val highlightedTrackId by viewModel.highlightedTrackId.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // Handle Android Back cleanly across overlays and sub-screens
    BackHandler(enabled = isNowPlayingOpen || isSettingsOpen || detailDestination != null) {
        when {
            isNowPlayingOpen -> viewModel.collapseNowPlaying()
            isSettingsOpen -> viewModel.closeSettings()
            detailDestination != null -> viewModel.closeDetail()
        }
    }

    val hasMiniPlayer = playbackState.currentTrack != null && !isSettingsOpen
    val listBottomPadding = PaddingValues(bottom = if (hasMiniPlayer) 100.dp else 20.dp)

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = if (hasMiniPlayer) 78.dp else 8.dp)
                )
            },
            bottomBar = {
                if (!isSettingsOpen) {
                    Column {
                        AnimatedVisibility(
                            visible = hasMiniPlayer,
                            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
                        ) {
                            MiniPlayer(
                                playbackState = playbackState,
                                onOpenNowPlaying = { viewModel.openNowPlaying() },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onSkipNext = { viewModel.skipToNext() },
                                onLocateTrack = { viewModel.locateCurrentTrack() }
                            )
                        }

                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp
                        ) {
                            NavigationBarItem(
                                selected = activeTab == BottomNavTab.TRACKS && detailDestination == null,
                                onClick = { viewModel.selectTab(BottomNavTab.TRACKS) },
                                icon = { Icon(Icons.Rounded.MusicNote, contentDescription = strings.tabTracks) },
                                label = { Text(strings.tabTracks, maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = activeTab == BottomNavTab.PLAYLISTS,
                                onClick = { viewModel.selectTab(BottomNavTab.PLAYLISTS) },
                                icon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = strings.tabPlaylists
                                    )
                                },
                                label = { Text(strings.tabPlaylists, maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = activeTab == BottomNavTab.FOLDERS,
                                onClick = { viewModel.selectTab(BottomNavTab.FOLDERS) },
                                icon = { Icon(Icons.Rounded.Folder, contentDescription = strings.tabFolders) },
                                label = { Text(strings.tabFolders, maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = activeTab == BottomNavTab.SEARCH,
                                onClick = { viewModel.selectTab(BottomNavTab.SEARCH) },
                                icon = { Icon(Icons.Rounded.Search, contentDescription = strings.tabSearch) },
                                label = { Text(strings.tabSearch, maxLines = 1) }
                            )
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    isSettingsOpen -> {
                        SettingsScreen(
                            viewModel = viewModel,
                            onBack = { viewModel.closeSettings() }
                        )
                    }

                    detailDestination != null -> {
                        val dest = detailDestination!!
                        PlaylistDetailScreen(
                            destination = dest,
                            viewModel = viewModel,
                            playbackState = playbackState,
                            locateRequest = locateRequest,
                            highlightedTrackId = highlightedTrackId,
                            bottomContentPadding = listBottomPadding,
                            onBack = { viewModel.closeDetail() }
                        )
                    }

                    else -> {
                        when (activeTab) {
                            BottomNavTab.TRACKS -> {
                                TracksScreen(
                                    tracks = tracks,
                                    playbackState = playbackState,
                                    locateRequest = locateRequest,
                                    highlightedTrackId = highlightedTrackId,
                                    bottomContentPadding = listBottomPadding,
                                    onPlayTrack = { list, idx, src, shuffle ->
                                        viewModel.playFromList(list, idx, src, shuffle)
                                    },
                                    onPlayNext = { viewModel.playNext(it) },
                                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                                    onAddToPlaylist = { viewModel.openAddToPlaylist(it) },
                                    onEditMetadata = { viewModel.openMetadataEditor(it) },
                                    onRefresh = { viewModel.refreshLibrary() },
                                    onOpenSettings = { viewModel.openSettings() },
                                    onLocateFound = { viewModel.consumeLocateFound(it) },
                                    onLocateNotFound = { viewModel.consumeLocateNotFound() }
                                )
                            }

                            BottomNavTab.PLAYLISTS -> {
                                PlaylistsScreen(
                                    viewModel = viewModel,
                                    favoritesCount = favoriteTracks.size,
                                    userPlaylists = userPlaylists,
                                    bottomContentPadding = listBottomPadding,
                                    onOpenDetail = { viewModel.openDetail(it) },
                                    onOpenSettings = { viewModel.openSettings() }
                                )
                            }

                            BottomNavTab.FOLDERS -> {
                                FoldersScreen(
                                    folders = visibleFolders,
                                    bottomContentPadding = listBottomPadding,
                                    onOpenFolder = { folder ->
                                        viewModel.openDetail(
                                            DetailDestination.FolderDetail(
                                                relativePath = folder.relativePath,
                                                displayName = folder.displayName
                                            )
                                        )
                                    },
                                    onOpenSettings = { viewModel.openSettings() }
                                )
                            }

                            BottomNavTab.SEARCH -> {
                                SearchScreen(
                                    query = searchQuery,
                                    results = searchResults,
                                    settings = settings,
                                    playbackState = playbackState,
                                    locateRequest = locateRequest,
                                    highlightedTrackId = highlightedTrackId,
                                    bottomContentPadding = listBottomPadding,
                                    onQueryChange = { viewModel.updateSearchQuery(it) },
                                    onPlayFromSearch = { viewModel.playFromSearch(it) },
                                    onPlayNext = { viewModel.playNext(it) },
                                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                                    onAddToPlaylist = { viewModel.openAddToPlaylist(it) },
                                    onEditMetadata = { viewModel.openMetadataEditor(it) },
                                    onOpenSettings = { viewModel.openSettings() },
                                    onLocateFound = { viewModel.consumeLocateFound(it) },
                                    onLocateNotFound = { viewModel.consumeLocateNotFound() }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Now Playing Sheet Overlay (implemented in Phase 4)
        AnimatedVisibility(
            visible = isNowPlayingOpen && playbackState.currentTrack != null,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 320)
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = 280)
            ) + fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            NowPlayingSheet(
                viewModel = viewModel,
                onDismiss = { viewModel.collapseNowPlaying() }
            )
        }

        // Add to Playlist Dialog
        addToPlaylistTrack?.let { track ->
            AddToPlaylistDialog(
                track = track,
                playlists = userPlaylists,
                onDismiss = { viewModel.closeAddToPlaylist() },
                onSelectPlaylist = { playlist -> viewModel.addTrackToPlaylist(playlist, track.id) },
                onCreateNewPlaylist = { name -> viewModel.createPlaylist(name, initialTrackId = track.id) }
            )
        }

        // Hybrid Metadata & Artwork Editor Dialog (implemented in Phase 4)
        editingTrack?.let { track ->
            MetadataEditorDialog(
                track = track,
                viewModel = viewModel,
                onDismiss = { viewModel.closeMetadataEditor() }
            )
        }
    }
}
