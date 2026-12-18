package com.nava.music.domain.model

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Track(
    val id: Long,
    val contentUri: Uri,
    val originalTitle: String,
    val originalArtist: String,
    val originalAlbum: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val artworkUri: Uri,
    val customArtworkPath: String?,
    val hasCustomMetadata: Boolean,
    val durationMs: Long,
    val dateAddedSec: Long,
    val bucketId: String,
    val relativePath: String,
    val folderName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L
)

@Immutable
data class AudioFolder(
    val bucketId: String,
    val relativePath: String,
    val displayName: String,
    val trackCount: Int,
    val isSelectedInFilter: Boolean = false,
    val coverArtworkUri: Uri? = null,
    val coverCustomArtworkPath: String? = null
)

@Immutable
data class UserPlaylist(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val createdAt: Long
)

enum class SmartPlaylistType(val key: String) {
    MOST_PLAYED("most_played"),
    RECENTLY_ADDED("recently_added"),
    RECENTLY_PLAYED("recently_played"),
    FORGOTTEN("forgotten");

    companion object {
        fun fromKey(key: String): SmartPlaylistType? =
            entries.firstOrNull { it.key == key }
    }
}

enum class ThemeMode(val key: String) {
    DARK("dark"),
    AMOLED("amoled"),
    LIGHT("light"),
    SYSTEM("system"),
    OCEAN("ocean"),
    EMERALD("emerald"),
    CRIMSON("crimson"),
    ROSE("rose"),
    AMBER("amber");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

enum class AppLanguage(val key: String) {
    FA("fa"),
    EN("en");

    companion object {
        fun fromKey(key: String?): AppLanguage =
            entries.firstOrNull { it.key == key } ?: EN
    }
}

enum class SearchPlaybackMode(val key: String) {
    REPEAT_TRACK("repeat_track"),
    STOP_AFTER_TRACK("stop_after_track"),
    NORMAL("normal");

    companion object {
        fun fromKey(key: String?): SearchPlaybackMode =
            entries.firstOrNull { it.key == key } ?: REPEAT_TRACK
    }
}

enum class FolderFilterMode(val key: String) {
    BLACKLIST("blacklist"),
    WHITELIST("whitelist");

    companion object {
        fun fromKey(key: String?): FolderFilterMode =
            entries.firstOrNull { it.key == key } ?: BLACKLIST
    }
}

enum class PlaybackContext {
    NORMAL,
    SEARCH_ISOLATED
}

enum class PlaybackSourceType(val key: String) {
    ALL_TRACKS("all_tracks"),
    FAVORITES("favorites"),
    PLAYLIST("playlist"),
    SMART_PLAYLIST("smart_playlist"),
    FOLDER("folder"),
    SEARCH("search"),
    HIDDEN_TRACKS("hidden_tracks");

    companion object {
        fun fromKey(key: String?): PlaybackSourceType =
            entries.firstOrNull { it.key == key } ?: ALL_TRACKS
    }
}

@Immutable
data class PlaybackSource(
    val type: PlaybackSourceType = PlaybackSourceType.ALL_TRACKS,
    val sourceId: String = "",
    val sourceTitle: String = ""
)

enum class RepeatModeState(val code: Int) {
    OFF(0),
    ALL(1),
    ONE(2);

    fun next(): RepeatModeState = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        fun fromCode(code: Int): RepeatModeState =
            entries.firstOrNull { it.code == code } ?: OFF
    }
}

@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.EN,
    val searchPlaybackEnabled: Boolean = true,
    val searchPlaybackMode: SearchPlaybackMode = SearchPlaybackMode.REPEAT_TRACK,
    val folderFilterMode: FolderFilterMode = FolderFilterMode.BLACKLIST,
    val selectedFolderPaths: Set<String> = emptySet(),
    val minDurationSeconds: Int = 30,
    val autoPlayOnBluetooth: Boolean = false
)

@Immutable
data class PersistedPlaybackState(
    val lastTrackId: Long = -1L,
    val lastPositionMs: Long = 0L,
    val lastQueueIndex: Int = 0,
    val sourceType: PlaybackSourceType = PlaybackSourceType.ALL_TRACKS,
    val sourceId: String = "",
    val sourceTitle: String = "",
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF
)

@Immutable
data class PlaybackUiState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val playbackContext: PlaybackContext = PlaybackContext.NORMAL,
    val playbackSource: PlaybackSource = PlaybackSource(),
    val hasPlayNextPendingInIsolation: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepAtEndOfTrack: Boolean = false
)

@Immutable
data class LocateTrackRequest(
    val trackId: Long,
    val source: PlaybackSource,
    val timestamp: Long = System.currentTimeMillis()
)

@Immutable
data class EqBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Int
)

@Immutable
data class EqualizerUiState(
    val isSupported: Boolean = true,
    val isEnabled: Boolean = false,
    val selectedPresetIndex: Int = 0,
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bands: List<EqBandInfo> = emptyList(),
    val bassBoostStrength: Int = 0,
    val audioSessionId: Int = 0
)
