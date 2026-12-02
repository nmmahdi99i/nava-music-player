package com.nava.music.ui.screens

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.ui.components.AddToPlaylistDialog
import com.nava.music.ui.components.BatchAddToPlaylistDialog
import com.nava.music.ui.components.ConfirmDeleteTracksDialog
import com.nava.music.ui.components.MiniPlayer
import com.nava.music.ui.theme.LocalGlassTokens
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.NavaAmbientBackground
import com.nava.music.ui.viewmodel.BottomNavTab
import com.nava.music.ui.viewmodel.DetailDestination
import com.nava.music.ui.viewmodel.MainViewModel

@Composable
fun MainShell(
    viewModel: MainViewModel
) {
    val strings = LocalStrings.current
    val glass = LocalGlassTokens.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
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
    val isBatchAddToPlaylistOpen by viewModel.isBatchAddToPlaylistOpen.collectAsStateWithLifecycle()

    val isInlineSearchActive by viewModel.isInlineSearchActive.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val selectedTrackIds by viewModel.selectedTrackIds.collectAsStateWithLifecycle()
    val pendingDeleteTracks by viewModel.pendingDeleteTracks.collectAsStateWithLifecycle()

    val locateRequest by viewModel.locateRequest.collectAsStateWithLifecycle()
    val highlightedTrackId by viewModel.highlightedTrackId.collectAsStateWithLifecycle()

    var showLegacyDeleteDialog by remember { mutableStateOf(false) }

    val mediaStoreDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val ids = viewModel.pendingDeleteTracks.value.map { it.id }
        if (result.resultCode == Activity.RESULT_OK && ids.isNotEmpty()) {
            viewModel.finalizeDeletedTracks(ids)
        } else {
            viewModel.dismissDeleteRequest()
        }
    }

    LaunchedEffect(pendingDeleteTracks) {
        if (pendingDeleteTracks.isEmpty()) {
            showLegacyDeleteDialog = false
            return@LaunchedEffect
        }
        val ids = pendingDeleteTracks.map { it.id }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sender = viewModel.createDeleteIntentSender(ids)
            if (sender != null) {
                mediaStoreDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } else {
                showLegacyDeleteDialog = true
            }
        } else {
            showLegacyDeleteDialog = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(
        enabled = isNowPlayingOpen ||
            isSettingsOpen ||
            detailDestination != null ||
            selectedTrackIds.isNotEmpty() ||
            isInlineSearchActive
    ) {
        when {
            isNowPlayingOpen -> viewModel.collapseNowPlaying()
            isSettingsOpen -> viewModel.closeSettings()
            selectedTrackIds.isNotEmpty() -> viewModel.clearSelection()
            isInlineSearchActive -> viewModel.closeInlineSearch()
            detailDestination != null -> viewModel.closeDetail()
        }
    }

    val hasMiniPlayer = playbackState.currentTrack != null && !isSettingsOpen
    val listBottomPadding = PaddingValues(bottom = if (hasMiniPlayer) 104.dp else 20.dp)

    NavaAmbientBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(bottom = if (hasMiniPlayer) 82.dp else 8.dp)
                    )
                },
                bottomBar = {
                    if (!isSettingsOpen) {
                        Column(modifier = Modifier.fillMaxWidth()) {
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

                            // نوار ناوبری شیشه‌ای ۳تبه (جستجو به بالای صفحه اصلی منتقل شد)
                            val navShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(navShape)
                                    .background(glass.barBackground)
                                    .border(0.8.dp, glass.barBorder, navShape)
                            ) {
                                NavigationBar(
                                    containerColor = Color.Transparent,
                                    tonalElevation = 0.dp
                                ) {
                                    val itemColors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == BottomNavTab.TRACKS && detailDestination == null,
                                        onClick = { viewModel.selectTab(BottomNavTab.TRACKS) },
                                        icon = { Icon(Icons.Rounded.MusicNote, contentDescription = strings.tabTracks) },
                                        label = { Text(strings.tabTracks, maxLines = 1) },
                                        colors = itemColors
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
                                        label = { Text(strings.tabPlaylists, maxLines = 1) },
                                        colors = itemColors
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == BottomNavTab.FOLDERS,
                                        onClick = { viewModel.selectTab(BottomNavTab.FOLDERS) },
                                        icon = { Icon(Icons.Rounded.Folder, contentDescription = strings.tabFolders) },
                                        label = { Text(strings.tabFolders, maxLines = 1) },
                                        colors = itemColors
                                    )
                                }
                            }
                        }
                    }
                },
                containerColor = Color.Transparent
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
                                        settings = settings,
                                        isRefreshing = isRefreshing,
                                        isSearchActive = isInlineSearchActive,
                                        searchQuery = searchQuery,
                                        searchResults = searchResults,
                                        selectedTrackIds = selectedTrackIds,
                                        locateRequest = locateRequest,
                                        highlightedTrackId = highlightedTrackId,
                                        bottomContentPadding = listBottomPadding,
                                        onOpenSearch = { viewModel.openInlineSearch() },
                                        onCloseSearch = { viewModel.closeInlineSearch() },
                                        onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                                        onPlayFromSearch = { viewModel.playFromSearch(it) },
                                        onPlayTrack = { list, idx, src, shuffle ->
                                            viewModel.playFromList(list, idx, src, shuffle)
                                        },
                                        onPlayNext = { viewModel.playNext(it) },
                                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                                        onAddToPlaylist = { viewModel.openAddToPlaylist(it) },
                                        onEditMetadata = { viewModel.openMetadataEditor(it) },
                                        onDeleteTrack = { viewModel.requestDeleteTracks(listOf(it)) },
                                        onToggleSelectTrack = { viewModel.toggleTrackSelection(it) },
                                        onSelectAllTracks = { viewModel.selectAllTracks(it) },
                                        onClearSelection = { viewModel.clearSelection() },
                                        onBatchAddToPlaylist = { viewModel.openBatchAddToPlaylist() },
                                        onBatchDeleteSelected = { viewModel.requestDeleteTracks(it) },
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
                            }
                        }
                    }
                }
            }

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

            addToPlaylistTrack?.let { track ->
                AddToPlaylistDialog(
                    track = track,
                    playlists = userPlaylists,
                    onDismiss = { viewModel.closeAddToPlaylist() },
                    onSelectPlaylist = { playlist -> viewModel.addTrackToPlaylist(playlist, track.id) },
                    onCreateNewPlaylist = { name -> viewModel.createPlaylist(name, initialTrackId = track.id) }
                )
            }

            if (isBatchAddToPlaylistOpen && selectedTrackIds.isNotEmpty()) {
                BatchAddToPlaylistDialog(
                    selectedCount = selectedTrackIds.size,
                    playlists = userPlaylists,
                    onDismiss = { viewModel.closeBatchAddToPlaylist() },
                    onSelectPlaylist = { playlist -> viewModel.addSelectedTracksToPlaylist(playlist) },
                    onCreateNewPlaylist = { name -> viewModel.createPlaylistWithSelected(name) }
                )
            }

            if (showLegacyDeleteDialog && pendingDeleteTracks.isNotEmpty()) {
                ConfirmDeleteTracksDialog(
                    trackCount = pendingDeleteTracks.size,
                    onDismiss = {
                        showLegacyDeleteDialog = false
                        viewModel.dismissDeleteRequest()
                    },
                    onConfirmDelete = {
                        showLegacyDeleteDialog = false
                        viewModel.executeLegacyDelete(pendingDeleteTracks.map { it.id })
                    }
                )
            }

            editingTrack?.let { track ->
                MetadataEditorDialog(
                    track = track,
                    viewModel = viewModel,
                    onDismiss = { viewModel.closeMetadataEditor() }
                )
            }
        }
    }
}
