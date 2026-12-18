package com.nava.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.PlaybackContext
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.RepeatModeState
import com.nava.music.domain.model.Track
import com.nava.music.ui.components.AnimatedEqualizer
import com.nava.music.ui.components.EqualizerSheet
import com.nava.music.ui.components.TrackArtworkImage
import com.nava.music.ui.components.shareTrackFile
import com.nava.music.ui.theme.AppStrings
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.formatDuration
import com.nava.music.ui.theme.rememberDynamicArtworkPalette
import com.nava.music.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

@Composable
fun NowPlayingSheet(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val eqState by viewModel.equalizerState.collectAsStateWithLifecycle()
    val lyricsText by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val isLyricsLoading by viewModel.isLyricsLoading.collectAsStateWithLifecycle()

    val currentTrack = playbackState.currentTrack ?: return
    val queue = playbackState.queue.ifEmpty { listOf(currentTrack) }
    val safeCurrentIndex = playbackState.currentIndex.coerceIn(0, queue.lastIndex)

    val palette = rememberDynamicArtworkPalette(track = currentTrack)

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
                    viewModel.skipToQueueIndex(settledPage, preservePauseState = true)
                }
            }
    }

    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var headerMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(showLyricsSheet, currentTrack.id) {
        if (showLyricsSheet) {
            viewModel.loadLyricsForTrack(currentTrack)
        }
    }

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

    val hasActiveSleepTimer = playbackState.sleepTimerRemainingMs > 0L || playbackState.sleepAtEndOfTrack
    val hasCustomSpeed = abs(playbackState.playbackSpeed - 1.0f) > 0.01f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.contentSecondary.copy(alpha = 0.45f))
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Top Header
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
                        .padding(horizontal = 6.dp),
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
                        modifier = Modifier.size(21.dp)
                    )
                }

                Box {
                    IconButton(onClick = { headerMenuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = palette.contentPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (headerMenuExpanded) {
                        DropdownMenu(
                            expanded = true,
                            onDismissRequest = { headerMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.addToPlaylist) },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    viewModel.openAddToPlaylist(currentTrack)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.editTrackInfo) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Edit, contentDescription = null)
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    viewModel.openMetadataEditor(currentTrack)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.trackDetails) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Info, contentDescription = null)
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    viewModel.openTrackDetails(currentTrack)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.shareTrack) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Share, contentDescription = null)
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    shareTrackFile(
                                        context = context,
                                        track = currentTrack,
                                        chooserTitle = strings.shareTrackChooserTitle,
                                        onError = { viewModel.emitMessage(strings.shareTrackFailed) }
                                    )
                                }
                            )
                        }
                    }
                }
            }

            if (playbackState.playbackContext == PlaybackContext.SEARCH_ISOLATED ||
                hasActiveSleepTimer ||
                hasCustomSpeed
            ) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (playbackState.playbackContext == PlaybackContext.SEARCH_ISOLATED) {
                        StatusGlassPill(
                            text = strings.searchIsolatedBadge,
                            icon = Icons.Rounded.Search,
                            accent = palette.accent,
                            bg = palette.glassSurface,
                            border = palette.glassBorder,
                            onClick = {}
                        )
                    }
                    if (hasActiveSleepTimer) {
                        val timerLabel = if (playbackState.sleepAtEndOfTrack) {
                            strings.sleepAtEndOfTrack
                        } else {
                            formatDuration(playbackState.sleepTimerRemainingMs)
                        }
                        StatusGlassPill(
                            text = timerLabel,
                            icon = Icons.Rounded.Bedtime,
                            accent = palette.accent,
                            bg = palette.glassSurface,
                            border = palette.glassBorder,
                            onClick = { showSleepTimerSheet = true }
                        )
                    }
                    if (hasCustomSpeed) {
                        StatusGlassPill(
                            text = "${playbackState.playbackSpeed}x",
                            icon = Icons.Rounded.Speed,
                            accent = palette.accent,
                            bg = palette.glassSurface,
                            border = palette.glassBorder,
                            onClick = { showSpeedSheet = true }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.45f))

            // Clean Swipeable Artwork Pager (no floating border artifact)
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
                        cornerRadius = 26.dp,
                        shadowElevation = 18.dp,
                        iconSize = 72.dp,
                        decodeSizePx = 720,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.55f))

            // Track Title, Artist & Favorite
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

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = {
                        shareTrackFile(
                            context = context,
                            track = currentTrack,
                            chooserTitle = strings.shareTrackChooserTitle,
                            onError = { viewModel.emitMessage(strings.shareTrackFailed) }
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = strings.shareTrack,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(23.dp)
                    )
                }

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

            // Isolated Seekbar & Transport Controls (Always LTR)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    NowPlayingSeekSection(
                        durationMs = playbackState.durationMs,
                        positionMsFlow = viewModel.playbackPositionMs,
                        accentColor = palette.accent,
                        secondaryColor = palette.contentSecondary,
                        onSeekTo = { viewModel.seekTo(it) }
                    )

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
                            shadowElevation = 12.dp,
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

            // Clean 5-Icon Glass Dock (Lyrics, Equalizer, Sleep Timer, Speed, Queue)
            val dockShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(dockShape)
                    .background(palette.glassSurface)
                    .border(0.9.dp, palette.glassBorder, dockShape)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showLyricsSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = strings.lyrics,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { showEqualizerSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = strings.equalizer,
                        tint = if (eqState.isEnabled) palette.accent else palette.contentSecondary,
                        modifier = Modifier.size(23.dp)
                    )
                }

                IconButton(onClick = { showSleepTimerSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = strings.sleepTimer,
                        tint = if (hasActiveSleepTimer) palette.accent else palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { showSpeedSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = strings.playbackSpeed,
                        tint = if (hasCustomSpeed) palette.accent else palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = strings.upNextQueue,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(23.dp)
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

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            remainingMs = playbackState.sleepTimerRemainingMs,
            sleepAtEndOfTrack = playbackState.sleepAtEndOfTrack,
            onSelectMinutes = { min ->
                viewModel.startSleepTimer(min)
                showSleepTimerSheet = false
            },
            onSelectEndOfTrack = {
                viewModel.setSleepAtEndOfTrack(true)
                showSleepTimerSheet = false
            },
            onCancelTimer = {
                viewModel.cancelSleepTimer()
                showSleepTimerSheet = false
            },
            onDismiss = { showSleepTimerSheet = false }
        )
    }

    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            currentSpeed = playbackState.playbackSpeed,
            onSelectSpeed = { spd ->
                viewModel.setPlaybackSpeed(spd)
                showSpeedSheet = false
            },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showEqualizerSheet) {
        EqualizerSheet(
            eqState = eqState,
            onToggleEnabled = { viewModel.setEqEnabled(it) },
            onSelectPreset = { viewModel.applyEqPreset(it) },
            onBandLevelChange = { idx, level -> viewModel.setEqBandLevel(idx, level) },
            onBassBoostChange = { viewModel.setBassBoost(it) },
            onDismiss = { showEqualizerSheet = false }
        )
    }

    if (showLyricsSheet) {
        LyricsModalSheet(
            track = currentTrack,
            lyrics = lyricsText,
            isLoading = isLyricsLoading,
            onSaveLyrics = { text -> viewModel.saveLyricsForTrack(currentTrack.id, text) },
            onDismiss = { showLyricsSheet = false }
        )
    }
}

