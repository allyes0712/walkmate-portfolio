package com.example.chatagent.feature.history.presentation.map.components

import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.feature.history.presentation.map.util.getPrimaryClusterColor
import com.example.chatagent.feature.history.presentation.map.util.getRecordColor
import com.example.chatagent.feature.history.presentation.map.util.resolveMarkerColors
import com.example.chatagent.feature.history.presentation.map.components.HistoryMarkerPin
import com.example.chatagent.feature.history.presentation.map.components.LegacyHistoryMarkerPin

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatagent.designsystem.theme.UiCommonColors

/**
 * 지도 위에 표시되는 기록 포인트(마커) 아이콘:
 * - 단일 기록 / 단일 색상: 해당 기록의 고유 색상으로 포인트 칠하기
 * - 여러 기록에 서로 다른 색상이 존재: 그 색상들을 부드럽게 섞은 그라데이션 + 팔레트 믹스 아이콘 + 미니 컬러 도트들로 표현!
 * - 포인트 아래 지면: 기록 테마 색상으로 은은하고 감성적인 "색깔 그림자(Colored Ambient Shadow)" 렌더링!
 */
@Composable
fun LegacyHistoryMarkerPin(
    cluster: HistoryCluster,
    isSelected: Boolean = false
) {
    val themeColor = MaterialTheme.colorScheme.primary
    val records = cluster.records
    val colors = remember(records, themeColor) { records.map { getRecordColor(it, themeColor) } }
    val distinctColors = remember(colors) { colors.distinct() }
    val count = records.size

    val isMixedColors = distinctColors.size >= 2
    val primaryColor = distinctColors.firstOrNull() ?: themeColor

    // 사진이 있는 기록들 필터링 (사진이 있을 때만 사진 색상으로 색깔 그림자 렌더링!)
    val photoRecords = remember(records) { records.filter { it.photoPath != null } }
    val hasPhoto = photoRecords.isNotEmpty()
    val photoColors = remember(photoRecords, themeColor) { photoRecords.map { getRecordColor(it, themeColor) }.distinct() }
    val isMixedPhotoColors = photoColors.size >= 2
    val primaryPhotoColor = photoColors.firstOrNull() ?: primaryColor

    // 마커 배경 브러시: 단일 색상이면 단색, 여러 색상이면 섞은 그라데이션
    val backgroundBrush = remember(distinctColors) {
        if (isMixedColors) {
            Brush.linearGradient(
                colors = distinctColors,
                start = Offset(0f, 0f),
                end = Offset(140f, 100f)
            )
        } else {
            SolidColor(primaryColor)
        }
    }

    val isPlaying = records.any { it.isMediaPlaying }
    val hasMedia = records.any { it.hasRecordedMedia }

    val icon = when {
        isMixedColors -> Icons.Default.Palette
        isPlaying -> Icons.Default.MusicNote
        hasMedia -> Icons.Default.MusicNote
        hasPhoto -> Icons.Default.PhotoCamera
        else -> Icons.Default.LocationOn
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (isSelected) Modifier.graphicsLayer { scaleX = 1.20f; scaleY = 1.20f } else Modifier
    ) {
        // [1] 마커 핀 상단 캡슐 (본체)
        Box(
            modifier = Modifier
                .shadow(
                    elevation = 6.dp,
                    shape = RoundedCornerShape(18.dp),
                    spotColor = if (hasPhoto) {
                        if (isMixedPhotoColors) photoColors.first().copy(alpha = 0.5f) else primaryPhotoColor.copy(alpha = 0.5f)
                    } else {
                        Color.Black.copy(alpha = 0.35f)
                    },
                    ambientColor = if (hasPhoto) {
                        if (isMixedPhotoColors) photoColors.last().copy(alpha = 0.35f) else primaryPhotoColor.copy(alpha = 0.35f)
                    } else {
                        Color.Black.copy(alpha = 0.25f)
                    }
                )
                .clip(RoundedCornerShape(18.dp))
                .background(backgroundBrush)
                .border(2.dp, Color.White, RoundedCornerShape(18.dp))
                .padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )

                // 여러 기록의 색상이 섞였음을 한눈에 알 수 있는 미니 컬러 도트 스택
                if (isMixedColors) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy((-3).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        distinctColors.take(3).forEach { dotColor ->
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                                    .border(1.dp, Color.White, CircleShape)
                            )
                        }
                    }
                }

                if (count >= 2) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
            }
        }

        // [2] 핀 아래 뾰족한 역삼각형 포인터 (지면 앵커 팁)
        Canvas(
            modifier = Modifier
                .size(width = 10.dp, height = 5.dp)
                .offset(y = (-1).dp)
        ) {
            val trianglePath = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(
                path = trianglePath,
                color = if (isMixedColors) distinctColors.last() else primaryColor
            )
        }

        // [3] 지면 그림자 영역 (사진이 있을 때만 넓고 영롱한 무경계 색깔 그림자 렌더링!)
        Box(
            modifier = Modifier
                .size(width = 88.dp, height = 32.dp)
                .offset(y = (-4).dp),
            contentAlignment = Alignment.Center
        ) {
            if (hasPhoto) {
                // 사진이 있는 경우: 넓은 면적으로 은은하게 퍼지는 무경계 타원 래디얼 소프트 컬러 글로우
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerOffset = Offset(size.width / 2f, size.height / 2f)
                    // 타원 비율로 변환하기 위해 y축 스케일을 0.35f로 압축
                    scale(scaleX = 1f, scaleY = 0.35f, pivot = centerOffset) {
                        if (isMixedPhotoColors) {
                            // 여러 사진 색상일 때: 각 색상별로 넓게 분산된 무경계 래디얼 원형들이 겹쳐 풍성한 오로라 형성
                            val totalColors = photoColors.size
                            val mainRadius = size.width / 2f
                            val subRadius = mainRadius * 0.82f
                            val offsetDist = mainRadius * 0.28f

                            photoColors.forEachIndexed { index, col ->
                                val angle = (2.0 * Math.PI * index / totalColors) - (Math.PI / 2.0)
                                val cx = centerOffset.x + (Math.cos(angle) * offsetDist).toFloat()
                                val cy = centerOffset.y + (Math.sin(angle) * offsetDist).toFloat()
                                val cOffset = Offset(cx, cy)

                                val brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to col.copy(alpha = 0.46f),
                                        0.24f to col.copy(alpha = 0.32f),
                                        0.50f to col.copy(alpha = 0.16f),
                                        0.75f to col.copy(alpha = 0.05f),
                                        0.90f to col.copy(alpha = 0.015f),
                                        1.0f to Color.Transparent
                                    ),
                                    center = cOffset,
                                    radius = subRadius
                                )
                                drawCircle(
                                    brush = brush,
                                    radius = subRadius,
                                    center = cOffset
                                )
                            }
                        } else {
                            // 단일 사진 색상일 때: 중심에서 외곽 R(44dp)까지 넓고 부드럽게 감쇠하는 무경계 타원 래디얼 그림자
                            val radius = size.width / 2f
                            val radialBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to primaryPhotoColor.copy(alpha = 0.52f),
                                    0.22f to primaryPhotoColor.copy(alpha = 0.36f),
                                    0.48f to primaryPhotoColor.copy(alpha = 0.18f),
                                    0.72f to primaryPhotoColor.copy(alpha = 0.06f),
                                    0.88f to primaryPhotoColor.copy(alpha = 0.015f),
                                    1.0f to Color.Transparent
                                ),
                                center = centerOffset,
                                radius = radius
                            )
                            drawCircle(
                                brush = radialBrush,
                                radius = radius,
                                center = centerOffset
                            )
                        }

                        // 지면 밀착 중심부 소프트 블랙 접촉 코어 (초소형 무경계)
                        val coreRadius = (size.width / 2f) * 0.22f
                        val coreBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.24f),
                                0.45f to Color.Black.copy(alpha = 0.08f),
                                1.0f to Color.Transparent
                            ),
                            center = centerOffset,
                            radius = coreRadius
                        )
                        drawCircle(
                            brush = coreBrush,
                            radius = coreRadius,
                            center = centerOffset
                        )
                    }
                }
            } else {
                // 사진이 없을 때: 색깔 그림자가 없음! (지면과 팁의 가벼운 접촉 코어만 미니멀하게 표현)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerOffset = Offset(size.width / 2f, size.height / 2f)
                    scale(scaleX = 1f, scaleY = 0.35f, pivot = centerOffset) {
                        val radius = (size.width / 2f) * 0.24f
                        val radialBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.18f),
                                0.50f to Color.Black.copy(alpha = 0.05f),
                                1.0f to Color.Transparent
                            ),
                            center = centerOffset,
                            radius = radius
                        )
                        drawCircle(
                            brush = radialBrush,
                            radius = radius,
                            center = centerOffset
                        )
                    }
                }
            }
        }
    }
}

