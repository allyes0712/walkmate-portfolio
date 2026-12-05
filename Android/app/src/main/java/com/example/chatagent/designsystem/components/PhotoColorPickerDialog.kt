package com.example.chatagent.designsystem.components

import com.example.chatagent.platform.map.theme.MapPaletteExtractor
import com.example.chatagent.platform.map.theme.PaletteOption

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 사진에서 스포이트(Eyedropper)로 색상을 직접 터치/드래그하여 선택하거나,
 * 자동 추출된 추천 팔레트 후보 중에서 고를 수 있는 풀스크린 모달 다이얼로그입니다.
 */
@Composable
fun PhotoColorPickerDialog(
    photoPath: String,
    initialColorHex: String? = null,
    findColorName: String? = null,
    findColorHex: String? = null,
    findColorMatched: Boolean? = null,
    onDismissRequest: () -> Unit,
    onColorConfirmed: (selectedHex: String) -> Unit,
    onRemovePhoto: (() -> Unit)? = null
) {
    var showRemoveConfirmation by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var paletteOptions by remember { mutableStateOf<List<PaletteOption>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    // 비트맵 및 추천 팔레트 비동기 로딩
    LaunchedEffect(photoPath) {
        isLoading = true
        withContext(Dispatchers.IO) {
            val file = File(photoPath)
            if (file.exists()) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(photoPath, opts)
                var sample = 1
                val maxDim = Math.max(opts.outWidth, opts.outHeight)
                while (maxDim / sample > 1200) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeFile(photoPath, decodeOpts)
                if (decoded != null) {
                    val orientation = MapPaletteExtractor.getExifOrientation(photoPath)
                    bitmap = MapPaletteExtractor.rotateBitmapByExif(decoded, orientation)
                }
            }
        }
        paletteOptions = MapPaletteExtractor.extractPaletteOptions(photoPath)
        isLoading = false
    }

    // 기본 추천 색상 (초기값 없으면 추출된 1순위 추천색)
    val defaultRecommendationHex = remember(paletteOptions, initialColorHex) {
        initialColorHex ?: paletteOptions.firstOrNull()?.hex ?: "#79ae6f"
    }

    // 현재 선택된 색상 헥스코드
    var selectedHex by remember(defaultRecommendationHex) {
        mutableStateOf(defaultRecommendationHex)
    }

    // 지도 가독성 보정 활성화 여부 (사용자가 선택한 원본 픽셀 그대로를 반영하기 위해 기본값 false)
    var isMapOptimized by remember { mutableStateOf(false) }

    // 마지막 터치 시 원본 픽셀 색상 (보정 토글 시 즉시 재계산 목적)
    var lastRawPixelColorInt by remember { mutableStateOf<Int?>(null) }

    // 스포이트 터치 위치 및 활성화 여부
    var touchPosition by remember { mutableStateOf<Offset?>(null) }
    var isTouching by remember { mutableStateOf(false) }

    // 이미지 컨테이너 크기 (픽셀 변환용)
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    // 픽셀 좌표로부터 색상 업데이트
    fun updateColorFromTouch(touchOffset: Offset) {
        val bmp = bitmap ?: return
        if (containerSize.width <= 0 || containerSize.height <= 0) return

        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()

        val aspectContainer = cw / ch
        val aspectBmp = bw / bh

        val displayedW: Float
        val displayedH: Float
        val drawOffsetX: Float
        val drawOffsetY: Float

        if (aspectBmp > aspectContainer) {
            displayedW = cw
            displayedH = cw / aspectBmp
            drawOffsetX = 0f
            drawOffsetY = (ch - displayedH) / 2f
        } else {
            displayedH = ch
            displayedW = ch * aspectBmp
            drawOffsetX = (cw - displayedW) / 2f
            drawOffsetY = 0f
        }

        val clampedX = touchOffset.x.coerceIn(drawOffsetX, drawOffsetX + displayedW)
        val clampedY = touchOffset.y.coerceIn(drawOffsetY, drawOffsetY + displayedH)

        val normX = if (displayedW > 0) (clampedX - drawOffsetX) / displayedW else 0f
        val normY = if (displayedH > 0) (clampedY - drawOffsetY) / displayedH else 0f

        val px = (normX * (bmp.width - 1)).toInt().coerceIn(0, bmp.width - 1)
        val py = (normY * (bmp.height - 1)).toInt().coerceIn(0, bmp.height - 1)

        try {
            // 5x5 영역 평균 샘플링으로 카메라 센서 노이즈 및 JPEG 압축 아티팩트 제거
            val pixelInt = MapPaletteExtractor.sampleAverageColor(bmp, px, py, radius = 2)
            lastRawPixelColorInt = pixelInt
            selectedHex = if (isMapOptimized) {
                MapPaletteExtractor.adjustHslHex(pixelInt, targetSaturation = 0.75f, targetLightness = 0.48f)
            } else {
                String.format("#%06X", 0xFFFFFF and pixelInt).lowercase()
            }
        } catch (_: Exception) {}
    }

    // 보정 옵션 변경 시 현재 선택 색상 재계산
    LaunchedEffect(isMapOptimized) {
        lastRawPixelColorInt?.let { raw ->
            selectedHex = if (isMapOptimized) {
                MapPaletteExtractor.adjustHslHex(raw, targetSaturation = 0.75f, targetLightness = 0.48f)
            } else {
                String.format("#%06X", 0xFFFFFF and raw).lowercase()
            }
        }
    }

    val selectedComposeColor = remember(selectedHex) {
        runCatching {
            val clean = if (selectedHex.startsWith("#")) selectedHex else "#$selectedHex"
            Color(android.graphics.Color.parseColor(clean))
        }.getOrDefault(com.example.chatagent.designsystem.theme.UiCommonColors.DefaultHistoryPoint)
    }

    val density = LocalDensity.current

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.90f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // 1. 헤더: 아이콘 + 타이틀 + 닫기 버튼
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(selectedComposeColor.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Colorize,
                            contentDescription = null,
                            tint = selectedComposeColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "스포이트 대표색 선택",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "사진을 터치하거나 추천색을 골라보세요",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismissRequest) {
                        Icon(Icons.Default.Close, contentDescription = "닫기")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (findColorName != null && findColorHex != null) {
                    Surface(
                        color = Color(android.graphics.Color.parseColor(findColorHex)).copy(alpha = 0.15f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when (findColorMatched) {
                                true -> "찾았어요! 사진에 오늘의 색 ${findColorName} 계열이 있어요. 대표색은 원하는 색으로 골라도 성공이에요."
                                false -> "오늘의 색 ${findColorName} 계열을 사진에서 아직 찾지 못했어요."
                                null -> "오늘의 색 판정 결과를 확인할 수 없어요. 대표색은 자유롭게 고를 수 있어요."
                            },
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // 2. 인터랙티브 사진 캔버스 (스포이트 터치 & 드래그 영역)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.88f))
                        .onGloballyPositioned { coordinates ->
                            containerSize = coordinates.size
                        }
                        .pointerInput(bitmap) {
                            detectTapGestures(
                                onPress = { offset ->
                                    touchPosition = offset
                                    isTouching = true
                                    updateColorFromTouch(offset)
                                    tryAwaitRelease()
                                    isTouching = false
                                }
                            )
                        }
                        .pointerInput(bitmap) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    touchPosition = offset
                                    isTouching = true
                                    updateColorFromTouch(offset)
                                },
                                onDragEnd = {
                                    isTouching = false
                                },
                                onDragCancel = {
                                    isTouching = false
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    touchPosition = change.position
                                    updateColorFromTouch(change.position)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = "스포이트 사진",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (isLoading) {
                        CircularProgressIndicator(color = Color.White)
                    }

                    // 스포이트 돋보기(Loupe) 인디케이터
                    touchPosition?.let { pos ->
                        val loupeOffsetDp = with(density) {
                            val offsetY = if (pos.y > 100f) pos.y - 70.dp.toPx() else pos.y + 70.dp.toPx()
                            Offset(pos.x, offsetY)
                        }

                        // 터치 포인트 십자선
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = Color.White,
                                radius = 6.dp.toPx(),
                                center = pos
                            )
                            drawCircle(
                                color = Color.Black,
                                radius = 4.dp.toPx(),
                                center = pos
                            )
                        }

                        // 떠 있는 스포이트 원형 돋보기
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = with(density) { (loupeOffsetDp.x - 24.dp.toPx()).toDp() },
                                    y = with(density) { (loupeOffsetDp.y - 24.dp.toPx()).toDp() }
                                )
                                .size(48.dp)
                                .shadow(8.dp, CircleShape)
                                .background(selectedComposeColor, CircleShape)
                                .border(3.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Colorize,
                                contentDescription = null,
                                tint = if (selectedComposeColor.red * 0.3 + selectedComposeColor.green * 0.59 + selectedComposeColor.blue * 0.11 > 0.6) Color.Black else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // 안내 뱃지
                    if (touchPosition == null && !isLoading) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = "사진을 터치하거나 드래그하여 색상을 골라보세요",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 3. 현재 선택 색상 미리보기 & 가독성 보정 토글
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 컬러 스와치
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .shadow(2.dp, CircleShape)
                                .background(selectedComposeColor, CircleShape)
                                .border(2.dp, Color.White, CircleShape)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isMapOptimized) "선택된 대표색 (지도 최적화)" else "선택된 대표색 (원본 색상)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = selectedHex.uppercase(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 지도 가독성 최적화 토글 칩
                        FilterChip(
                            selected = isMapOptimized,
                            onClick = { isMapOptimized = !isMapOptimized },
                            label = {
                                Text(
                                    text = if (isMapOptimized) "지도 최적화 On" else "원본 픽셀 (정확도)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = if (isMapOptimized) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. 추천 색상 팔레트 목록 (가로 스크롤)
                if (paletteOptions.isNotEmpty()) {
                    Text(
                        text = "추천 색상 팔레트",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        paletteOptions.forEach { opt ->
                            val isSelected = selectedHex.equals(opt.hex, ignoreCase = true)
                            val chipColor = Color(opt.colorInt)

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) chipColor.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, chipColor) else null,
                                modifier = Modifier.clickable {
                                    lastRawPixelColorInt = opt.colorInt
                                    selectedHex = if (isMapOptimized) {
                                        MapPaletteExtractor.adjustHslHex(opt.colorInt, targetSaturation = 0.75f, targetLightness = 0.48f)
                                    } else {
                                        opt.hex
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .background(chipColor, CircleShape)
                                            .border(1.dp, Color.White, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = opt.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 5. 사진 관리와 색상 편집 액션
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selectedHex = defaultRecommendationHex
                            lastRawPixelColorInt = null
                            touchPosition = null
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("초기화", style = MaterialTheme.typography.labelMedium)
                    }

                    if (onRemovePhoto != null) {
                        TextButton(onClick = { showRemoveConfirmation = true }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("사진 제거", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    OutlinedButton(
                        onClick = onDismissRequest,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("취소")
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = { onColorConfirmed(selectedHex) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = selectedComposeColor)
                    ) {
                        Text(
                            text = "이 색상으로 적용",
                            color = if (selectedComposeColor.red * 0.3 + selectedComposeColor.green * 0.59 + selectedComposeColor.blue * 0.11 > 0.6) Color.Black else Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showRemoveConfirmation && onRemovePhoto != null) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirmation = false },
            title = { Text("사진 제거") },
            text = { Text("현재 산책에 등록된 사진을 제거할까요?") },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveConfirmation = false
                        onRemovePhoto()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("제거") }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirmation = false }) { Text("취소") }
            }
        )
    }
}