/**
 * Isolated sleek seekbar & timer section so 250ms position ticks never recompose the whole NowPlayingSheet.
 */
@Composable
private fun NowPlayingSeekSection(
    durationMs: Long,
    positionMsFlow: StateFlow<Long>,
    accentColor: Color,
    secondaryColor: Color,
    onSeekTo: (Long) -> Unit
) {
    val livePositionMs by positionMsFlow.collectAsStateWithLifecycle()
    val safeDuration = durationMs.coerceAtLeast(1L)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val displayFraction = if (isDragging) {
        dragFraction
    } else {
        (livePositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }
    val displayPositionMs = (displayFraction * safeDuration).toLong()

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(safeDuration) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        onSeekTo((frac * safeDuration).toLong())
                    }
                }
                .pointerInput(safeDuration) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeekTo((dragFraction * safeDuration).toLong())
                            isDragging = false
                        },
                        onDragCancel = {
                            isDragging = false
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Inactive track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isDragging) 5.dp else 4.dp)
                    .clip(CircleShape)
                    .background(secondaryColor.copy(alpha = 0.26f))
            )

            // Active progress track
            Box(
                modifier = Modifier
                    .fillMaxWidth(displayFraction.coerceAtLeast(0.001f))
                    .height(if (isDragging) 5.dp else 4.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )

            // Sleek thumb dot
            val thumbSize = if (isDragging) 14.dp else 10.dp
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val maxTravel = (barWidthPx - size.width).coerceAtLeast(0f)
                        translationX = displayFraction * maxTravel
                    }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDuration(displayPositionMs),
                style = MaterialTheme.typography.labelMedium,
                color = secondaryColor
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = secondaryColor
            )
        }
    }
}

@Composable
private fun StatusGlassPill(
    text: String,
    icon: ImageVector,
    accent: Color,
    bg: Color,
    border: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(0.8.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerSheet(
    remainingMs: Long,
    sleepAtEndOfTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = listOf(10, 15, 30, 45, 60, 90)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(strings.sleepTimer, style = MaterialTheme.typography.titleLarge)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                presets.forEach { minutes ->
                    FilterChip(
                        selected = false,
                        onClick = { onSelectMinutes(minutes) },
                        label = { Text(strings.sleepTimerMinutes(minutes)) }
                    )
                }
                FilterChip(
                    selected = sleepAtEndOfTrack,
                    onClick = onSelectEndOfTrack,
                    label = { Text(strings.sleepAtEndOfTrack) },
                    leadingIcon = if (sleepAtEndOfTrack) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null
                )
            }

            if (remainingMs > 0L || sleepAtEndOfTrack) {
                OutlinedButton(
                    onClick = onCancelTimer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.turnOffTimer, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSpeedSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(strings.playbackSpeed, style = MaterialTheme.typography.titleLarge)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                speeds.forEach { spd ->
                    val selected = abs(currentSpeed - spd) < 0.02f
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSpeed(spd) },
                        label = { Text("${spd}x") },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsModalSheet(
    track: Track,
    lyrics: String?,
    isLoading: Boolean,
    onSaveLyrics: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isEditing by remember { mutableStateOf(false) }
    var draftText by remember(lyrics, track.id) { mutableStateOf(lyrics.orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.lyrics, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = bidiSafeText(track.title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isEditing) {
                    TextButton(onClick = {
                        draftText = lyrics.orEmpty()
                        isEditing = true
                    }) {
                        Text(strings.editLyrics)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                isEditing -> {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        placeholder = { Text(strings.lyricsPlaceholder) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 340.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { isEditing = false }) {
                            Text(strings.cancel)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onSaveLyrics(draftText)
                                isEditing = false
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(strings.save)
                        }
                    }
                }

                lyrics.isNullOrBlank() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = strings.noLyricsFound,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = lyrics,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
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
                                shadowElevation = 0.dp,
                                iconSize = 18.dp,
                                decodeSizePx = 120,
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
        PlaybackSourceType.HIDDEN_TRACKS -> strings.hiddenMusics
    }
}
