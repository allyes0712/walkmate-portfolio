package com.example.chatagent.feature.walking.presentation.overlay

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.chatagent.feature.walking.application.WalkPhotoProcessor
import com.example.chatagent.feature.walking.data.WalkTracker
import com.google.android.gms.maps.model.LatLng
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class WalkOverlayPhotoActions(
    val isSavingPhoto: Boolean,
    val takePhoto: () -> Unit,
    val pickPhoto: () -> Unit
)

/** Launchers and pending camera URI live as long as the global overlay, even while its panel is closed. */
@Composable
internal fun rememberWalkOverlayPhotoActions(
    walkTracker: WalkTracker,
    currentPosition: LatLng,
    coroutineScope: CoroutineScope
): WalkOverlayPhotoActions {
    val context = LocalContext.current
    val latestPosition by rememberUpdatedState(currentPosition)
    var isSavingPhoto by remember { mutableStateOf(false) }
    var tempCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun savePhoto(uri: Uri) {
        coroutineScope.launch {
            isSavingPhoto = true
            val photo = WalkPhotoProcessor.process(context, uri, latestPosition)
            if (photo != null) {
                walkTracker.setActivePhoto(photo)
                Toast.makeText(
                    context,
                    when (photo.colorFindMatched) {
                        true -> "오늘의 색 계열을 찾았어요!"
                        false -> "사진은 등록됐지만 오늘의 색 계열은 감지되지 않았어요."
                        null -> "사진은 등록됐지만 오늘의 색은 판정하지 못했어요."
                    },
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(context, "사진 저장에 실패했습니다.", Toast.LENGTH_SHORT).show()
            }
            isSavingPhoto = false
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = tempCameraUri
        if (success && uri != null) savePhoto(uri)
    }
    val pickPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) savePhoto(uri)
    }

    fun openCamera() {
        try {
            val cacheDir = File(context.cacheDir, "images").apply { if (!exists()) mkdirs() }
            val file = File(cacheDir, "walk_photo_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            tempCameraUri = uri
            coroutineScope.launch {
                walkTracker.checkpointNow()
                takePictureLauncher.launch(uri)
            }
        } catch (e: Exception) {
            Toast.makeText(context, "카메라를 실행할 수 없습니다: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            openCamera()
        } else {
            Toast.makeText(context, "카메라 권한이 필요합니다.", Toast.LENGTH_SHORT).show()
        }
    }

    return WalkOverlayPhotoActions(
        isSavingPhoto = isSavingPhoto,
        takePhoto = {
            val hasPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) openCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        },
        pickPhoto = {
            pickPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    )
}
