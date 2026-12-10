package com.nava.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.ui.screens.MainShell
import com.nava.music.ui.screens.OnboardingScreen
import com.nava.music.ui.screens.PermissionScreen
import com.nava.music.ui.screens.hasRequiredAudioPermission
import com.nava.music.ui.theme.NavaTheme
import com.nava.music.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by lazy {
        val container = (application as NavaApplication).container
        ViewModelProvider(this, container.mainViewModelFactory)[MainViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            val onboardingCompleted by mainViewModel.onboardingCompleted.collectAsStateWithLifecycle()
            val isGuideReplayOpen by mainViewModel.isGuideReplayOpen.collectAsStateWithLifecycle()

            var hasPermission by remember {
                mutableStateOf(hasRequiredAudioPermission(this@MainActivity))
            }

            // Re-check audio permission when returning from system App Settings
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        mainViewModel.ensurePlaybackConnected()
                        val grantedNow = hasRequiredAudioPermission(this@MainActivity)
                        if (grantedNow && !hasPermission) {
                            hasPermission = true
                            mainViewModel.refreshLibrary()
                        } else if (!grantedNow && hasPermission) {
                            hasPermission = false
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            NavaTheme(
                themeMode = settings.themeMode,
                language = settings.language
            ) {
                when {
                    !onboardingCompleted -> {
                        OnboardingScreen(
                            currentLanguage = settings.language,
                            isReplayMode = false,
                            onSelectLanguage = { mainViewModel.setLanguage(it) },
                            onFinish = { mainViewModel.completeOnboarding() }
                        )
                    }

                    isGuideReplayOpen -> {
                        OnboardingScreen(
                            currentLanguage = settings.language,
                            isReplayMode = true,
                            onSelectLanguage = { mainViewModel.setLanguage(it) },
                            onFinish = { mainViewModel.closeAppGuide() }
                        )
                    }

                    hasPermission -> {
                        MainShell(viewModel = mainViewModel)
                    }

                    else -> {
                        PermissionScreen(
                            onPermissionGranted = {
                                hasPermission = true
                                mainViewModel.refreshLibrary()
                            }
                        )
                    }
                }
            }
        }
    }
}
