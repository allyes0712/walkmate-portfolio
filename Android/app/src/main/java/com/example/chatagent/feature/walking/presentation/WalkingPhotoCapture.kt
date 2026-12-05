package com.example.chatagent.feature.walking.presentation

import com.example.chatagent.platform.map.theme.MapPaletteExtractor

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import com.example.chatagent.designsystem.components.PhotoColorPickerDialog
import androidx.compose.material3.*
import androidx.core.content.FileProvider
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.feature.walking.domain.ActiveWalkPhoto
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.domain.DailyColorFind
import com.example.chatagent.feature.walking.domain.PhotoColorMatch
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal data class EyedropperWalkTarget(
    val savedPath: String,
    val capturePos: LatLng,
    val address: String,
    val themeMapJson: String?,
    val defaultHex: String?,
    val colorFindTargetHex: String?,
    val colorFindMatched: Boolean?
)

@Stable
internal class WalkingPhotoCaptureState {
    var eyedropperTarget by mutableStateOf<EyedropperWalkTarget?>(null)
        internal set

    var isSavingPhoto by mutableStateOf(false)
        internal set

    internal var launchCameraAction: () -> Unit = {}
    internal var launchGalleryAction: () -> Unit = {}

    fun launchCamera() {
        launchCameraAction()
    }

    fun launchGallery() {
        launchGalleryAction()
    }

    fun clearTarget() {
        eyedropperTarget = null
    }

    fun editActivePhoto(photo: ActiveWalkPhoto) {
        eyedropperTarget = EyedropperWalkTarget(
            savedPath = photo.imagePath,
            capturePos = photo.position,
            address = photo.address,
            themeMapJson = photo.themeMapJson,
            defaultHex = photo.accentColorHex,
            colorFindTargetHex = photo.colorFindTargetHex,
            colorFindMatched = photo.colorFindMatched
        )
    }
}

@Composable
internal fun rememberWalkingPhotoCaptureState(
    currentPosition: LatLng,
    checkpoint: suspend () -> Unit
): WalkingPhotoCaptureState {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val state = remember {
        WalkingPhotoCaptureState()
    }

    val latestPosition by rememberUpdatedState(currentPosition)

    var tempCameraUri by remember {
        mutableStateOf<Uri?>(null)
    }

    fun processAndSavePhotoRecord(
        imageUri: Uri,
        capturePos: LatLng
    ) {
        coroutineScope.launch {
            state.isSavingPhoto = true

            try {
                val savedPath =
                    MapPaletteExtractor.saveImageLocally(
                        context,
                        imageUri
                    ) ?: if (imageUri.scheme == "file") {
                        imageUri.path
                    } else {
                        null
                    }

                if (savedPath == null) {
                    Toast.makeText(
                        context,
                        "사진 저장에 실패했습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }

                val theme =
                    MapPaletteExtractor.extractMapTheme(
                        savedPath
                    )

                val targetHex = DailyColorFind.refresh(context).hex
                val matched = withContext(Dispatchers.IO) {
                    PhotoColorMatch.matches(savedPath, targetHex)
                }

                val address =
                    LocationCaptureHelper.getAddress(
                        context,
                        capturePos.latitude,
                        capturePos.longitude
                    )

                state.eyedropperTarget =
                    EyedropperWalkTarget(
                        savedPath = savedPath,
                        capturePos = capturePos,
                        address = address,
                        themeMapJson = theme?.mapStyleJson,
                        defaultHex = theme?.accentColorHex,
                        colorFindTargetHex = targetHex,
                        colorFindMatched = matched
                    )
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "사진 처리 중 오류가 발생했습니다: ${e.message}",
                    Toast.LENGTH_SHORT
                ).show()
            } finally {
                state.isSavingPhoto = false
            }
        }
    }

    val takePictureLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { success ->
            val uri = tempCameraUri

            if (success && uri != null) {
                processAndSavePhotoRecord(
                    uri,
                    latestPosition
                )
            }
        }

    val pickPhotoLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                processAndSavePhotoRecord(
                    uri,
                    latestPosition
                )
            }
        }

    fun openCamera() {
        try {
            val cacheDir =
                File(
                    context.cacheDir,
                    "images"
                ).apply {
                    if (!exists()) {
                        mkdirs()
                    }
                }

            val file =
                File(
                    cacheDir,
                    "walk_photo_${System.currentTimeMillis()}.jpg"
                )

            val uri =
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )

            tempCameraUri = uri
            coroutineScope.launch {
                checkpoint()
                takePictureLauncher.launch(uri)
            }
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "카메라를 실행할 수 없습니다: ${e.message}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val cameraPermissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->
            if (isGranted) {
                openCamera()
            } else {
                Toast.makeText(
                    context,
                    "카메라 권한이 필요합니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    state.launchCameraAction = {
        val hasCameraPermission =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED

        if (hasCameraPermission) {
            openCamera()
        } else {
            cameraPermissionLauncher.launch(
                Manifest.permission.CAMERA
            )
        }
    }

    state.launchGalleryAction = {
        pickPhotoLauncher.launch(
            PickVisualMediaRequest(
                ActivityResultContracts
                    .PickVisualMedia
                    .ImageOnly
            )
        )
    }

    return state
}

@Composable
internal fun WalkingPhotoColorDialog(
    photoCaptureState: WalkingPhotoCaptureState,
    activeWalkPhoto: ActiveWalkPhoto?,
    walkTracker: WalkTracker
) {
    val context = LocalContext.current
    val target = photoCaptureState.eyedropperTarget
        ?: return

    PhotoColorPickerDialog(
        photoPath = target.savedPath,
        initialColorHex = target.defaultHex,
        findColorName = target.colorFindTargetHex?.let(DailyColorFind::nameForHex),
        findColorHex = target.colorFindTargetHex,
        findColorMatched = target.colorFindMatched,
        onDismissRequest = {
            if (activeWalkPhoto?.imagePath != target.savedPath) {
                walkTracker.setActivePhoto(
                    ActiveWalkPhoto(
                        imagePath = target.savedPath,
                        position = target.capturePos,
                        address = target.address,
                        themeMapJson = target.themeMapJson,
                        accentColorHex = target.defaultHex,
                        colorFindTargetHex = target.colorFindTargetHex,
                        colorFindMatched = target.colorFindMatched
                    )
                )

                Toast.makeText(
                    context,
                    "기본 추천 대표색으로 사진이 등록되었습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }

            photoCaptureState.clearTarget()
        },
        onColorConfirmed = { chosenHex ->
            walkTracker.setActivePhoto(
                ActiveWalkPhoto(
                    imagePath = target.savedPath,
                    position = target.capturePos,
                    address = target.address,
                    themeMapJson = target.themeMapJson,
                    accentColorHex = chosenHex,
                    colorFindTargetHex = target.colorFindTargetHex,
                    colorFindMatched = target.colorFindMatched
                )
            )

            photoCaptureState.clearTarget()

            Toast.makeText(
                context,
                if (target.colorFindMatched == true)
                    "대표색($chosenHex)을 골랐어요. 오늘의 색 계열 찾기도 성공했어요!"
                else "대표색($chosenHex)이 설정되었습니다.",
                Toast.LENGTH_SHORT
            ).show()
        },
        onRemovePhoto = if (activeWalkPhoto != null) {
            {
            walkTracker.setActivePhoto(null)
            photoCaptureState.clearTarget()
            Toast.makeText(context, "산책 사진을 삭제했습니다.", Toast.LENGTH_SHORT).show()
            }
        } else null
    )
}
