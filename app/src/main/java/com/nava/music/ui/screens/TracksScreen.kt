package com.nava.music.ui.screens

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.LocateTrackRequest
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.Track
import com.nava.music.ui.components.TrackRow
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.navaGlassCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TracksScreen(
    tracks: List<Track>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    settings: AppSettings,
    isRefreshing: Boolean,
    hasCompletedInitialLoad: Boolean,
    isSearchActive: Boolean,
    searchQuery: String,
    searchResults: List<Track>,
    selectedTrackIds: Set<Long>,
    locateRequest: LocateTrackRequest?,
    highlightedTrackId: Long?,
    bottomContentPadding: PaddingValues,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPlayFromSearch: (Track) -> Unit,
    onPlayTrack: (List<Track>, Int, PlaybackSource, Boolean?) -> Unit,
    onPlayNext: (Track) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onShowDetails: (Track) -> Unit,
    onShareTrack: (Track) -> Unit,
    onHideTrack: (Track) -> Unit,
    onDeleteTrack: (Track) -> Unit,
    onToggleSelectTrack: (Long) -> Unit,
    onSelectAllTracks: (List<Long>) -> Unit,
    onClearSelection: () -> Unit,
    onBatchAddToPlaylist: () -> Unit,
    onBatchHideSelected: () -> Unit,
    onBatchDeleteSelected: (List<Track>) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onLocateFound: (Long) -> Unit,
    onLocateNotFound: () -> Unit
) {
    val strings = LocalStrings.current
    val isPersian = strings.appName == "نوا"
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }

    val sortPrefs = remember {
        context.getSharedPreferences("nava_ui_prefs", Context.MODE_PRIVATE)
    }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var sortMode by remember {
        mutableIntStateOf(sortPrefs.getInt("tracks_sort_mode", 0))
    }

    val sortOptions = remember(isPersian) {
        if (isPersian) {
            listOf(
                "نام آهنگ (الف تا ی)",
                "تاریخ افزوده شدن (جدیدترین)",
                "تاریخ افزوده شدن (قدیمی‌ترین)",
                "نام خواننده",
                "بیشترین پخش"
            )
        } else {
            listOf(
                "Title (A–Z)",
                "Date Added (Newest)",
                "Date Added (Oldest)",
                "Artist",
                "Most Played"
            )
        }
    }

    val sortedTracks = remember(tracks, sortMode) {
        when (sortMode) {
            1 -> tracks.sortedByDescending { it.dateAddedSec }
            2 -> tracks.sortedBy { it.dateAddedSec }
            3 -> tracks.sortedBy { it.artist.lowercase() }
            4 -> tracks.sortedByDescending { it.playCount }
            else -> tracks
        }
    }

    val isSelectionMode = selectedTrackIds.isNotEmpty()
    val showingSearchResults = isSearchActive && searchQuery.isNotBlank()
    val displayedTracks = if (showingSearchResults) searchResults else sortedTracks

    val source = remember(strings.tabTracks) {
        PlaybackSource(
            type = PlaybackSourceType.ALL_TRACKS,
            sourceId = "all",
            sourceTitle = strings.tabTracks
        )
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(sortMode) {
        if (!showingSearchResults && sortedTracks.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(locateRequest?.timestamp, sortedTracks) {
        val req = locateRequest ?: return@LaunchedEffect
        if (req.source.type != PlaybackSourceType.ALL_TRACKS) return@LaunchedEffect
        val idx = sortedTracks.indexOfFirst { it.id == req.trackId }
        if (idx >= 0) {
            listState.animateScrollToCenteredItem(
                itemIndex = idx + 1,
                estimatedItemHeightPx = with(density) { 74.dp.roundToPx() }
            )
            onLocateFound(req.trackId)
        } else {
            onLocateNotFound()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        when {
            isSelectionMode -> {
                TopAppBar(
                    title = {
                        Text(
                            text = strings.selectedCount(selectedTrackIds.size),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.close)
                        }
                    },
                    actions = {
                        IconButton(onClick = { onSelectAllTracks(displayedTracks.map { it.id }) }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = strings.selectAll)
                        }
                        IconButton(onClick = onBatchAddToPlaylist) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = strings.addToPlaylist
                            )
                        }
                        IconButton(onClick = onBatchHideSelected) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = strings.hideTrack
                            )
                        }
                        IconButton(
                            onClick = {
                                val targets = tracks.filter { it.id in selectedTrackIds }
                                onBatchDeleteSelected(targets)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = strings.deleteFromDevice,
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    )
                )
            }

            isSearchActive -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = onCloseSearch) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings.back,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 22.sp
                            ),
                            placeholder = {
                                Text(
                                    text = strings.searchPlaceholder,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = strings.close,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            maxLines = 1,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.82f),
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 58.dp)
                                .focusRequester(searchFocusRequester)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val badgeText = when {
                        !settings.searchPlaybackEnabled -> strings.searchModeBadgeNormal
                        settings.searchPlaybackMode == SearchPlaybackMode.REPEAT_TRACK -> strings.searchModeBadgeRepeat
                        settings.searchPlaybackMode == SearchPlaybackMode.STOP_AFTER_TRACK -> strings.searchModeBadgeStop
                        else -> strings.searchModeBadgeNormal
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .navaGlassCard(
                                shape = RoundedCornerShape(13.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RepeatOne,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            else -> {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = strings.appName,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (hasCompletedInitialLoad || sortedTracks.isNotEmpty()) {
                                Text(
                                    text = strings.tracksCount(sortedTracks.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenSearch) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = strings.tabSearch,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Box {
                            IconButton(onClick = { sortMenuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            if (sortMenuExpanded) {
                                DropdownMenu(
                                    expanded = true,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    sortOptions.forEachIndexed { index, label ->
                                        val selected = sortMode == index
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = label,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    }
                                                )
                                            },
                                            trailingIcon = if (selected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            } else null,
                                            onClick = {
                                                sortMode = index
                                                sortPrefs.edit().putInt("tracks_sort_mode", index).apply()
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings.settings,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            if (showingSearchResults && searchResults.isEmpty()) {
                EmptyLibraryPlaceholder(
                    title = strings.searchNoResults,
                    subtitle = ""
                )
            } else if (displayedTracks.isEmpty() && hasCompletedInitialLoad) {
                EmptyLibraryPlaceholder(
                    title = strings.noTracksTitle,
                    subtitle = strings.noTracksSubtitle,
                    actionLabel = strings.refreshLibrary,
                    onAction = onRefresh
                )
            } else if (displayedTracks.isNotEmpty()) {
                var isFastScrolling by remember { mutableStateOf(false) }
                var dragFraction by remember { mutableFloatStateOf(0f) }
                var fastScrollLetter by remember { mutableStateOf("") }
                var railHeightPx by remember { mutableFloatStateOf(1f) }
                var showScrollbar by remember { mutableStateOf(false) }

                val totalItems = sortedTracks.size
                val scrollFraction by remember(totalItems) {
                    derivedStateOf {
                        val visibleCount = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
                        val maxFirst = (totalItems - visibleCount + 1).coerceAtLeast(1)
                        (listState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
                    }
                }

                LaunchedEffect(listState.isScrollInProgress, isFastScrolling) {
                    if (listState.isScrollInProgress || isFastScrolling) {
                        showScrollbar = true
                    } else {
                        delay(1_200L)
                        showScrollbar = false
                    }
                }

                val scrollbarAlpha by animateFloatAsState(
                    targetValue = if (showScrollbar) 1f else 0f,
                    animationSpec = tween(durationMillis = 260),
                    label = "fastScrollAlpha"
                )

                val thumbHeightPx = with(density) { 48.dp.toPx() }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        contentPadding = bottomContentPadding,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!showingSearchResults) {
                            item(key = "tracks_header_actions") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { onPlayTrack(sortedTracks, 0, source, false) },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.playAll)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            val randomStart = sortedTracks.indices.random()
                                            onPlayTrack(sortedTracks, randomStart, source, true)
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                    ) {
                                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(19.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.shuffleAll)
                                    }
                                }
                            }
                        }

                        itemsIndexed(
                            items = displayedTracks,
                            key = { _, track -> track.id }
                        ) { index, track ->
                            val isSelected = track.id in selectedTrackIds
                            TrackRow(
                                track = track,
                                isCurrentTrack = currentTrackId == track.id,
                                isPlaying = isPlaying,
                                isHighlighted = highlightedTrackId == track.id,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (isSelectionMode) {
                                        onToggleSelectTrack(track.id)
                                    } else if (showingSearchResults) {
                                        onPlayFromSearch(track)
                                    } else {
                                        onPlayTrack(sortedTracks, index, source, null)
                                    }
                                },
                                onLongClick = { onToggleSelectTrack(track.id) },
                                onPlayNext = { onPlayNext(track) },
                                onToggleFavorite = { onToggleFavorite(track.id) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onEditMetadata = { onEditMetadata(track) },
                                onShowDetails = { onShowDetails(track) },
                                onShareTrack = { onShareTrack(track) },
                                onHideTrack = { onHideTrack(track) },
                                onDeleteFromDevice = { onDeleteTrack(track) }
                            )
                        }
                    }

                    // اسکرولر پویای کنار صفحه (همگام با لیست حرکت می‌کند و در سکون محو می‌شود)
                    if (!showingSearchResults && sortedTracks.size >= 20) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight(0.76f)
                                .width(20.dp)
                                .padding(end = 3.dp)
                                .onSizeChanged { railHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                                .pointerInput(sortedTracks.size) {
                                    detectVerticalDragGestures(
                                        onDragStart = { offset ->
                                            isFastScrolling = true
                                            val frac = (offset.y / railHeightPx).coerceIn(0f, 1f)
                                            dragFraction = frac
                                            val idx = (frac * sortedTracks.lastIndex).toInt().coerceIn(0, sortedTracks.lastIndex)
                                            fastScrollLetter = sortedTracks[idx].title.trim().firstOrNull()?.uppercase() ?: "#"
                                            scope.launch { listState.scrollToItem(idx + 1) }
                                        },
                                        onVerticalDrag = { change, _ ->
                                            change.consume()
                                            val frac = (change.position.y / railHeightPx).coerceIn(0f, 1f)
                                            dragFraction = frac
                                            val idx = (frac * sortedTracks.lastIndex).toInt().coerceIn(0, sortedTracks.lastIndex)
                                            fastScrollLetter = sortedTracks[idx].title.trim().firstOrNull()?.uppercase() ?: "#"
                                            scope.launch { listState.scrollToItem(idx + 1) }
                                        },
                                        onDragEnd = { isFastScrolling = false },
                                        onDragCancel = { isFastScrolling = false }
                                    )
                                }
                        ) {
                            val travelPx = (railHeightPx - thumbHeightPx).coerceAtLeast(0f)
                            val activeFraction = if (isFastScrolling) dragFraction else scrollFraction
                            val thumbTopPx = (activeFraction * travelPx).toInt()

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset { IntOffset(0, thumbTopPx) }
                                    .alpha(scrollbarAlpha)
                                    .width(if (isFastScrolling) 6.dp else 4.dp)
                                    .height(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isFastScrolling) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    )
                            )
                        }

                        if (isFastScrolling && fastScrollLetter.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = fastScrollLetter,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

suspend fun LazyListState.animateScrollToCenteredItem(
    itemIndex: Int,
    estimatedItemHeightPx: Int
) {
    val viewportHeight = layoutInfo.viewportSize.height
    if (viewportHeight <= 0) {
        animateScrollToItem(itemIndex)
        return
    }
    val itemHeight = layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: estimatedItemHeightPx
    val centerOffset = -((viewportHeight - itemHeight) / 2).coerceAtLeast(0)
    animateScrollToItem(index = itemIndex, scrollOffset = centerOffset)
}

@Composable
fun EmptyLibraryPlaceholder(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(60.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(20.dp))
                FilledTonalButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
