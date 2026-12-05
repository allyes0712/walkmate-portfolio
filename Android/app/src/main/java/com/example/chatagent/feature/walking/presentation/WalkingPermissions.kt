package com.example.chatagent.feature.walking.presentation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.chatagent.feature.walking.data.WalkTracker
import kotlinx.coroutines.launch

@Composable
internal fun WalkingPermissionEffect(
    walkTracker: WalkTracker
) {
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted =
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true

        val coarseGranted =
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (fineGranted || coarseGranted) {
            walkTracker.startListeningLocation()
        }
    }

    LaunchedEffect(Unit) {
        val permissionsToRequest = mutableListOf<String>()

        val fineGranted =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        val coarseGranted =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            permissionsToRequest += Manifest.permission.ACCESS_FINE_LOCATION
            permissionsToRequest += Manifest.permission.ACCESS_COARSE_LOCATION
        }

        if (android.os.Build.VERSION.SDK_INT
            >= android.os.Build.VERSION_CODES.TIRAMISU
        ) {
            val notificationGranted =
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

            if (!notificationGranted) {
                permissionsToRequest += Manifest.permission.POST_NOTIFICATIONS
            }
        }

        if (fineGranted || coarseGranted) {
            walkTracker.startListeningLocation()
        }

        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(
                permissionsToRequest.toTypedArray()
            )
        }
    }

    DisposableEffect(walkTracker) {
        onDispose {
            // 수정: 화면 lifecycle 관련 권한/위치 처리를 WalkingScreen에서 분리
            walkTracker.stopListeningLocation()
        }
    }
}
