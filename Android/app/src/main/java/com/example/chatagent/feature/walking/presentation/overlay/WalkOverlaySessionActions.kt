package com.example.chatagent.feature.walking.presentation.overlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.chatagent.capability.music.service.MediaNotificationListener
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.walking.application.WalkSessionCoordinator
import com.example.chatagent.feature.walking.data.WalkTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class WalkOverlaySessionActions(
    val isPreparingWalk: Boolean,
    val showMediaPermissionDialog: Boolean,
    val requestStart: (simulate: Boolean) -> Unit,
    val resumeRecoveredWalk: () -> Unit,
    val saveRecoveredWalk: () -> Unit,
    val finishWalk: () -> Unit,
    val openMediaPermissionSettings: () -> Unit,
    val startWithoutMusic: () -> Unit,
    val dismissMediaPermissionDialog: () -> Unit
)

/** Session actions share the overlay's scope and remain available when its panel is hidden. */
@Composable
internal fun rememberWalkOverlaySessionActions(
    historyRepository: HistoryRepository,
    walkTracker: WalkTracker,
    coroutineScope: CoroutineScope,
    onPrepareForWalk: suspend () -> Unit,
    onDismissOverlay: () -> Unit
): WalkOverlaySessionActions {
    val context = LocalContext.current
    var showMediaPermissionDialog by remember { mutableStateOf(false) }
    var pendingSimulationStart by remember { mutableStateOf(false) }
    var isPreparingWalk by remember { mutableStateOf(false) }
    var isRequestingStepPermission by remember { mutableStateOf(false) }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    fun startWalkAfterStepPermission(simulate: Boolean) {
        if (isPreparingWalk) return
        coroutineScope.launch {
            isPreparingWalk = true
            try {
                if (!walkTracker.state.value.isTrackingActive) {
                    onPrepareForWalk()
                    walkTracker.startTracking()
                }
                if (!simulate && !walkTracker.hasStepSensor()) {
                    Toast.makeText(context, "이 기기에는 걸음 센서가 없어 산책 걸음 수를 표시할 수 없습니다.", Toast.LENGTH_LONG).show()
                }
                if (simulate && !walkTracker.state.value.isSimulating) {
                    walkTracker.toggleSimulation()
                }
                Toast.makeText(
                    context,
                    if (simulate) "가상 산책 시뮬레이션을 시작합니다"
                    else "산책을 시작합니다! 이동 궤적과 재생 음악이 기록됩니다",
                    Toast.LENGTH_SHORT
                ).show()

                onDismissOverlay()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                    Toast.makeText(context, "앱 밖에서 3D 펫을 보려면 '다른 앱 위에 표시'를 허용해주세요.", Toast.LENGTH_LONG).show()
                    try {
                        overlayPermissionLauncher.launch(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "오버레이 권한 설정을 열 수 없습니다.", Toast.LENGTH_SHORT).show()
                    }
                }
            } finally {
                isPreparingWalk = false
            }
        }
    }

    val stepPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        isRequestingStepPermission = false
        if (!granted) {
            Toast.makeText(context, "걸음 수 권한이 없어 산책 걸음 수를 표시할 수 없습니다.", Toast.LENGTH_LONG).show()
        }
        startWalkAfterStepPermission(false)
    }

    fun startWalkNow(simulate: Boolean) {
        if (simulate || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startWalkAfterStepPermission(simulate)
            return
        }
        if (isPreparingWalk || isRequestingStepPermission) return
        isRequestingStepPermission = true
        stepPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
    }

    val notificationAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (MediaNotificationListener.isNotificationAccessGranted(context)) {
            MediaNotificationListener.requestReconnect(context)
            val simulate = pendingSimulationStart
            pendingSimulationStart = false
            startWalkNow(simulate)
        } else {
            Toast.makeText(context, "알림 접근을 허용해야 재생 음악을 기록할 수 있습니다.", Toast.LENGTH_LONG).show()
        }
    }

    fun requestWalkStart(simulate: Boolean) {
        if (MediaNotificationListener.isNotificationAccessGranted(context)) {
            MediaNotificationListener.requestReconnect(context)
            startWalkNow(simulate)
        } else {
            pendingSimulationStart = simulate
            showMediaPermissionDialog = true
        }
    }

    fun resumeRecoveredWalk() {
        if (!walkTracker.hasLocationPermission()) {
            Toast.makeText(context, "위치 권한을 허용한 뒤 다시 시도해 주세요.", Toast.LENGTH_LONG).show()
        } else {
            coroutineScope.launch {
                isPreparingWalk = true
                try {
                    onPrepareForWalk()
                    if (!walkTracker.resumeRecoveredWalk()) {
                        Toast.makeText(context, "산책을 재개할 수 없습니다.", Toast.LENGTH_LONG).show()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Toast.makeText(context, "산책 재개에 실패했습니다: ${error.message}", Toast.LENGTH_LONG).show()
                } finally {
                    isPreparingWalk = false
                }
            }
        }
    }

    fun saveRecoveredWalk() {
        coroutineScope.launch {
            isPreparingWalk = true
            try {
                WalkSessionCoordinator.finishAndSaveWalk(context, historyRepository, walkTracker)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Toast.makeText(context, "산책 저장에 실패했습니다: ${error.message}", Toast.LENGTH_LONG).show()
            } finally {
                isPreparingWalk = false
            }
        }
    }

    fun finishWalk() {
        coroutineScope.launch {
            val savedRecord = try {
                WalkSessionCoordinator.finishAndSaveWalk(context, historyRepository, walkTracker)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Toast.makeText(context, "산책 저장에 실패했습니다. 다시 종료해 주세요.", Toast.LENGTH_LONG).show()
                return@launch
            }
            if (savedRecord == null) {
                onDismissOverlay()
                return@launch
            }
            val dist = savedRecord.walkDistanceMeters.toInt()
            Toast.makeText(
                context,
                "산책 완료! 이동 경로(${dist}m)가 History에 저장되었습니다",
                Toast.LENGTH_LONG
            ).show()
            onDismissOverlay()
        }
    }

    return WalkOverlaySessionActions(
        isPreparingWalk = isPreparingWalk,
        showMediaPermissionDialog = showMediaPermissionDialog,
        requestStart = ::requestWalkStart,
        resumeRecoveredWalk = ::resumeRecoveredWalk,
        saveRecoveredWalk = ::saveRecoveredWalk,
        finishWalk = ::finishWalk,
        openMediaPermissionSettings = {
            showMediaPermissionDialog = false
            try {
                notificationAccessLauncher.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(context, "설정 화면을 열 수 없습니다.", Toast.LENGTH_SHORT).show()
            }
        },
        startWithoutMusic = {
            showMediaPermissionDialog = false
            val simulate = pendingSimulationStart
            pendingSimulationStart = false
            startWalkNow(simulate)
        },
        dismissMediaPermissionDialog = { showMediaPermissionDialog = false }
    )
}
