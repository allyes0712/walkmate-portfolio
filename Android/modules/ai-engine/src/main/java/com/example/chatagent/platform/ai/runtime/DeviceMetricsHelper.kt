package com.example.chatagent.platform.ai.runtime

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.Process

/** Android process and battery metrics used by inference telemetry. */
object DeviceMetricsHelper {

    /**
     * 배터리/기기 온도 (°C 단위) 측정
     */
    fun getBatteryTemperature(context: Context): Float {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            if (temp > 0) temp / 10.0f else 0.0f
        } catch (e: Exception) {
            0.0f
        }
    }

    /**
     * 앱 프로세스의 PSS 메모리 사용량 (MB 단위) 측정
     * Native 힙 및 mmap된 모델 파일 메모리(llama.cpp) 포함
     */
    fun getAppRamUsageMb(context: Context): Long {
        return try {
            val pssKb = Debug.getPss()
            if (pssKb > 0) {
                pssKb / 1024L
            } else {
                val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val memInfo = actManager?.getProcessMemoryInfo(intArrayOf(Process.myPid()))
                val kb = memInfo?.firstOrNull()?.totalPss ?: 0
                if (kb > 0) {
                    kb / 1024L
                } else {
                    val runtime = Runtime.getRuntime()
                    (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
                }
            }
        } catch (e: Exception) {
            val runtime = Runtime.getRuntime()
            (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        }
    }
}
