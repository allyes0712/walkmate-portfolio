package com.example.chatagent.feature.chat.generation

import android.content.Context
import android.os.SystemClock
import com.example.chatagent.platform.ai.runtime.DeviceMetricsHelper

interface InferenceTelemetry {
    fun epochMillis(): Long
    fun elapsedMillis(): Long
    fun ramMb(): Long
    fun temperatureCelsius(): Float
}

class AndroidInferenceTelemetry(private val context: Context) : InferenceTelemetry {
    override fun epochMillis() = System.currentTimeMillis()
    override fun elapsedMillis() = SystemClock.elapsedRealtime()
    override fun ramMb() = DeviceMetricsHelper.getAppRamUsageMb(context)
    override fun temperatureCelsius() = DeviceMetricsHelper.getBatteryTemperature(context)
}
