package com.nava.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nava.music.domain.model.LocateTrackRequest
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.PlaybackUiState
import com.nava.music.domain.model.Track
import com.nava.music.ui.components.TrackRow
import com.nava.music.ui.theme.LocalStrings

@Composable
fun TracksScreen(
    tracks: List<Track>,
    playbackState: PlaybackUiState,
    locateRequest: LocateTrackRequest?,
    highlightedTrackId: Long?,
    bottomContentPadding: PaddingValues,
    onPlayTrack: (List<Track>, Int, PlaybackSource, Boolean?) -> Unit,
    onPlayNext: (Track) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onLocateFound: (Long) -> Unit,
    onLocateNotFound: () -> Unit
) {
    val strings = LocalStrings.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val source = PlaybackSource(
        type = PlaybackSourceType.ALL_TRACKS,
        sourceId = "all",
        sourceTitle = strings.tabTracks
    )

    // Handle Location Pin request targeting All Tracks
    LaunchedEffect(locateRequest?.timestamp, tracks) {
        val req = locateRequest ?: return@LaunchedEffect
        if (req.source.type != PlaybackSourceType.ALL_TRACKS) return@LaunchedEffect
        val idx = tracks.indexOfFirst { it.id == req.trackId }
        if (idx >= 0) {
            // +1 accounts for the Play/Shuffle header item at LazyColumn index 0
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
        TopAppBar(
            title = {
                Column {
                    Text(strings.appName, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = strings.tracksCount(tracks.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = strings.refreshLibrary)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = strings.settings)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        if (tracks.isEmpty()) {
            EmptyLibraryPlaceholder(
                title = strings.noTracksTitle,
                subtitle = strings.noTracksSubtitle,
                actionLabel = strings.refreshLibrary,
                onAction = onRefresh
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = bottomContentPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "tracks_header_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onPlayTrack(tracks, 0, source, false) },
                            shape = RoundedCornerShape(14.dp),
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
                                val randomStart = tracks.indices.random()
                                onPlayTrack(tracks, randomStart, source, true)
                            },
                            shape = RoundedCornerShape(14.dp),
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

                itemsIndexed(
                    items = tracks,
                    key = { _, track -> track.id }
                ) { index, track ->
                    TrackRow(
                        track = track,
                        isCurrentTrack = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isHighlighted = highlightedTrackId == track.id,
                        onClick = { onPlayTrack(tracks, index, source, null) },
                        onPlayNext = { onPlayNext(track) },
                        onToggleFavorite = { onToggleFavorite(track.id) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onEditMetadata = { onEditMetadata(track) }
                    )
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
