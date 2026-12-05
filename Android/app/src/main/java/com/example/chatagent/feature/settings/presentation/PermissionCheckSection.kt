package com.example.chatagent.feature.settings.presentation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.chatagent.capability.music.service.MediaNotificationListener
import com.example.chatagent.designsystem.components.AppCardDefaults

private data class RuntimePermissionItem(
    val title: String,
    val description: String,
    val permissions: List<String>
)

@Composable
internal fun PermissionCheckSection() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var revision by remember { mutableIntStateOf(0) }
    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { revision++ }
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { revision++ }

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    fun openSettings(intent: Intent) {
        try {
            settingsLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "권한 설정을 열 수 없습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    val runtimeItems = buildList {
        add(RuntimePermissionItem("위치", "산책 경로와 주변 날씨", listOf(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
        )))
        add(RuntimePermissionItem("카메라", "산책 사진과 색 찾기", listOf(Manifest.permission.CAMERA)))
        add(RuntimePermissionItem("마이크", "음악 분석", listOf(Manifest.permission.RECORD_AUDIO)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(RuntimePermissionItem("신체 활동", "산책 중 휴대폰 걸음 센서", listOf(Manifest.permission.ACTIVITY_RECOGNITION)))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(RuntimePermissionItem("알림", "산책 진행과 오늘 걸음 수 알림", listOf(Manifest.permission.POST_NOTIFICATIONS)))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "권한 점검",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppCardDefaults.Shape,
            color = AppCardDefaults.color(),
            border = AppCardDefaults.border(),
            tonalElevation = 0.dp,
            shadowElevation = AppCardDefaults.Elevation
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    "기능별 권한을 확인하고 필요한 항목을 허용하세요.",
                    modifier = Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                runtimeItems.forEach { item ->
                    val granted = item.permissions.any {
                        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                    }
                    PermissionStatusRow(item.title, item.description, granted) {
                        runtimeLauncher.launch(item.permissions.toTypedArray())
                    }
                    HorizontalDivider(color = AppCardDefaults.color(inset = true))
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PermissionStatusRow(
                        "다른 앱 위에 표시",
                        "산책 중 플로팅 화면",
                        Settings.canDrawOverlays(context)
                    ) {
                        openSettings(Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ))
                    }
                    HorizontalDivider(color = AppCardDefaults.color(inset = true))
                }
                PermissionStatusRow(
                    "음악 알림 접근",
                    "산책 중 재생 음악 정보",
                    MediaNotificationListener.isNotificationAccessGranted(context)
                ) {
                    openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                TextButton(onClick = {
                    openSettings(Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    ))
                }) { Text("앱 권한 설정 열기") }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    description: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (granted) {
                Text("허용됨", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (!granted) {
            OutlinedButton(onClick = onRequest) {
                Text("허용")
            }
        }
    }
}
