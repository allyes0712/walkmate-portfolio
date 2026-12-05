package com.example.chatagent.feature.walking.service

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.chatagent.feature.walking.data.DailyStepStore
import com.example.chatagent.feature.walking.data.DailyStepsNotification
import java.time.LocalDate
import java.time.ZoneId

/** Keeps the low power step sensor registered while daily counting is enabled. */
class DailyStepSensorService : Service(), SensorEventListener {
    private lateinit var manager: SensorManager
    private lateinit var store: DailyStepStore
    private val handler = Handler(Looper.getMainLooper())
    private var activeSensor: Sensor? = null
    private val midnight = object : Runnable {
        override fun run() {
            DailyStepsNotification.show(this@DailyStepSensorService, store.rollOverAtMidnight())
            scheduleMidnight()
        }
    }

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(SENSOR_SERVICE) as SensorManager
        store = DailyStepStore(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!DailyStepsNotification.isEnabled(this) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) !=
                PackageManager.PERMISSION_GRANTED)
        ) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        val notification = DailyStepsNotification.createNotification(this, store.today())
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    DailyStepsNotification.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
                )
            } else {
                startForeground(DailyStepsNotification.NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        manager.unregisterListener(this)
        activeSensor = null
        val sensors = listOfNotNull(
            manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER),
            manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        )
        for (sensor in sensors) {
            if (runCatching {
                    manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                }.getOrDefault(false)
            ) {
                activeSensor = sensor
                break
            }
        }
        if (activeSensor == null) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        scheduleMidnight()
        return START_STICKY
    }

    private fun scheduleMidnight() {
        handler.removeCallbacks(midnight)
        val nextMidnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        handler.postDelayed(midnight, (nextMidnight - System.currentTimeMillis()).coerceAtLeast(1000L))
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor != activeSensor) return
        val value = event.values.firstOrNull() ?: return
        val steps = when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> store.onCounter(value.toLong())
            Sensor.TYPE_STEP_DETECTOR -> store.onDetectorStep()
            else -> return
        }
        DailyStepsNotification.show(this, steps)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        handler.removeCallbacks(midnight)
        manager.unregisterListener(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
