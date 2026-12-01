package com.nava.music.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.LocateTrackRequest
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.PlaybackUiState
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.Track
import com.nava.music.ui.components.TrackRow
import com.nava.music.ui.theme.LocalStrings
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    query: String,
    results: List<Track>,
    settings: AppSettings,
    playbackState: PlaybackUiState,
    locateRequest: LocateTrackRequest?,
    highlightedTrackId: Long?,
    bottomContentPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onPlayFromSearch: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onOpenSettings: () -> Unit,
    onLocateFound: (Long) -> Unit,
    onLocateNotFound: () -> Unit
) {
    val strings = LocalStrings.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current

    // Handle Location Pin request targeting Search results
    LaunchedEffect(locateRequest?.timestamp, results, query) {
        val req = locateRequest ?: return@LaunchedEffect
        if (req.source.type != PlaybackSourceType.SEARCH) return@LaunchedEffect
        if (results.isEmpty() && query.isNotBlank()) {
            delay(150L)
        }
        val idx = results.indexOfFirst { it.id == req.trackId }
        if (idx >= 0) {
            listState.animateScrollToCenteredItem(
                itemIndex = idx,
                estimatedItemHeightPx = with(density) { 74.dp.roundToPx() }
            )
            onLocateFound(req.trackId)
        } else {
            onLocateNotFound()
        }
    }

    val behaviorBadgeText = when {
        !settings.searchPlaybackEnabled -> strings.searchModeBadgeNormal
        settings.searchPlaybackMode == SearchPlaybackMode.REPEAT_TRACK -> strings.searchModeBadgeRepeat
        settings.searchPlaybackMode == SearchPlaybackMode.STOP_AFTER_TRACK -> strings.searchModeBadgeStop
        else -> strings.searchModeBadgeNormal
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(strings.tabSearch, style = MaterialTheme.typography.headlineMedium) },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = strings.settings)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(strings.searchPlaceholder) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.close)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Smart Search Playback Behavior Indicator Pill
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenSettings)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RepeatOne,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = behaviorBadgeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        when {
            query.isBlank() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = strings.searchEmptyHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            results.isEmpty() -> {
                EmptyLibraryPlaceholder(
                    title = strings.searchNoResults,
                    subtitle = ""
                )
            }

            else -> {
                LazyColumn(
                    state = listState,
                    contentPadding = bottomContentPadding,
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = results,
                        key = { it.id }
                    ) { track ->
                        TrackRow(
                            track = track,
                            isCurrentTrack = playbackState.currentTrack?.id == track.id,
                            isPlaying = playbackState.isPlaying,
                            isHighlighted = highlightedTrackId == track.id,
                            onClick = { onPlayFromSearch(track) },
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
}
