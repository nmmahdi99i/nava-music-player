package com.nava.music.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.SmartPlaylistType
import com.nava.music.domain.model.UserPlaylist
import com.nava.music.ui.components.ConfirmDeletePlaylistDialog
import com.nava.music.ui.components.PlaylistNameDialog
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.navaGlassCard
import com.nava.music.ui.viewmodel.DetailDestination
import com.nava.music.ui.viewmodel.MainViewModel

@Composable
fun PlaylistsScreen(
    viewModel: MainViewModel,
    favoritesCount: Int,
    hiddenCount: Int,
    userPlaylists: List<UserPlaylist>,
    bottomContentPadding: PaddingValues,
    onOpenDetail: (DetailDestination) -> Unit,
    onOpenSettings: () -> Unit
) {
    val strings = LocalStrings.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var exportingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }

    val importM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importM3uPlaylist(uri)
        }
    }

    val exportM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        val target = exportingPlaylist
        exportingPlaylist = null
        if (uri != null && target != null) {
            viewModel.exportUserPlaylistToM3u(target, uri)
        }
    }

    val mostPlayed by remember { viewModel.observeSmartPlaylistTracks(SmartPlaylistType.MOST_PLAYED) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyAdded by remember { viewModel.observeSmartPlaylistTracks(SmartPlaylistType.RECENTLY_ADDED) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyPlayed by remember { viewModel.observeSmartPlaylistTracks(SmartPlaylistType.RECENTLY_PLAYED) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val forgotten by remember { viewModel.observeSmartPlaylistTracks(SmartPlaylistType.FORGOTTEN) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = strings.tabPlaylists,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            actions = {
                IconButton(
                    onClick = {
                        importM3uLauncher.launch(
                            arrayOf(
                                "audio/x-mpegurl",
                                "audio/mpegurl",
                                "application/vnd.apple.mpegurl",
                                "text/plain",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = strings.importPlaylistM3u,
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                FilledTonalIconButton(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = strings.newPlaylist)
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

        LazyColumn(
            contentPadding = bottomContentPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            item(key = "favorites_banner") {
                val bannerShape = RoundedCornerShape(22.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(bannerShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xD9BE185D),
                                    Color(0xD97C3AED),
                                    Color(0xCC2563EB)
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), bannerShape)
                        .clickable { onOpenDetail(DetailDestination.Favorites) }
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.favorites,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Text(
                            text = strings.tracksCount(favoritesCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }
            }

            item(key = "smart_header") {
                Text(
                    text = strings.smartPlaylists,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }

            item(key = "smart_grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SmartPlaylistCard(
                            title = strings.smartMostPlayed,
                            subtitle = strings.tracksCount(mostPlayed.size),
                            icon = Icons.Rounded.TrendingUp,
                            accent = Color(0xFF8B5CF6),
                            onClick = { onOpenDetail(DetailDestination.SmartPlaylist(SmartPlaylistType.MOST_PLAYED)) },
                            modifier = Modifier.weight(1f)
                        )
                        SmartPlaylistCard(
                            title = strings.smartRecentlyAdded,
                            subtitle = strings.tracksCount(recentlyAdded.size),
                            icon = Icons.Rounded.AutoAwesome,
                            accent = Color(0xFF0EA5E9),
                            onClick = { onOpenDetail(DetailDestination.SmartPlaylist(SmartPlaylistType.RECENTLY_ADDED)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SmartPlaylistCard(
                            title = strings.smartRecentlyPlayed,
                            subtitle = strings.tracksCount(recentlyPlayed.size),
                            icon = Icons.Rounded.History,
                            accent = Color(0xFF10B981),
                            onClick = { onOpenDetail(DetailDestination.SmartPlaylist(SmartPlaylistType.RECENTLY_PLAYED)) },
                            modifier = Modifier.weight(1f)
                        )
                        SmartPlaylistCard(
                            title = strings.smartForgotten,
                            subtitle = strings.tracksCount(forgotten.size),
                            icon = Icons.Rounded.Schedule,
                            accent = Color(0xFFF59E0B),
                            onClick = { onOpenDetail(DetailDestination.SmartPlaylist(SmartPlaylistType.FORGOTTEN)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "hidden_musics_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navaGlassCard(shape = RoundedCornerShape(20.dp))
                        .clickable { onOpenDetail(DetailDestination.HiddenTracks) }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color(0xFF94A3B8).copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = strings.hiddenMusics,
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.hiddenMusics,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.hiddenTracksDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.tracksCount(hiddenCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item(key = "user_playlists_header") {
                Text(
                    text = strings.myPlaylists,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                )
            }

            if (userPlaylists.isEmpty()) {
                item(key = "no_user_playlists") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navaGlassCard(shape = RoundedCornerShape(18.dp))
                            .padding(20.dp)
                    ) {
                        Text(
                            text = strings.noPlaylistsYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(userPlaylists, key = { "pl_${it.id}" }) { playlist ->
                    UserPlaylistRow(
                        playlist = playlist,
                        onClick = {
                            onOpenDetail(
                                DetailDestination.UserPlaylistDetail(
                                    playlistId = playlist.id,
                                    title = playlist.name
                                )
                            )
                        },
                        onRename = { renamingPlaylist = playlist },
                        onExportM3u = {
                            exportingPlaylist = playlist
                            val safeName = playlist.name
                                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                .trim()
                                .ifEmpty { "playlist" }
                            exportM3uLauncher.launch("$safeName.m3u8")
                        },
                        onDelete = { deletingPlaylist = playlist }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = strings.newPlaylist,
            confirmLabel = strings.create,
            onDismiss = { showCreateDialog = false },
            onConfirm = { viewModel.createPlaylist(it) }
        )
    }

    renamingPlaylist?.let { playlist ->
        PlaylistNameDialog(
            title = strings.renamePlaylistTitle,
            initialName = playlist.name,
            confirmLabel = strings.save,
            onDismiss = { renamingPlaylist = null },
            onConfirm = { newName -> viewModel.renamePlaylist(playlist.id, newName) }
        )
    }

    deletingPlaylist?.let { playlist ->
        ConfirmDeletePlaylistDialog(
            playlistName = playlist.name,
            onDismiss = { deletingPlaylist = null },
            onConfirmDelete = { viewModel.deletePlaylist(playlist.id) }
        )
    }
}

@Composable
private fun SmartPlaylistCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .navaGlassCard(shape = RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun UserPlaylistRow(
    playlist: UserPlaylist,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onExportM3u: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navaGlassCard(shape = RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bidiSafeText(playlist.name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = strings.tracksCount(playlist.trackCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (menuExpanded) {
                DropdownMenu(
                    expanded = true,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(strings.rename) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.exportPlaylistM3u) },
                        leadingIcon = { Icon(Icons.Rounded.FileUpload, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onExportM3u()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
