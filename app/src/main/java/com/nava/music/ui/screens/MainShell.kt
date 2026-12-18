package com.nava.music.ui.screens

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp as floatLerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.ui.components.AddToPlaylistDialog
import com.nava.music.ui.components.BatchAddToPlaylistDialog
import com.nava.music.ui.components.ConfirmDeleteTracksDialog
import com.nava.music.ui.components.MiniPlayer
import com.nava.music.ui.components.NavaQuizIcon
import com.nava.music.ui.components.TrackDetailsSheet
import com.nava.music.ui.components.shareTrackFile
import com.nava.music.ui.theme.LocalGlassTokens
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.NavaAmbientBackground
import com.nava.music.ui.viewmodel.BottomNavTab
import com.nava.music.ui.viewmodel.DetailDestination
import com.nava.music.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@Composable
fun MainShell(
    viewModel: MainViewModel
) {
    val strings = LocalStrings.current
    val glass = LocalGlassTokens.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val hasCompletedInitialLoad by viewModel.hasCompletedInitialLoad.collectAsStateWithLifecycle()
    val favoriteTracks by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val hiddenTracks by viewModel.hiddenTracks.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val visibleFolders by viewModel.visibleFolders.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val detailDestination by viewModel.detailDestination.collectAsStateWithLifecycle()
    val isSettingsOpen by viewModel.isSettingsOpen.collectAsStateWithLifecycle()
    val isNowPlayingOpen by viewModel.isNowPlayingOpen.collectAsStateWithLifecycle()
    val editingTrack by viewModel.editingTrack.collectAsStateWithLifecycle()
    val detailsTrack by viewModel.detailsTrack.collectAsStateWithLifecycle()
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
    var isQuizGameActive by remember { mutableStateOf(false) }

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

    val currentTrack = playbackState.currentTrack
    val hasMiniPlayer = currentTrack != null && !isSettingsOpen && !(activeTab == BottomNavTab.QUIZ && isQuizGameActive)

    // Continuous 0f (MiniPlayer) <-> 1f (Full NowPlayingSheet) morph progress
    val expandProgress = remember { Animatable(0f) }
    var isDraggingPlayer by remember { mutableStateOf(false) }

    LaunchedEffect(isNowPlayingOpen, hasMiniPlayer) {
        if (!isDraggingPlayer) {
            val target = if (isNowPlayingOpen && hasMiniPlayer) 1f else 0f
            expandProgress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 380f
                )
            )
        }
    }

    BackHandler(
        enabled = isNowPlayingOpen ||
            expandProgress.value > 0.05f ||
            isSettingsOpen ||
            detailDestination != null ||
            selectedTrackIds.isNotEmpty() ||
            isInlineSearchActive
    ) {
        when {
            isNowPlayingOpen || expandProgress.value > 0.05f -> viewModel.collapseNowPlaying()
            isSettingsOpen -> viewModel.closeSettings()
            selectedTrackIds.isNotEmpty() -> viewModel.clearSelection()
            isInlineSearchActive -> viewModel.closeInlineSearch()
            detailDestination != null -> viewModel.closeDetail()
        }
    }

    var navBarHeightPx by remember { mutableIntStateOf(0) }
    val navBarHeightDp = with(density) {
        if (navBarHeightPx > 0) navBarHeightPx.toDp() else 80.dp
    }
    val listBottomPadding = PaddingValues(bottom = if (hasMiniPlayer) 96.dp else 20.dp)

    NavaAmbientBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullHeightDp = maxHeight
            val fullHeightPx = with(density) { fullHeightDp.toPx() }.coerceAtLeast(1f)
            val p = expandProgress.value.coerceIn(0f, 1f)

            // Main app content with subtle depth scale when player expands
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val contentScale = floatLerp(1f, 0.94f, p)
                        scaleX = contentScale
                        scaleY = contentScale
                    }
            ) {
                Scaffold(
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.padding(bottom = if (hasMiniPlayer) 84.dp else 8.dp)
                        )
                    },
                    bottomBar = {
                        if (!isSettingsOpen) {
                            val navShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                            val navSlideRatio = (p / 0.42f).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { navBarHeightPx = it.height }
                                    .graphicsLayer {
                                        translationY = navSlideRatio * size.height
                                        alpha = (1f - navSlideRatio).coerceIn(0f, 1f)
                                    }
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
                                    NavigationBarItem(
                                        selected = activeTab == BottomNavTab.QUIZ,
                                        onClick = { viewModel.selectTab(BottomNavTab.QUIZ) },
                                        icon = { Icon(NavaQuizIcon, contentDescription = strings.tabQuiz) },
                                        label = { Text(strings.tabQuiz, maxLines = 1) },
                                        colors = itemColors
                                    )
                                }
                            }
                        }
                    },
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground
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
                                            currentTrackId = currentTrack?.id,
                                            isPlaying = playbackState.isPlaying,
                                            settings = settings,
                                            isRefreshing = isRefreshing,
                                            hasCompletedInitialLoad = hasCompletedInitialLoad,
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
                                            onShowDetails = { viewModel.openTrackDetails(it) },
                                            onShareTrack = { track ->
                                                shareTrackFile(
                                                    context = context,
                                                    track = track,
                                                    chooserTitle = strings.shareTrackChooserTitle,
                                                    onError = { viewModel.emitMessage(strings.shareTrackFailed) }
                                                )
                                            },
                                            onHideTrack = { viewModel.hideTrack(it) },
                                            onDeleteTrack = { viewModel.requestDeleteTracks(listOf(it)) },
                                            onToggleSelectTrack = { viewModel.toggleTrackSelection(it) },
                                            onSelectAllTracks = { viewModel.selectAllTracks(it) },
                                            onClearSelection = { viewModel.clearSelection() },
                                            onBatchAddToPlaylist = { viewModel.openBatchAddToPlaylist() },
                                            onBatchHideSelected = { viewModel.hideSelectedTracks() },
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
                                            hiddenCount = hiddenTracks.size,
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

                                    BottomNavTab.QUIZ -> {
                                        MusicQuizScreen(
                                            viewModel = viewModel,
                                            allTracks = tracks,
                                            favoriteTracks = favoriteTracks,
                                            userPlaylists = userPlaylists,
                                            folders = visibleFolders,
                                            bottomContentPadding = listBottomPadding,
                                            onQuizActiveChanged = { active -> isQuizGameActive = active },
                                            onOpenSettings = { viewModel.openSettings() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Smooth backdrop scrim behind the expanding player (never washes out the player itself)
            if (p > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f * p))
                )
            }

            // Unified Continuous Morphing Player Container (MiniPlayer <-> Full NowPlayingSheet)
            if (hasMiniPlayer && currentTrack != null) {
                val miniHeightDp = 74.dp
                val containerHeight = lerp(miniHeightDp, fullHeightDp, p)
                val horizontalPad = lerp(12.dp, 0.dp, p)
                val bottomPad = lerp(navBarHeightDp + 6.dp, 0.dp, p)
                val cornerRadius = lerp(22.dp, 0.dp, p)
                val containerShape = RoundedCornerShape(cornerRadius)
                val dragSpanPx = (fullHeightPx - with(density) { (miniHeightDp + navBarHeightDp).toPx() })
                    .coerceAtLeast(220f)

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = horizontalPad,
                            end = horizontalPad,
                            bottom = bottomPad
                        )
                        .height(containerHeight)
                        .clip(containerShape)
                        .background(
                            if (p > 0.02f) MaterialTheme.colorScheme.background else Color.Transparent
                        )
                        .pointerInput(dragSpanPx) {
                            var startProgress = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    isDraggingPlayer = true
                                    startProgress = expandProgress.value
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    val delta = -dragAmount / dragSpanPx
                                    val next = (expandProgress.value + delta).coerceIn(0f, 1f)
                                    scope.launch { expandProgress.snapTo(next) }
                                },
                                onDragEnd = {
                                    val cur = expandProgress.value
                                    val shouldExpand = if (startProgress < 0.5f) {
                                        cur > 0.16f
                                    } else {
                                        cur > 0.82f
                                    }
                                    scope.launch {
                                        if (shouldExpand) {
                                            viewModel.openNowPlaying()
                                            expandProgress.animateTo(
                                                targetValue = 1f,
                                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f)
                                            )
                                        } else {
                                            viewModel.collapseNowPlaying()
                                            expandProgress.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f)
                                            )
                                        }
                                        isDraggingPlayer = false
                                    }
                                },
                                onDragCancel = {
                                    val target = if (isNowPlayingOpen) 1f else 0f
                                    scope.launch {
                                        expandProgress.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f)
                                        )
                                        isDraggingPlayer = false
                                    }
                                }
                            )
                        }
                ) {
                    // Full NowPlayingSheet morphs in smoothly while remaining 100% solid opaque
                    if (p > 0.02f) {
                        val sheetAlpha = ((p - 0.08f) / 0.32f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = sheetAlpha }
                        ) {
                            NowPlayingSheet(
                                viewModel = viewModel,
                                onDismiss = { viewModel.collapseNowPlaying() }
                            )
                        }
                    }

                    // MiniPlayer cross-fades cleanly at the collapsed end of the same card
                    if (p < 0.42f) {
                        val miniAlpha = (1f - (p / 0.30f)).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .graphicsLayer { alpha = miniAlpha }
                        ) {
                            MiniPlayer(
                                track = currentTrack,
                                isPlaying = playbackState.isPlaying,
                                durationMs = playbackState.durationMs,
                                positionMsFlow = viewModel.playbackPositionMs,
                                onOpenNowPlaying = { viewModel.openNowPlaying() },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onSkipNext = { viewModel.skipToNext() },
                                onLocateTrack = { viewModel.locateCurrentTrack() }
                            )
                        }
                    }
                }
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

            detailsTrack?.let { track ->
                TrackDetailsSheet(
                    track = track,
                    onDismiss = { viewModel.closeTrackDetails() }
                )
            }
        }
    }
}
