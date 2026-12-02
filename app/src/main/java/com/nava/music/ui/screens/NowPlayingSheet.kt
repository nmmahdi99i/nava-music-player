package com.nava.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
    val eqState by viewModel.equalizerState.collectAsStateWithLifecycle()
    val lyricsText by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val isLyricsLoading by viewModel.isLyricsLoading.collectAsStateWithLifecycle()

    val currentTrack = playbackState.currentTrack ?: return
    val queue = playbackState.queue.ifEmpty { listOf(currentTrack) }
    val safeCurrentIndex = playbackState.currentIndex.coerceIn(0, queue.lastIndex)

    val palette = rememberDynamicArtworkPalette(track = currentTrack)

    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 140.dp.toPx() }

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

    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    var isUserSeeking by remember { mutableStateOf(false) }
    var seekSliderPosition by remember { mutableFloatStateOf(playbackState.positionMs.toFloat()) }

    LaunchedEffect(playbackState.positionMs, isUserSeeking) {
        if (!isUserSeeking) {
            seekSliderPosition = playbackState.positionMs.coerceIn(0L, durationMs).toFloat()
        }
    }

    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }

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
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.contentSecondary.copy(alpha = 0.45f))
            )

            Spacer(modifier = Modifier.height(10.dp))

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

            // وضعیت‌های فعال (ایزوله سرچ / تایمر خواب / سرعت پخش)
            if (playbackState.playbackContext == PlaybackContext.SEARCH_ISOLATED || hasActiveSleepTimer || hasCustomSpeed) {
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
                        }
                        .border(1.2.dp, palette.glassBorder, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    TrackArtworkImage(
                        track = pageTrack,
                        cornerRadius = 28.dp,
                        shadowElevation = 22.dp,
                        iconSize = 72.dp,
                        decodeSizePx = 720,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.55f))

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

            Spacer(modifier = Modifier.height(12.dp))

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

                    Spacer(modifier = Modifier.height(12.dp))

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

            Spacer(modifier = Modifier.height(16.dp))

            // داک ابزارهای شیشه‌ای (متن آهنگ، اکولایزر، تایمر خواب، سرعت پخش، پلی‌لیست، ویرایش، صف)
            val dockShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(dockShape)
                    .background(palette.glassSurface)
                    .border(0.9.dp, palette.glassBorder, dockShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showLyricsSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = strings.lyrics,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(onClick = { showEqualizerSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = strings.equalizer,
                        tint = if (eqState.isEnabled) palette.accent else palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { showSleepTimerSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = strings.sleepTimer,
                        tint = if (hasActiveSleepTimer) palette.accent else palette.contentSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(onClick = { showSpeedSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = strings.playbackSpeed,
                        tint = if (hasCustomSpeed) palette.accent else palette.contentSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(onClick = { viewModel.openAddToPlaylist(currentTrack) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = strings.addToPlaylist,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { viewModel.openMetadataEditor(currentTrack) }) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = strings.editTrackInfo,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = strings.upNextQueue,
                        tint = palette.contentSecondary,
                        modifier = Modifier.size(22.dp)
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

@Composable
private fun StatusGlassPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                                shadowElevation = 2.dp,
                                iconSize = 18.dp,
                                decodeSizePx = 140,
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
