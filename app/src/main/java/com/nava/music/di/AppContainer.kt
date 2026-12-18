package com.nava.music.di

import android.content.Context
import com.nava.music.data.backup.BackupManager
import com.nava.music.data.local.LyricsHelper
import com.nava.music.data.local.db.NavaDatabase
import com.nava.music.data.local.mediastore.MediaStoreScanner
import com.nava.music.data.local.prefs.SettingsRepository
import com.nava.music.data.playlist.M3uPlaylistManager
import com.nava.music.data.repository.MusicRepository
import com.nava.music.playback.AudioEffectsManager
import com.nava.music.playback.PlaybackController
import com.nava.music.ui.viewmodel.MainViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate
    )

    val database: NavaDatabase by lazy {
        NavaDatabase.getInstance(appContext)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext)
    }

    val mediaStoreScanner: MediaStoreScanner by lazy {
        MediaStoreScanner(appContext)
    }

    val audioEffectsManager: AudioEffectsManager by lazy {
        AudioEffectsManager(appContext)
    }

    val lyricsHelper: LyricsHelper by lazy {
        LyricsHelper(appContext)
    }

    val backupManager: BackupManager by lazy {
        BackupManager(
            context = appContext,
            musicDao = database.musicDao(),
            settingsRepository = settingsRepository
        )
    }

    val m3uPlaylistManager: M3uPlaylistManager by lazy {
        M3uPlaylistManager(
            context = appContext,
            musicDao = database.musicDao()
        )
    }

    val musicRepository: MusicRepository by lazy {
        MusicRepository(
            context = appContext,
            scanner = mediaStoreScanner,
            musicDao = database.musicDao(),
            settingsRepository = settingsRepository,
            applicationScope = applicationScope
        )
    }

    val playbackController: PlaybackController by lazy {
        PlaybackController(
            context = appContext,
            musicRepository = musicRepository,
            settingsRepository = settingsRepository,
            scope = applicationScope
        )
    }

    val mainViewModelFactory: MainViewModel.Factory by lazy {
        MainViewModel.Factory(
            musicRepository = musicRepository,
            settingsRepository = settingsRepository,
            playbackController = playbackController,
            backupManager = backupManager,
            audioEffectsManager = audioEffectsManager,
            lyricsHelper = lyricsHelper,
            m3uPlaylistManager = m3uPlaylistManager
        )
    }
}
