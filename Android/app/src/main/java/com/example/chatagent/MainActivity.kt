package com.example.chatagent

import android.os.Bundle
import com.walkmate.BuildConfig
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.chatagent.feature.onboarding.OnboardingViewModel
import com.example.chatagent.feature.onboarding.OnboardingScreen
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.example.chatagent.app.AppBootstrapper
import com.example.chatagent.app.AppContainer
import com.example.chatagent.app.AppViewModelFactory
import com.example.chatagent.app.lifecycle.AppVisibilityState
import com.example.chatagent.app.navigation.AppNavHost
import com.example.chatagent.capability.music.analysis.MediaAnalysisViewModel
import com.example.chatagent.capability.music.capture.PlaybackCaptureActivityCoordinator
import com.example.chatagent.designsystem.theme.PlannerTheme
import com.example.chatagent.feature.chat.presentation.ChatViewModel
import com.example.chatagent.feature.settings.presentation.SettingsViewModel
import com.example.chatagent.feature.walking.data.DailyStepsNotification
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.Gltfio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val mediaAnalysisViewModel by lazy {
        ViewModelProvider(this)[MediaAnalysisViewModel::class.java]
    }
    private val playbackCaptureCoordinator = PlaybackCaptureActivityCoordinator(this) {
        mediaAnalysisViewModel.refreshCurrentMedia()
    }

    companion object {
        init {
            Filament.init()
            Gltfio.init()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.chatagent.platform.rendering3d.scene.GardenSceneTime.setPreviewHour(
            if (BuildConfig.DEBUG && intent.hasExtra("garden_preview_hour"))
                intent.getFloatExtra("garden_preview_hour", Float.NaN) else null
        )
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        showStorageLoading()
        lifecycleScope.launch {
            try {
                AppBootstrapper.prepareStorage(applicationContext)
                val container = AppContainer.get(application)
                container.walkTracker.recoverCheckpoint(container.historyRepository)
                showReadyApplication()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showStorageFailure(error)
            }
        }
    }

    private fun showReadyApplication() {
        AppBootstrapper.initializeRuntime(applicationContext)
        DailyStepsNotification.restoreSchedule(applicationContext)
        val container = AppContainer.get(application)
        container.walkTracker.refreshCurrentLocation()
        val factory = AppViewModelFactory(application)

        // Reconnect Activity-scoped consumers even when the foreground service survived recreation.
        mediaAnalysisViewModel
        val chatViewModel = ViewModelProvider(this, factory)[ChatViewModel::class.java]
        val settingsViewModel = ViewModelProvider(this, factory)[SettingsViewModel::class.java]
        val onboardingViewModel = ViewModelProvider(this)[OnboardingViewModel::class.java]
        observeApplicationVisibility()

        setContent {
            PlannerTheme {
                val onboarding by onboardingViewModel.uiState.collectAsState()
                if (!onboarding.completed) {
                    OnboardingScreen(onboardingViewModel, container.characterRepository) {
                        chatViewModel.scanAndAutoLoadModel()
                    }
                } else AppNavHost(
                    chatViewModel = chatViewModel,
                    settingsViewModel = settingsViewModel,
                    historyRepository = container.historyRepository,
                    historyTrackLookup = container.historyTrackLookup,
                    walkTracker = container.walkTracker,
                    friendSharing = container.friendSharing,
                    liveSharing = container.liveWalkSharing,
                    characterRepository = container.characterRepository,
                    onStartAudioCapture = playbackCaptureCoordinator::request,
                    onStopAudioCapture = playbackCaptureCoordinator::stop
                )
            }
        }
    }

    private fun observeApplicationVisibility() {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = AppVisibilityState.setForeground(true)

            override fun onStop(owner: LifecycleOwner) {
                AppVisibilityState.setForeground(false)
            }
        })
    }

    private fun showStorageLoading() = setContent {
        PlannerTheme { Text("저장소를 준비하고 있습니다…") }
    }

    private fun showStorageFailure(error: Exception) = setContent {
        PlannerTheme {
            Text(
                "저장소 통합을 완료하지 못했습니다. 기존 데이터는 보존되어 있습니다.\n" +
                    (error.message ?: "앱을 다시 실행해 주세요.")
            )
        }
    }
}
