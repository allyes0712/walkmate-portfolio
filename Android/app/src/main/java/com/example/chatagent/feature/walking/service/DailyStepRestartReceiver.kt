package com.example.chatagent.feature.walking.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.chatagent.feature.walking.data.DailyStepsNotification

class DailyStepRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            DailyStepsNotification.restoreSchedule(context)
        }
    }
}
