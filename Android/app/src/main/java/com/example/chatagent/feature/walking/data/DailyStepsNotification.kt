package com.example.chatagent.feature.walking.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import com.example.chatagent.MainActivity
import com.example.chatagent.feature.walking.service.DailyStepSensorService
import com.walkmate.R
import java.time.LocalDate
import java.util.Locale

/** The daily total is collected by the phone sensor from the time tracking is enabled. */
object DailyStepsNotification {
    private const val PREFS = "daily_steps_notification"
    private const val KEY_ENABLED = "enabled"
    internal const val NOTIFICATION_ID = 9528
    private const val CHANNEL_ID = "daily_steps_channel"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun hasStepSensor(context: Context): Boolean {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        return manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null ||
            manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        cancelOldStepJobs(context)
        if (enabled) startService(context) else {
            context.stopService(Intent(context, DailyStepSensorService::class.java))
            DailyStepStore(context).clearBaseline()
            removeNotification(context)
        }
    }

    fun restoreSchedule(context: Context) {
        cancelOldStepJobs(context)
        if (isEnabled(context)) startService(context)
    }

    private fun startService(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        if (!hasStepSensor(context)) return
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DailyStepSensorService::class.java)
            )
        }
    }

    private fun cancelOldStepJobs(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        manager.cancelUniqueWork("daily_steps_notification_periodic")
        manager.cancelUniqueWork("daily_steps_notification_immediate")
    }

    internal fun removeNotification(context: Context) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(NOTIFICATION_ID)
    }

    internal fun createNotification(context: Context, steps: Long): Notification {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "오늘 걸음 수",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "휴대폰 센서가 측정한 오늘 걸음 수를 표시합니다." }
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("오늘 걸음 수 · 휴대폰 센서")
            .setContentText("${String.format(Locale.KOREA, "%,d", steps)} 걸음")
            .setContentIntent(pendingIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    internal fun show(context: Context, steps: Long) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFICATION_ID, createNotification(context, steps))
    }
}

/** Persists sensor readings so service restarts do not discard steps already collected today. */
internal class DailyStepStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("daily_step_sensor", Context.MODE_PRIVATE)
    private val dateKey = "date"
    private val stepsKey = "steps"
    private val rawKey = "last_raw"

    fun today(): Long {
        resetIfNewDay()
        return prefs.getLong(stepsKey, 0L)
    }

    fun rollOverAtMidnight(): Long {
        val raw = prefs.getLong(rawKey, -1L)
        prefs.edit().putString(dateKey, LocalDate.now().toString())
            .putLong(stepsKey, 0L).putLong(rawKey, raw).apply()
        return 0L
    }

    fun onCounter(raw: Long): Long {
        resetIfNewDay()
        val previous = prefs.getLong(rawKey, -1L)
        val delta = when {
            previous < 0L -> 0L
            raw >= previous -> raw - previous
            else -> raw.coerceAtLeast(0L)
        }
        val steps = prefs.getLong(stepsKey, 0L) + delta
        prefs.edit().putLong(rawKey, raw).putLong(stepsKey, steps).apply()
        return steps
    }

    fun onDetectorStep(): Long {
        resetIfNewDay()
        val steps = prefs.getLong(stepsKey, 0L) + 1L
        prefs.edit().putLong(stepsKey, steps).apply()
        return steps
    }

    fun clearBaseline() {
        prefs.edit().putLong(rawKey, -1L).apply()
    }

    private fun resetIfNewDay() {
        val today = LocalDate.now().toString()
        if (prefs.getString(dateKey, null) == today) return
        prefs.edit().putString(dateKey, today).putLong(stepsKey, 0L)
            .putLong(rawKey, -1L).apply()
    }
}
