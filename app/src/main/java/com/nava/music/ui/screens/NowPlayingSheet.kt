package com.nava.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.PlaybackContext
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.RepeatModeState
import com.nava.music.domain.model.Track
import com.nava.music.ui.components.AnimatedEqualizer
import com.nava.music.ui.components.TrackArtworkImage
import com.nava.music.ui.theme.AppStrings
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.formatDuration
import com.nava.music.ui.theme.rememberDynamicArtworkPalette
import com.nava.music.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun NowPlayingSheet(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val currentTrack = playbackState.currentTrack ?: return
    val queue = playbackState.queue.ifEmpty { listOf(currentTrack) }
    val safeCurrentIndex = playbackState.currentIndex.coerceIn(0, queue.lastIndex)

    val palette = rememberDynamicArtworkPalette(track = currentTrack)

    // Vertical drag-to-dismiss state
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 140.dp.toPx() }

    // HorizontalPager synced bi-directionally with playback queue without feedback loops
    val pagerState = rememberPagerState(
        initialPage = safeCurrentIndex,
        pageCount = { queue.size }
    )
    var isSyncingFromPlayback by remember { mutableStateOf(false) }
    val latestCurrentIndex by rememberUpdatedState(safeCurrentIndex)
    val latestQueueSize by rememberUpdatedState(queue.size)

    LaunchedEffect(safeCurrentIndex, queue.size) {
        if (safeCurrentIndex in 0 until pagerState.pageCount && pagerState.currentPage != safeCurrentIndex) {
            isSyncingFromPlayback = true
            try {
                if (abs(pagerState.currentPage - safeCurrentIndex) > 2) {
                    pagerState.scrollToPage(safeCurrentIndex)
                } else {
                    pagerState.animateScrollToPage(safeCurrentIndex)
                }
            } finally {
                isSyncingFromPlayback = false
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settledPage ->
                if (!isSyncingFromPlayback &&
                    settledPage != latestCurrentIndex &&
                    settledPage in 0 until latestQueueSize
                ) {
                    viewModel.skipToQueueIndex(settledPage)
                }
            }
    }

    // Local seekbar drag state for smooth scrubbing
    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    var isUserSeeking by remember { mutableStateOf(false) }
    var seekSliderPosition by remember { mutableFloatStateOf(playbackState.positionMs.toFloat()) }

    LaunchedEffect(playbackState.positionMs, isUserSeeking) {
        if (!isUserSeeking) {
            seekSliderPosition = playbackState.positionMs.coerceIn(0L, durationMs).toFloat()
        }
    }

    var showQueueSheet by remember { mutableStateOf(false) }

    val sourceDisplayLabel = remember(playbackState.playbackSource, strings) {
        resolvePlaybackSourceTitle(playbackState.playbackSource, strings)
    }

    val backgroundBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to palette.gradientTop,
            0.52f to palette.gradientMiddle,
            1.0f to palette.gradientBottom
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value
                val dragRatio = (dragOffsetY.value / (dismissThresholdPx * 3f)).coerceIn(0f, 0.25f)
                alpha = 1f - dragRatio
            }
            .background(backgroundBrush)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        val nextOffset = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        if (nextOffset > 0f || dragOffsetY.value > 0f) {
                            change.consume()
                            scope.launch { dragOffsetY.snapTo(nextOffset) }
                        }
                    },
                    onDragEnd = {
                        if (dragOffsetY.value >= dismissThresholdPx) {
                            onDismiss()
                        } else {
                            scope.launch {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragOffsetY.animateTo(0f) }
                    }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle Drag Pill Handle
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.contentSecondary.copy(alpha = 0.42f))
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Top Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = strings.close,
                        tint = palette.contentPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = strings.playingFrom,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.contentSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = bidiSafeText(sourceDisplayLabel),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.contentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = { viewModel.locateCurrentTrack() }) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = strings.locateInList,
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Search Isolated Mode Indicator Pill
            if (playbackState.playbackContext == PlaybackContext.SEARCH_ISOLATED) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.accent.copy(alpha = 0.18f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = strings.searchIsolatedBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.55f))

            // Swipeable Large Squircle Artwork HorizontalPager
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = 14.dp),
                pageSpacing = 18.dp,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxWidth()
            ) { page ->
                val pageTrack = queue.getOrNull(page)
                val pageOffset = (
                    (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    ).let { abs(it).coerceIn(0f, 1f) }
                val scale = lerp(0.90f, 1.0f, 1f - pageOffset)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = lerp(0.68f, 1f, 1f - pageOffset)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    TrackArtworkImage(
                        track = pageTrack,
                        cornerRadius = 28.dp,
                        shadowElevation = 20.dp,
                        iconSize = 72.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.65f))

            // Track Metadata & Favorite Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bidiSafeText(currentTrack.title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.contentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = bidiSafeText(currentTrack.artist),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.contentSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(onClick = { viewModel.toggleFavorite(currentTrack.id) }) {
                    Icon(
                        imageVector = if (currentTrack.isFavorite) {
                            Icons.Rounded.Favorite
                        } else {
                            Icons.Rounded.FavoriteBorder
                        },
                        contentDescription = if (currentTrack.isFavorite) {
                            strings.removeFromFavorites
                        } else {
                            strings.addToFavorites
                        },
                        tint = if (currentTrack.isFavorite) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            palette.contentSecondary
                        },
                        modifier = Modifier.size(27.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Interactive Seekbar & Playback Transport Controls (Always LTR for standard media timeline UX)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = seekSliderPosition.coerceIn(0f, durationMs.toFloat()),
                        onValueChange = { newValue ->
                            isUserSeeking = true
                            seekSliderPosition = newValue
                        },
                        onValueChangeFinished = {
                            viewModel.seekTo(seekSliderPosition.toLong())
                            isUserSeeking = false
                        },
                        valueRange = 0f..durationMs.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.contentSecondary.copy(alpha = 0.28f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(seekSliderPosition.toLong()),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.contentSecondary
                        )
                        Text(
                            text = formatDuration(playbackState.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.contentSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.toggleShuffle() },
                            modifier = Modifier.size(46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = strings.shuffleAll,
                                tint = if (playbackState.shuffleEnabled) {
                                    palette.accent
                                } else {
                                    palette.contentSecondary.copy(alpha = 0.72f)
                                },
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        IconButton(
                            onClick = { viewModel.skipToPrevious() },
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = null,
                                tint = palette.contentPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = palette.accent,
                            shadowElevation = 10.dp,
                            modifier = Modifier.size(72.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.togglePlayPause() },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = null,
                                    tint = palette.onAccent,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.skipToNext() },
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                tint = palette.contentPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        val repeatIcon = if (playbackState.repeatMode == RepeatModeState.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        }
                        val repeatActive = playbackState.repeatMode != RepeatModeState.OFF
                        IconButton(
                            onClick = { viewModel.cycleRepeatMode() },
                            modifier = Modifier.size(46.dp)
                        ) {
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = null,
                                tint = if (repeatActive) {
                                    palette.accent
                                } else {
                                    palette.contentSecondary.copy(alpha = 0.72f)
                                },
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Bottom Utility Actions Bar (Edit Tag, Add to Playlist, Locate, Queue)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.openMetadataEditor(currentTrack) }) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = strings.editTrackInfo,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { viewModel.openAddToPlaylist(currentTrack) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = strings.addToPlaylist,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(onClick = { viewModel.locateCurrentTrack() }) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = strings.locateInList,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = strings.upNextQueue,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showQueueSheet) {
        UpNextQueueSheet(
            queue = queue,
            currentIndex = safeCurrentIndex,
            isPlaying = playbackState.isPlaying,
            onSelectIndex = { index ->
                viewModel.skipToQueueIndex(index)
                showQueueSheet = false
            },
            onDismiss = { showQueueSheet = false }
        )
    }
}

@Composable
private fun UpNextQueueSheet(
    queue: List<Track>,
    currentIndex: Int,
    isPlaying: Boolean,
    onSelectIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.upNextQueue,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = strings.tracksCount(queue.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = queue,
                    key = { index, track -> "${index}_${track.id}" }
                ) { index, track ->
                    val isCurrent = index == currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .clickable { onSelectIndex(index) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            TrackArtworkImage(
                                track = track,
                                cornerRadius = 10.dp,
                                shadowElevation = 2.dp,
                                iconSize = 18.dp,
                                modifier = Modifier.size(44.dp)
                            )
                            if (isCurrent) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AnimatedEqualizer(
                                        isPlaying = isPlaying,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bidiSafeText(track.title),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = bidiSafeText(track.artist),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = formatDuration(track.durationMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun resolvePlaybackSourceTitle(
    source: PlaybackSource,
    strings: AppStrings
): String {
    if (source.sourceTitle.isNotBlank()) return source.sourceTitle
    return when (source.type) {
        PlaybackSourceType.ALL_TRACKS -> strings.tabTracks
        PlaybackSourceType.FAVORITES -> strings.favorites
        PlaybackSourceType.PLAYLIST -> strings.tabPlaylists
        PlaybackSourceType.SMART_PLAYLIST -> strings.smartPlaylists
        PlaybackSourceType.FOLDER -> strings.tabFolders
        PlaybackSourceType.SEARCH -> strings.tabSearch
    }
}