/**
 * 에셋(pointMarker.png, shadow.png) 기반의 커스텀 History 핀 마커.
 *
 * 수정:
 * - 마커 UI만 이 파일에 유지
 * - 색상 계산 로직은 HistoryMarkerColorUtils.kt로 분리
 * - bitmap 로딩 실패 시 LegacyHistoryMarkerPin으로 fallback
 */
@Composable
fun HistoryMarkerPin(
    cluster: HistoryCluster,
    scale: Float = 1.0f,
    isSelected: Boolean = false
) {
    val context = LocalContext.current

    val markerBitmap = remember(context) {
        try {
            context.assets
                .open("icons/pointMarker.png")
                .use(BitmapFactory::decodeStream)
                ?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    val shadowBitmap = remember(context) {
        try {
            context.assets
                .open("icons/shadow.png")
                .use(BitmapFactory::decodeStream)
                ?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    val themeColor = MaterialTheme.colorScheme.primary
    val records = cluster.records
    val isMultiRecord = records.size > 1

    val primaryColor = remember(records, themeColor) {
        getPrimaryClusterColor(records, themeColor)
    }

    val gradientColors = remember(records, themeColor) {
        resolveMarkerColors(records, themeColor)
    }

    val textColor = remember(primaryColor) {
        val luminance =
            0.299f * primaryColor.red +
                0.587f * primaryColor.green +
                0.114f * primaryColor.blue

        if (luminance > 0.65f) {
            com.example.chatagent.designsystem.theme.UiCommonColors.MarkerDarkText
        } else {
            primaryColor
        }
    }

    if (markerBitmap == null) {
        // 수정: 에셋 로딩 실패 시 기존 Compose 마커로 안전하게 fallback
        LegacyHistoryMarkerPin(
            cluster = cluster,
            isSelected = isSelected
        )
        return
    }

    val effectiveScale =
        if (isSelected) scale * 1.22f else scale

    Box(
        modifier = Modifier.size(
            width = 52.dp * effectiveScale,
            height = 62.dp * effectiveScale
        ),
        contentAlignment = Alignment.TopCenter
    ) {
        if (shadowBitmap != null) {
            Image(
                bitmap = shadowBitmap,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 42.dp * effectiveScale)
                    .size(
                        width = 44.dp * effectiveScale,
                        height = 16.dp * effectiveScale
                    )
            )
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 1.dp * effectiveScale)
                    .size(46.dp * effectiveScale)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.55f),
                                primaryColor.copy(alpha = 0.22f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }

        if (isMultiRecord) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(
                        width = 46.dp * effectiveScale,
                        height = 57.5.dp * effectiveScale
                    )
                    .graphicsLayer(
                        compositingStrategy = CompositingStrategy.Offscreen
                    )
                    .drawWithContent {
                        drawContent()

                        drawRect(
                            brush = Brush.linearGradient(
                                colors = gradientColors,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height)
                            ),
                            blendMode = BlendMode.Modulate
                        )
                    }
            ) {
                Image(
                    bitmap = markerBitmap,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize()
                )
            }
        } else {
            Image(
                bitmap = markerBitmap,
                contentDescription = null,
                colorFilter = ColorFilter.tint(
                    primaryColor,
                    BlendMode.Modulate
                ),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(
                        width = 46.dp * effectiveScale,
                        height = 57.5.dp * effectiveScale
                    )
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 13.5.dp * effectiveScale)
                .size(19.dp * effectiveScale)
                .background(
                    Color.White,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isMultiRecord) {
                val baseFontSize = when {
                    cluster.records.size >= 100 -> 8.sp
                    cluster.records.size >= 10 -> 9.5.sp
                    else -> 11.sp
                }

                Text(
                    text = cluster.records.size.toString(),
                    color = textColor,
                    fontSize = (
                        baseFontSize.value *
                            effectiveScale.coerceAtLeast(0.60f)
                        ).sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
