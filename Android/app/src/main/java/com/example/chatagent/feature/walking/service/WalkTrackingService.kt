package com.example.chatagent.feature.walking.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.chatagent.MainActivity
import com.walkmate.R
import com.example.chatagent.app.lifecycle.AppVisibilityState
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.domain.WalkState
import com.example.chatagent.feature.walking.overlay.WalkPetOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 화면이 꺼지거나 백그라운드로 진입해도 끊김 없이 위치를 수신할 수 있도록 지원하는
 * 포그라운드 위치 추적 서비스 (Foreground Service with location type)
 */
class WalkTrackingService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var stateCollectJob: Job? = null
    private var visibilityCollectJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var latestWalkState = WalkState()
    private var isAppForeground = true
    private var overlayDismissedForSession = false
    private lateinit var petOverlayController: WalkPetOverlayController
    private lateinit var walkTracker: WalkTracker
    private val liveSharing by lazy { com.example.chatagent.app.AppContainer.get(application).liveWalkSharing }

    companion object {
        const val ACTION_START = "com.example.chatagent.feature.walking.ACTION_START"
        const val ACTION_STOP = "com.example.chatagent.feature.walking.ACTION_STOP"
        private const val NOTIFICATION_ID = 9527
        private const val CHANNEL_ID = "walk_tracking_channel"

        fun start(context: Context) {
            val intent = Intent(context, WalkTrackingService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WalkTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                try {
                    context.stopService(intent)
                } catch (_: Exception) {}
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        walkTracker = WalkTracker.getInstance(applicationContext)
        petOverlayController = WalkPetOverlayController(
            context = applicationContext,
            selectedCharacterId = { com.example.chatagent.app.AppContainer.get(application).characterRepository.selectedId.value },
            onTapped = { createAppPendingIntent().send() },
            onDismissed = { overlayDismissedForSession = true }
        )

        visibilityCollectJob = serviceScope.launch {
            AppVisibilityState.isForeground.collectLatest { foreground ->
                isAppForeground = foreground
                if (!foreground) {
                    // 설정 화면 전환이나 짧은 Activity 재생성 때 깜빡이지 않게 약간 기다린다.
                    delay(350L)
                }
                refreshPetOverlay()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundTracking()
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (!walkTracker.state.value.isTrackingActive) {
                    stopSelfResult(startId)
                    return START_NOT_STICKY
                }
                overlayDismissedForSession = false
                startForegroundTracking()
            }
            null -> {
                // The UI restores a checkpoint only after the user opens the app.
                // Do not start an empty session from a restarted service alone.
                if (!walkTracker.state.value.isTrackingActive) {
                    stopSelfResult(startId)
                    return START_NOT_STICKY
                }
                startForegroundTracking()
            }
        }
        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "chatAgent:WalkTrackingWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L) // 최대 4시간 안전 타임아웃
            }
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }

    private fun startForegroundTracking() {
        acquireWakeLock()
        latestWalkState = walkTracker.state.value
        val initialText = WalkNotificationFormatter.format(latestWalkState, liveSharing.target.value?.friend?.name)
        val initialNotification = buildNotification(initialText.title, initialText.content)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                        (if (walkTracker.hasStepSensor() &&
                            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) ==
                            PackageManager.PERMISSION_GRANTED
                        ) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0)
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // WalkTracker 상태 구독하여 알림창에 이동 거리 및 시간 실시간 갱신
        stateCollectJob?.cancel()
        stateCollectJob = serviceScope.launch {
            // 화면이 꺼져 있을 때도 알림에서 현재 위치를 받을 친구를 확인할 수 있다.
            combine(walkTracker.state, liveSharing.target) { state, target -> state to target }
                .collectLatest { (state, target) ->
                    latestWalkState = state
                    petOverlayController.update(state)
                    refreshPetOverlay()
                    if (state.isTrackingActive) {
                        val text = WalkNotificationFormatter.format(state, target?.friend?.name)
                        updateNotification(text.title, text.content)
                    }
                }
        }
    }

    private fun stopForegroundTracking() {
        stateCollectJob?.cancel()
        stateCollectJob = null
        petOverlayController.hide()
        releaseWakeLock()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun refreshPetOverlay() {
        val hasOverlayPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            Settings.canDrawOverlays(this)
        val shouldShow = latestWalkState.isTrackingActive &&
            !isAppForeground &&
            !overlayDismissedForSession &&
            hasOverlayPermission

        if (shouldShow) {
            petOverlayController.show()
            petOverlayController.update(latestWalkState)
        } else {
            petOverlayController.hide()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "산책 실시간 기록",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "산책 중 이동 경로 및 거리를 화면이 꺼져도 백그라운드에서 실시간 기록합니다."
                setShowBadge(false)
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(createAppPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createAppPendingIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun updateNotification(title: String, content: String) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.notify(NOTIFICATION_ID, buildNotification(title, content))
    }

    override fun onDestroy() {
        stopForegroundTracking()
        visibilityCollectJob?.cancel()
        visibilityCollectJob = null
        serviceScope.cancel()
        super.onDestroy()
    }
}
