package com.example.chatagent.feature.walking.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Counts only steps observed while the current walk is running. */
internal class WalkStepSensor(
    context: Context,
    private val onCountChanged: (Long) -> Unit
) : SensorEventListener {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val detector = manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val counter = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val accumulator = WalkStepAccumulator()
    private var activeSensor: Sensor? = null

    fun isAvailable(): Boolean = detector != null || counter != null

    fun start(initialCount: Long = 0L): Boolean {
        stop()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACTIVITY_RECOGNITION) !=
            PackageManager.PERMISSION_GRANTED
        ) return false

        accumulator.reset(initialCount)
        for (sensor in listOfNotNull(detector, counter).distinct()) {
            val registered = try {
                manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            } catch (_: SecurityException) {
                false
            }
            if (registered) {
                activeSensor = sensor
                return true
            }
        }
        return false
    }

    fun pause() { accumulator.pause() }

    fun resume() { accumulator.resume() }

    fun stop() {
        manager.unregisterListener(this)
        activeSensor = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor != activeSensor) return
        val value = event.values.firstOrNull() ?: return
        val count = when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> accumulator.onDetectorStep(value)
            Sensor.TYPE_STEP_COUNTER -> accumulator.onCounterReading(value.toLong())
            else -> null
        }
        if (count != null) onCountChanged(count)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** Keeps a sensor's reboot-relative values separate from this walk's count. */
internal class WalkStepAccumulator {
    private var count = 0L
    private var paused = false
    private var counterBaseline: Long? = null

    fun reset(initialCount: Long) {
        count = initialCount.coerceAtLeast(0L)
        paused = false
        counterBaseline = null
    }

    fun pause() { paused = true }

    fun resume() {
        paused = false
        counterBaseline = null
    }

    fun onDetectorStep(value: Float): Long? {
        if (paused || value < 1f) return null
        count += value.toLong()
        return count
    }

    fun onCounterReading(value: Long): Long? {
        val previous = counterBaseline
        counterBaseline = value
        if (paused || previous == null || value < previous) return null
        val delta = value - previous
        if (delta == 0L) return null
        count += delta
        return count
    }
}
