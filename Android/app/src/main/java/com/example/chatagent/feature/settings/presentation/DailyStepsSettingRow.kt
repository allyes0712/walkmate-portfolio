package com.example.chatagent.feature.settings.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.chatagent.feature.walking.data.DailyStepsNotification

@Composable
internal fun DailyStepsSettingRow() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(DailyStepsNotification.isEnabled(context)) }
    val sensorAvailable = remember(context) { DailyStepsNotification.hasStepSensor(context) }

    fun startCounting() {
        DailyStepsNotification.setEnabled(context, true)
        enabled = true
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCounting()
        else Toast.makeText(context, "걸음 수 알림 권한이 필요합니다.", Toast.LENGTH_SHORT).show()
    }
    val activityLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(context, "신체 활동 권한이 필요합니다.", Toast.LENGTH_SHORT).show()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else startCounting()
    }

    Column {
        SettingSwitchRow(
            icon = Icons.AutoMirrored.Filled.DirectionsWalk,
            title = "오늘 걸음 수 알림",
            subtitle = if (sensorAvailable) "휴대폰 센서로 측정한 오늘 걸음 수를 계속 표시"
                else "이 기기에는 걸음 수 센서가 없습니다",
            checked = enabled,
            onCheckedChange = { checked ->
                if (!checked) {
                    DailyStepsNotification.setEnabled(context, false)
                    enabled = false
                } else if (!sensorAvailable) {
                    Toast.makeText(context, "걸음 수 센서를 사용할 수 없습니다.", Toast.LENGTH_SHORT).show()
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else startCounting()
            }
        )
        Text(
            "측정을 켠 시점부터 휴대폰이 감지한 걸음만 셉니다. 이전 걸음과 워치 걸음은 포함되지 않습니다.",
            modifier = Modifier.padding(start = 40.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
