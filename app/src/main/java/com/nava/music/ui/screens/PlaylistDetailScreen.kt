package com.nava.music.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.LocateTrackRequest
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.PlaybackUiState
import com.nava.music.ui.components.TrackRow
import com.nava.music.ui.components.shareTrackFile
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.viewmodel.DetailDestination
import com.nava.music.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay

@Composable
fun PlaylistDetailScreen(
    destination: DetailDestination,
    viewModel: MainViewModel,
    playbackState: PlaybackUiState,
    locateRequest: LocateTrackRequest?,
    highlightedTrackId: Long?,
    bottomContentPadding: PaddingValues,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    var hasCollectedAtLeastOnce by remember(destination) { mutableStateOf(false) }
    val tracksFlow = remember(destination) { viewModel.observeTracksForDetail(destination) }
    val tracks by tracksFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(tracks) {
        if (tracks.isNotEmpty()) hasCollectedAtLeastOnce = true
    }

    val title = when (destination) {
        DetailDestination.Favorites -> strings.favorites
        DetailDestination.HiddenTracks -> strings.hiddenMusics
        is DetailDestination.SmartPlaylist -> strings.smartPlaylistTitle(destination.type)
        is DetailDestination.UserPlaylistDetail -> bidiSafeText(destination.title)
        is DetailDestination.FolderDetail -> bidiSafeText(destination.displayName)
    }

    val subtitle = when (destination) {
        is DetailDestination.SmartPlaylist ->
            "${strings.smartPlaylistSubtitle(destination.type)} • ${strings.tracksCount(tracks.size)}"
        is DetailDestination.FolderDetail ->
            "${bidiSafeText(destination.relativePath.ifBlank { strings.internalStorage })} • ${strings.tracksCount(tracks.size)}"
        else -> strings.tracksCount(tracks.size)
    }

    val source = remember(destination, title) {
        when (destination) {
            DetailDestination.Favorites -> PlaybackSource(
                type = PlaybackSourceType.FAVORITES,
                sourceId = "favorites",
                sourceTitle = strings.favorites
            )
            DetailDestination.HiddenTracks -> PlaybackSource(
                type = PlaybackSourceType.HIDDEN_TRACKS,
                sourceId = "hidden",
                sourceTitle = strings.hiddenMusics
            )
            is DetailDestination.SmartPlaylist -> PlaybackSource(
                type = PlaybackSourceType.SMART_PLAYLIST,
                sourceId = destination.type.key,
                sourceTitle = strings.smartPlaylistTitle(destination.type)
            )
            is DetailDestination.UserPlaylistDetail -> PlaybackSource(
                type = PlaybackSourceType.PLAYLIST,
                sourceId = destination.playlistId.toString(),
                sourceTitle = destination.title
            )
            is DetailDestination.FolderDetail -> PlaybackSource(
                type = PlaybackSourceType.FOLDER,
                sourceId = destination.relativePath,
                sourceTitle = destination.displayName
            )
        }
    }

    val canExport = destination is DetailDestination.UserPlaylistDetail ||
        destination is DetailDestination.Favorites ||
        destination is DetailDestination.SmartPlaylist

    val exportM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        if (uri != null) {
            val exportName = when (destination) {
                is DetailDestination.UserPlaylistDetail -> destination.title
                DetailDestination.Favorites -> strings.favorites
                is DetailDestination.SmartPlaylist -> strings.smartPlaylistTitle(destination.type)
                else -> "NavaPlaylist"
            }
            viewModel.exportTracksToM3u(exportName, tracks, uri)
        }
    }

    LaunchedEffect(locateRequest?.timestamp, tracks, destination) {
        val req = locateRequest ?: return@LaunchedEffect
        val matchesDestination = when (destination) {
            DetailDestination.Favorites -> req.source.type == PlaybackSourceType.FAVORITES
            DetailDestination.HiddenTracks -> req.source.type == PlaybackSourceType.HIDDEN_TRACKS
            is DetailDestination.SmartPlaylist ->
                req.source.type == PlaybackSourceType.SMART_PLAYLIST && req.source.sourceId == destination.type.key
            is DetailDestination.UserPlaylistDetail ->
                req.source.type == PlaybackSourceType.PLAYLIST && req.source.sourceId == destination.playlistId.toString()
            is DetailDestination.FolderDetail ->
                req.source.type == PlaybackSourceType.FOLDER && req.source.sourceId.equals(destination.relativePath, ignoreCase = true)
        }
        if (!matchesDestination) return@LaunchedEffect

        if (tracks.isEmpty() && !hasCollectedAtLeastOnce) {
            delay(180L)
        }
        val idx = tracks.indexOfFirst { it.id == req.trackId }
        if (idx >= 0) {
            listState.animateScrollToCenteredItem(
                itemIndex = idx + 1,
                estimatedItemHeightPx = with(density) { 74.dp.roundToPx() }
            )
            viewModel.consumeLocateFound(req.trackId)
        } else {
            viewModel.consumeLocateNotFound()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                }
            },
            actions = {
                if (canExport && tracks.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val rawName = when (destination) {
                                is DetailDestination.UserPlaylistDetail -> destination.title
                                DetailDestination.Favorites -> "Favorites"
                                is DetailDestination.SmartPlaylist -> destination.type.key
                                else -> "playlist"
                            }
                            val safeName = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "playlist" }
                            exportM3uLauncher.launch("$safeName.m3u8")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = strings.exportPlaylistM3u
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )

        if (tracks.isEmpty()) {
            val isHiddenScreen = destination is DetailDestination.HiddenTracks
            EmptyLibraryPlaceholder(
                title = if (isHiddenScreen) strings.noHiddenTracksTitle else strings.noTracksTitle,
                subtitle = if (isHiddenScreen) strings.noHiddenTracksSubtitle else strings.noTracksSubtitle
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = bottomContentPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "detail_header_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { viewModel.playFromList(tracks, 0, source, false) },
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
                                val randomIdx = tracks.indices.random()
                                viewModel.playFromList(tracks, randomIdx, source, true)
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

                itemsIndexed(
                    items = tracks,
                    key = { _, track -> track.id }
                ) { index, track ->
                    val removeCallback: (() -> Unit)? =
                        if (destination is DetailDestination.UserPlaylistDetail) {
                            { viewModel.removeTrackFromPlaylist(destination.playlistId, track.id) }
                        } else null

                    TrackRow(
                        track = track,
                        isCurrentTrack = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isHighlighted = highlightedTrackId == track.id,
                        onClick = { viewModel.playFromList(tracks, index, source, null) },
                        onPlayNext = { viewModel.playNext(track) },
                        onToggleFavorite = { viewModel.toggleFavorite(track.id) },
                        onAddToPlaylist = { viewModel.openAddToPlaylist(track) },
                        onEditMetadata = { viewModel.openMetadataEditor(track) },
                        onShowDetails = { viewModel.openTrackDetails(track) },
                        onShareTrack = {
                            shareTrackFile(
                                context = context,
                                track = track,
                                chooserTitle = strings.shareTrackChooserTitle,
                                onError = { viewModel.emitMessage(strings.shareTrackFailed) }
                            )
                        },
                        onRemoveFromPlaylist = removeCallback,
                        onHideTrack = if (destination !is DetailDestination.HiddenTracks) {
                            { viewModel.hideTrack(track) }
                        } else null,
                        onUnhideTrack = if (destination is DetailDestination.HiddenTracks) {
                            { viewModel.unhideTrack(track) }
                        } else null,
                        onDeleteFromDevice = { viewModel.requestDeleteTracks(listOf(track)) }
                    )
                }
            }
        }
    }
}
