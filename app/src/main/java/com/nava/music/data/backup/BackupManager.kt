package com.nava.music.data.backup

import android.content.Context
import android.net.Uri
import com.nava.music.data.local.db.FavoriteEntity
import com.nava.music.data.local.db.HiddenTrackEntity
import com.nava.music.data.local.db.MetadataOverrideEntity
import com.nava.music.data.local.db.MusicDao
import com.nava.music.data.local.db.PlaylistEntity
import com.nava.music.data.local.db.PlaylistTrackCrossRef
import com.nava.music.data.local.db.TrackStatsEntity
import com.nava.music.data.local.prefs.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class BackupOperationResult(
    val playlistCount: Int,
    val favoriteCount: Int,
    val overrideCount: Int,
    val statsCount: Int
)

class BackupManager(
    private val context: Context,
    private val musicDao: MusicDao,
    private val settingsRepository: SettingsRepository
) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    suspend fun exportBackupToUri(destinationUri: Uri): Result<BackupOperationResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val settings = settingsRepository.getCurrentSettings()
                val playlists = musicDao.getAllPlaylistsSnapshot()
                val crossRefs = musicDao.getAllPlaylistCrossRefsSnapshot()
                val favorites = musicDao.getAllFavoritesSnapshot()
                val stats = musicDao.getAllTrackStatsSnapshot()
                val overrides = musicDao.getAllMetadataOverridesSnapshot()
                val hiddenTracks = musicDao.getAllHiddenTracksSnapshot()

                val tracksByPlaylist = crossRefs.groupBy { it.playlistId }
                val backupPlaylists = playlists.map { playlist ->
                    val orderedIds = tracksByPlaylist[playlist.id]
                        .orEmpty()
                        .sortedWith(compareBy<PlaylistTrackCrossRef> { it.position }.thenBy { it.addedAt })
                        .map { it.trackId }
                    BackupPlaylist(
                        id = playlist.id,
                        name = playlist.name,
                        createdAt = playlist.createdAt,
                        trackIds = orderedIds
                    )
                }

                val payload = NavaBackupPayload(
                    schemaVersion = 1,
                    exportedAt = System.currentTimeMillis(),
                    settings = BackupSettings(
                        themeMode = settings.themeMode.key,
                        language = settings.language.key,
                        searchPlaybackEnabled = settings.searchPlaybackEnabled,
                        searchPlaybackMode = settings.searchPlaybackMode.key,
                        folderFilterMode = settings.folderFilterMode.key,
                        selectedFolderPaths = settings.selectedFolderPaths.sorted(),
                        minDurationSeconds = settings.minDurationSeconds
                    ),
                    playlists = backupPlaylists,
                    favoriteTrackIds = favorites.map { it.trackId },
                    trackStats = stats.map {
                        BackupTrackStats(
                            trackId = it.trackId,
                            playCount = it.playCount,
                            lastPlayedAt = it.lastPlayedAt
                        )
                    },
                    metadataOverrides = overrides.map {
                        BackupMetadataOverride(
                            trackId = it.trackId,
                            customTitle = it.customTitle,
                            customArtist = it.customArtist,
                            customAlbum = it.customAlbum,
                            customArtworkPath = it.customArtworkPath,
                            updatedAt = it.updatedAt
                        )
                    },
                    hiddenTrackIds = hiddenTracks.map { it.trackId }
                )

                val serialized = json.encodeToString(payload)
                context.contentResolver.openOutputStream(destinationUri, "wt")?.use { output ->
                    output.write(serialized.toByteArray(Charsets.UTF_8))
                    output.flush()
                } ?: error("Cannot open output stream for backup file")

                BackupOperationResult(
                    playlistCount = backupPlaylists.size,
                    favoriteCount = favorites.size,
                    overrideCount = overrides.size,
                    statsCount = stats.size
                )
            }
        }

    suspend fun importBackupFromUri(sourceUri: Uri): Result<BackupOperationResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawJson = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Cannot read backup file")

                val payload = json.decodeFromString<NavaBackupPayload>(rawJson)

                // 1. Restore settings
                settingsRepository.restoreFromBackup(payload.settings)

                // 2. Restore playlists and cross-references
                val playlistEntities = payload.playlists.map { p ->
                    PlaylistEntity(
                        id = p.id,
                        name = p.name,
                        createdAt = p.createdAt
                    )
                }
                val crossRefEntities = buildList {
                    payload.playlists.forEach { playlist ->
                        playlist.trackIds.distinct().forEachIndexed { index, trackId ->
                            add(
                                PlaylistTrackCrossRef(
                                    playlistId = playlist.id,
                                    trackId = trackId,
                                    addedAt = playlist.createdAt + index,
                                    position = index
                                )
                            )
                        }
                    }
                }
                musicDao.replaceAllPlaylists(playlistEntities, crossRefEntities)

                // 3. Restore favorites
                val now = System.currentTimeMillis()
                val favoriteEntities = payload.favoriteTrackIds.distinct().mapIndexed { index, trackId ->
                    FavoriteEntity(
                        trackId = trackId,
                        addedAt = now - index
                    )
                }
                musicDao.replaceAllFavorites(favoriteEntities)

                // 4. Restore track statistics
                val statsEntities = payload.trackStats.map { s ->
                    TrackStatsEntity(
                        trackId = s.trackId,
                        playCount = s.playCount.coerceAtLeast(0),
                        lastPlayedAt = s.lastPlayedAt.coerceAtLeast(0L)
                    )
                }
                musicDao.replaceAllTrackStats(statsEntities)

                // 5. Restore metadata overrides (validate local artwork paths exist)
                val overrideEntities = payload.metadataOverrides.map { o ->
                    val validArtworkPath = o.customArtworkPath?.takeIf { path ->
                        path.isNotBlank() && File(path).exists()
                    }
                    MetadataOverrideEntity(
                        trackId = o.trackId,
                        customTitle = o.customTitle,
                        customArtist = o.customArtist,
                        customAlbum = o.customAlbum,
                        customArtworkPath = validArtworkPath,
                        updatedAt = o.updatedAt.takeIf { it > 0L } ?: now
                    )
                }
                musicDao.replaceAllMetadataOverrides(overrideEntities)

                // 6. Restore hidden tracks
                val hiddenEntities = payload.hiddenTrackIds.distinct().mapIndexed { index, trackId ->
                    HiddenTrackEntity(
                        trackId = trackId,
                        hiddenAt = now - index
                    )
                }
                musicDao.replaceAllHiddenTracks(hiddenEntities)

                BackupOperationResult(
                    playlistCount = playlistEntities.size,
                    favoriteCount = favoriteEntities.size,
                    overrideCount = overrideEntities.size,
                    statsCount = statsEntities.size
                )
            }
        }
}
