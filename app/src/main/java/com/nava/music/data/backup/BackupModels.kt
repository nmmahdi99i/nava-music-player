package com.nava.music.data.backup

import kotlinx.serialization.Serializable

@Serializable
data class NavaBackupPayload(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: BackupSettings,
    val playlists: List<BackupPlaylist> = emptyList(),
    val favoriteTrackIds: List<Long> = emptyList(),
    val trackStats: List<BackupTrackStats> = emptyList(),
    val metadataOverrides: List<BackupMetadataOverride> = emptyList(),
    val hiddenTrackIds: List<Long> = emptyList()
)

@Serializable
data class BackupSettings(
    val themeMode: String = "dark",
    val language: String = "fa",
    val searchPlaybackEnabled: Boolean = true,
    val searchPlaybackMode: String = "repeat_track",
    val folderFilterMode: String = "blacklist",
    val selectedFolderPaths: List<String> = emptyList(),
    val minDurationSeconds: Int = 30
)

@Serializable
data class BackupPlaylist(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val trackIds: List<Long> = emptyList()
)

@Serializable
data class BackupTrackStats(
    val trackId: Long,
    val playCount: Int,
    val lastPlayedAt: Long
)

@Serializable
data class BackupMetadataOverride(
    val trackId: Long,
    val customTitle: String? = null,
    val customArtist: String? = null,
    val customAlbum: String? = null,
    val customArtworkPath: String? = null,
    val updatedAt: Long = 0L
)
