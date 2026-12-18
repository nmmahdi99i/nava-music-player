package com.nava.music.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nava.music.data.backup.BackupSettings
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.FolderFilterMode
import com.nava.music.domain.model.PersistedPlaybackState
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.RepeatModeState
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.navaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nava_settings")

data class LastTrackSnapshot(
    val trackId: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String,
    val durationMs: Long
)

class SettingsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore: DataStore<Preferences> = appContext.navaDataStore

    // کش همگام و فوق‌سریع برای تم، زبان، راهنمای اولین ورود، رکورد کوییز و بیدار شدن فوری سرویس
    private val bootPrefs = appContext.getSharedPreferences("nava_boot_prefs", Context.MODE_PRIVATE)

    private val _onboardingCompleted = MutableStateFlow(bootPrefs.getBoolean("onboarding_completed", false))
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    fun setOnboardingCompleted(completed: Boolean) {
        bootPrefs.edit().putBoolean("onboarding_completed", completed).apply()
        _onboardingCompleted.value = completed
    }

    private val _quizHighScore = MutableStateFlow(bootPrefs.getInt("quiz_high_score", 0))
    val quizHighScore: StateFlow<Int> = _quizHighScore.asStateFlow()

    private val _quizBestStreak = MutableStateFlow(bootPrefs.getInt("quiz_best_streak", 0))
    val quizBestStreak: StateFlow<Int> = _quizBestStreak.asStateFlow()

    fun recordQuizResult(score: Int, bestStreak: Int): Boolean {
        val currentHigh = _quizHighScore.value
        val currentStreak = _quizBestStreak.value
        val isNewRecord = score > currentHigh && score > 0
        val newHigh = maxOf(currentHigh, score)
        val newStreak = maxOf(currentStreak, bestStreak)
        if (newHigh != currentHigh || newStreak != currentStreak) {
            bootPrefs.edit()
                .putInt("quiz_high_score", newHigh)
                .putInt("quiz_best_streak", newStreak)
                .apply()
            _quizHighScore.value = newHigh
            _quizBestStreak.value = newStreak
        }
        return isNewRecord
    }

    fun saveLastTrackSnapshotSync(
        trackId: Long,
        contentUri: String,
        title: String,
        artist: String,
        album: String,
        artworkUri: String,
        durationMs: Long,
        commit: Boolean = false
    ) {
        if (trackId == -1L || contentUri.isBlank()) return
        val prevTrackId = bootPrefs.getLong("snap_track_id", -1L)
        val prevDur = bootPrefs.getLong("snap_duration_ms", 0L).coerceAtLeast(0L)
        val resolvedDuration = when {
            durationMs > 0L -> durationMs
            prevTrackId == trackId && prevDur > 0L -> prevDur
            else -> 0L
        }
        val editor = bootPrefs.edit()
            .putLong("snap_track_id", trackId)
            .putString("snap_content_uri", contentUri)
            .putString("snap_title", title)
            .putString("snap_artist", artist)
            .putString("snap_album", album)
            .putString("snap_artwork_uri", artworkUri)
            .putLong("snap_duration_ms", resolvedDuration)
        if (commit) editor.commit() else editor.apply()
    }

    fun getLastTrackSnapshotSync(): LastTrackSnapshot? {
        val id = bootPrefs.getLong("snap_track_id", -1L)
        val uri = bootPrefs.getString("snap_content_uri", null)
        if (id == -1L || uri.isNullOrBlank()) return null
        return LastTrackSnapshot(
            trackId = id,
            contentUri = uri,
            title = bootPrefs.getString("snap_title", null).orEmpty(),
            artist = bootPrefs.getString("snap_artist", null).orEmpty(),
            album = bootPrefs.getString("snap_album", null).orEmpty(),
            artworkUri = bootPrefs.getString("snap_artwork_uri", null).orEmpty(),
            durationMs = bootPrefs.getLong("snap_duration_ms", 0L).coerceAtLeast(0L)
        )
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val SEARCH_PLAYBACK_ENABLED = booleanPreferencesKey("search_playback_enabled")
        val SEARCH_PLAYBACK_MODE = stringPreferencesKey("search_playback_mode")
        val FOLDER_FILTER_MODE = stringPreferencesKey("folder_filter_mode")
        val SELECTED_FOLDER_PATHS = stringSetPreferencesKey("selected_folder_paths")
        val MIN_DURATION_SECONDS = intPreferencesKey("min_duration_seconds")
        val AUTO_PLAY_ON_BLUETOOTH = booleanPreferencesKey("auto_play_on_bluetooth")

        // Persisted playback session
        val LAST_TRACK_ID = longPreferencesKey("last_track_id")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_QUEUE_INDEX = intPreferencesKey("last_queue_index")
        val LAST_SOURCE_TYPE = stringPreferencesKey("last_source_type")
        val LAST_SOURCE_ID = stringPreferencesKey("last_source_id")
        val LAST_SOURCE_TITLE = stringPreferencesKey("last_source_title")
        val LAST_SHUFFLE_ENABLED = booleanPreferencesKey("last_shuffle_enabled")
        val LAST_REPEAT_MODE = intPreferencesKey("last_repeat_mode")
    }

    fun getInitialSettingsSync(): AppSettings {
        val theme = ThemeMode.fromKey(bootPrefs.getString("theme_mode", null))
        val lang = AppLanguage.fromKey(bootPrefs.getString("language", null))
        return AppSettings(themeMode = theme, language = lang)
    }

    fun getPersistedPlaybackStateSync(): PersistedPlaybackState {
        return PersistedPlaybackState(
            lastTrackId = bootPrefs.getLong("pb_last_track_id", -1L),
            lastPositionMs = bootPrefs.getLong("pb_last_position_ms", 0L),
            lastQueueIndex = bootPrefs.getInt("pb_last_queue_index", 0),
            sourceType = PlaybackSourceType.fromKey(bootPrefs.getString("pb_last_source_type", null)),
            sourceId = bootPrefs.getString("pb_last_source_id", null) ?: "",
            sourceTitle = bootPrefs.getString("pb_last_source_title", null) ?: "",
            shuffleEnabled = bootPrefs.getBoolean("pb_last_shuffle_enabled", false),
            repeatMode = RepeatModeState.fromCode(bootPrefs.getInt("pb_last_repeat_mode", 0))
        )
    }

    fun mirrorPlaybackSessionSync(
        trackId: Long,
        positionMs: Long,
        source: PlaybackSource,
        shuffleEnabled: Boolean,
        repeatMode: RepeatModeState,
        queueIndex: Int = 0,
        commit: Boolean = false
    ) {
        val editor = bootPrefs.edit()
            .putLong("pb_last_track_id", trackId)
            .putLong("pb_last_position_ms", positionMs.coerceAtLeast(0L))
            .putInt("pb_last_queue_index", queueIndex.coerceAtLeast(0))
            .putString("pb_last_source_type", source.type.key)
            .putString("pb_last_source_id", source.sourceId)
            .putString("pb_last_source_title", source.sourceTitle)
            .putBoolean("pb_last_shuffle_enabled", shuffleEnabled)
            .putInt("pb_last_repeat_mode", repeatMode.code)
        if (commit) editor.commit() else editor.apply()
    }

    private fun mirrorBootPrefs(theme: ThemeMode? = null, language: AppLanguage? = null) {
        val editor = bootPrefs.edit()
        if (theme != null) editor.putString("theme_mode", theme.key)
        if (language != null) editor.putString("language", language.key)
        editor.apply()
    }

    private val safePreferences: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val settingsFlow: Flow<AppSettings> = safePreferences.map { prefs ->
        val theme = ThemeMode.fromKey(prefs[Keys.THEME_MODE])
        val lang = AppLanguage.fromKey(prefs[Keys.LANGUAGE])
        if (bootPrefs.getString("theme_mode", null) != theme.key ||
            bootPrefs.getString("language", null) != lang.key
        ) {
            mirrorBootPrefs(theme, lang)
        }
        AppSettings(
            themeMode = theme,
            language = lang,
            searchPlaybackEnabled = prefs[Keys.SEARCH_PLAYBACK_ENABLED] ?: true,
            searchPlaybackMode = SearchPlaybackMode.fromKey(prefs[Keys.SEARCH_PLAYBACK_MODE]),
            folderFilterMode = FolderFilterMode.fromKey(prefs[Keys.FOLDER_FILTER_MODE]),
            selectedFolderPaths = prefs[Keys.SELECTED_FOLDER_PATHS] ?: emptySet(),
            minDurationSeconds = prefs[Keys.MIN_DURATION_SECONDS] ?: 30,
            autoPlayOnBluetooth = prefs[Keys.AUTO_PLAY_ON_BLUETOOTH] ?: false
        )
    }

    val persistedPlaybackStateFlow: Flow<PersistedPlaybackState> = safePreferences.map { prefs ->
        val state = PersistedPlaybackState(
            lastTrackId = prefs[Keys.LAST_TRACK_ID] ?: -1L,
            lastPositionMs = prefs[Keys.LAST_POSITION_MS] ?: 0L,
            lastQueueIndex = prefs[Keys.LAST_QUEUE_INDEX] ?: 0,
            sourceType = PlaybackSourceType.fromKey(prefs[Keys.LAST_SOURCE_TYPE]),
            sourceId = prefs[Keys.LAST_SOURCE_ID] ?: "",
            sourceTitle = prefs[Keys.LAST_SOURCE_TITLE] ?: "",
            shuffleEnabled = prefs[Keys.LAST_SHUFFLE_ENABLED] ?: false,
            repeatMode = RepeatModeState.fromCode(prefs[Keys.LAST_REPEAT_MODE] ?: 0)
        )
        if (state.lastTrackId != -1L && bootPrefs.getLong("pb_last_track_id", -1L) == -1L) {
            mirrorPlaybackSessionSync(
                trackId = state.lastTrackId,
                positionMs = state.lastPositionMs,
                source = PlaybackSource(state.sourceType, state.sourceId, state.sourceTitle),
                shuffleEnabled = state.shuffleEnabled,
                repeatMode = state.repeatMode,
                queueIndex = state.lastQueueIndex
            )
        }
        state
    }

    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    suspend fun getPersistedPlaybackState(): PersistedPlaybackState {
        val syncState = getPersistedPlaybackStateSync()
        if (syncState.lastTrackId != -1L) return syncState
        return persistedPlaybackStateFlow.first()
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        mirrorBootPrefs(theme = mode)
        dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setLanguage(language: AppLanguage) {
        mirrorBootPrefs(language = language)
        dataStore.edit { it[Keys.LANGUAGE] = language.key }
    }

    suspend fun setSearchPlaybackEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SEARCH_PLAYBACK_ENABLED] = enabled }
    }

    suspend fun setSearchPlaybackMode(mode: SearchPlaybackMode) {
        dataStore.edit { it[Keys.SEARCH_PLAYBACK_MODE] = mode.key }
    }

    suspend fun setFolderFilterMode(mode: FolderFilterMode) {
        dataStore.edit { it[Keys.FOLDER_FILTER_MODE] = mode.key }
    }

    suspend fun toggleFolderPath(normalizedPath: String) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.SELECTED_FOLDER_PATHS]?.toMutableSet() ?: mutableSetOf()
            if (current.contains(normalizedPath)) {
                current.remove(normalizedPath)
            } else {
                current.add(normalizedPath)
            }
            prefs[Keys.SELECTED_FOLDER_PATHS] = current
        }
    }

    suspend fun clearSelectedFolders() {
        dataStore.edit { it[Keys.SELECTED_FOLDER_PATHS] = emptySet() }
    }

    suspend fun setMinDurationSeconds(seconds: Int) {
        dataStore.edit { it[Keys.MIN_DURATION_SECONDS] = seconds.coerceAtLeast(0) }
    }

    suspend fun setAutoPlayOnBluetooth(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PLAY_ON_BLUETOOTH] = enabled }
    }

    suspend fun savePlaybackSession(
        trackId: Long,
        positionMs: Long,
        source: PlaybackSource,
        shuffleEnabled: Boolean,
        repeatMode: RepeatModeState,
        queueIndex: Int = 0
    ) {
        mirrorPlaybackSessionSync(
            trackId = trackId,
            positionMs = positionMs,
            source = source,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            queueIndex = queueIndex
        )
        dataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = trackId
            prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
            prefs[Keys.LAST_QUEUE_INDEX] = queueIndex.coerceAtLeast(0)
            prefs[Keys.LAST_SOURCE_TYPE] = source.type.key
            prefs[Keys.LAST_SOURCE_ID] = source.sourceId
            prefs[Keys.LAST_SOURCE_TITLE] = source.sourceTitle
            prefs[Keys.LAST_SHUFFLE_ENABLED] = shuffleEnabled
            prefs[Keys.LAST_REPEAT_MODE] = repeatMode.code
        }
    }

    suspend fun savePlaybackPositionOnly(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        bootPrefs.edit().putLong("pb_last_position_ms", safePos).apply()
        dataStore.edit { prefs ->
            prefs[Keys.LAST_POSITION_MS] = safePos
        }
    }

    suspend fun restoreFromBackup(backup: BackupSettings) {
        val theme = ThemeMode.fromKey(backup.themeMode)
        val lang = AppLanguage.fromKey(backup.language)
        mirrorBootPrefs(theme, lang)
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = theme.key
            prefs[Keys.LANGUAGE] = lang.key
            prefs[Keys.SEARCH_PLAYBACK_ENABLED] = backup.searchPlaybackEnabled
            prefs[Keys.SEARCH_PLAYBACK_MODE] = SearchPlaybackMode.fromKey(backup.searchPlaybackMode).key
            prefs[Keys.FOLDER_FILTER_MODE] = FolderFilterMode.fromKey(backup.folderFilterMode).key
            prefs[Keys.SELECTED_FOLDER_PATHS] = backup.selectedFolderPaths.toSet()
            prefs[Keys.MIN_DURATION_SECONDS] = backup.minDurationSeconds.coerceAtLeast(0)
        }
    }
}
