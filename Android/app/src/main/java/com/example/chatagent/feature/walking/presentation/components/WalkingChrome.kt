package com.example.chatagent.feature.walking.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.chatagent.platform.weather.WeatherInfo
import com.example.chatagent.feature.walking.domain.ActiveWalkPhoto
import com.example.chatagent.feature.walking.domain.DailyFindColor
import com.example.chatagent.designsystem.theme.StatusColors
import com.example.chatagent.designsystem.theme.Surface
import java.io.File
import java.util.Locale
import androidx.compose.material.icons.automirrored.filled.ArrowBack

@Composable
internal fun BoxScope.WalkingMapControls(
    showPhotoActions: Boolean,
    showNavigationControls: Boolean,
    isTrackingActive: Boolean,
    activeWalkPhoto: ActiveWalkPhoto?,
    hasMemo: Boolean,
    findColor: DailyFindColor?,
    onCapturePhoto: () -> Unit,
    onOpenPhoto: () -> Unit,
    onAddMemo: () -> Unit,
    onRecenter: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    if (showNavigationControls) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
                .zIndex(3f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                modifier = Modifier.size(48.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRecenter()
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.secondary,
                shape = CircleShape
            ) { Icon(Icons.Default.LocationOn, contentDescription = "내 위치로 이동") }

            SmallFloatingActionButton(
                modifier = Modifier.size(48.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onZoomIn()
                },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.secondary,
                shape = CircleShape
            ) { Icon(Icons.Default.Add, contentDescription = "확대") }

            SmallFloatingActionButton(
                modifier = Modifier.size(48.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onZoomOut()
                },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.secondary,
                shape = CircleShape
            ) { Icon(Icons.Default.Remove, contentDescription = "축소") }
        }
    }

    if (showPhotoActions && isTrackingActive) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 20.dp)
                .zIndex(12f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallFloatingActionButton(
                modifier = Modifier.size(48.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCapturePhoto()
                },
                containerColor = findColor?.composeColor ?: StatusColors.WarningAmber,
                contentColor = Color.White,
                shape = CircleShape
            ) { Icon(Icons.Default.PhotoCamera, contentDescription = findColor?.let { "${it.name} 찾기: 사진 촬영" } ?: "산책 중 사진 촬영") }

            if (activeWalkPhoto != null) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenPhoto()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .border(2.dp, Color.White, RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 6.dp
                ) {
                    AsyncImage(
                        model = File(activeWalkPhoto.imagePath),
                        contentDescription = "촬영한 산책 사진 미리보기",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            SmallFloatingActionButton(
                modifier = Modifier.size(48.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAddMemo()
                },
                containerColor = if (hasMemo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (hasMemo) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.secondary,
                shape = CircleShape
            ) { Icon(Icons.Default.EditNote, contentDescription = "산책 메모 ${if (hasMemo) "편집" else "추가"}") }
        }
    }
}

@Composable
internal fun BoxScope.WalkingViewModeToggle(
    isRouteOnlyView: Boolean,
    onToggleView: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleView()
        },
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 16.dp, bottom = 20.dp)
            .zIndex(12f),
        shape = RoundedCornerShape(18.dp),
        color = if (isRouteOnlyView) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface,
        contentColor = if (isRouteOnlyView) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.secondary,
        border = if (isRouteOnlyView) null else BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        shadowElevation = 5.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isRouteOnlyView) Icons.Default.Palette else Icons.Default.Map,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = if (isRouteOnlyView) "나의 길" else "일반 지도",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun BoxScope.WalkingHeader(
    displayToday: String,
    showBackButton: Boolean,
    onBack: () -> Unit,
    isRouteOnlyView: Boolean,
    isTrackingActive: Boolean,
    hasPastWalkRecords: Boolean,
    hasHistoryMapPoints: Boolean,
    weather: WeatherInfo?,
    isWeatherLoading: Boolean,
    onRefreshWeather: () -> Unit,
    onToggleView: () -> Unit,
    customHeader:
        (@Composable BoxScope.(
            isRouteOnlyView: Boolean,
            onToggleView: () -> Unit
        ) -> Unit)?
) {
    if (customHeader != null) {
        customHeader(
            isRouteOnlyView,
            onToggleView
        )
        return
    }

    val haptic =
        LocalHapticFeedback.current

    val isTerritoryView =
        !isRouteOnlyView

    Column(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(
                horizontal = 20.dp,
                vertical = 16.dp
            )
            .zIndex(2f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 115.dp),
            horizontalArrangement =
                Arrangement.SpaceBetween,
            verticalAlignment =
                Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment =
                    Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {
                if (showBackButton) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(
                                HapticFeedbackType
                                    .TextHandleMove
                            )
                            onBack()
                        },
                        shape = CircleShape,
                        color =
                            MaterialTheme
                                .colorScheme
                                .surface
                                .copy(alpha = 0.95f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme
                                .colorScheme
                                .outlineVariant
                                .copy(alpha = 0.5f)
                        ),
                        shadowElevation = 3.dp
                    ) {
                        Box(
                            modifier =
                                Modifier.size(38.dp),
                            contentAlignment =
                                Alignment.Center
                        ) {
                            Icon(
                                imageVector =
                                    Icons
                                        .AutoMirrored
                                        .Filled
                                        .ArrowBack,
                                contentDescription =
                                    "뒤로가기",
                                tint =
                                    MaterialTheme
                                        .colorScheme
                                        .primary,
                                modifier =
                                    Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = displayToday,
                        style =
                            MaterialTheme
                                .typography
                                .titleMedium,
                        fontWeight =
                            FontWeight.Bold,
                        color =
                            MaterialTheme
                                .colorScheme
                                .primary
                    )

                    Spacer(
                        modifier =
                            Modifier.height(2.dp)
                    )

                    HomeWeatherBadge(
                        weather = weather,
                        isLoading =
                            isWeatherLoading,
                        onRefresh =
                            onRefreshWeather
                    )
                }
            }

        }

        if (isRouteOnlyView
            && !isTrackingActive
        ) {
            Spacer(
                modifier = Modifier.height(6.dp)
            )

            Surface(
                shape =
                    RoundedCornerShape(12.dp),
                color =
                    MaterialTheme
                        .colorScheme
                        .surface
                        .copy(alpha = 0.95f),
                border =
                    BorderStroke(
                        1.dp,
                        MaterialTheme
                            .colorScheme
                            .outlineVariant
                    ),
                modifier =
                    Modifier.align(
                        Alignment.CenterHorizontally
                    )
            ) {
                Text(
                    text =
                        if (!hasPastWalkRecords) {
                            "발자국을 남기면 이곳에 나만의 길이 그려져요"
                        } else {
                            "자주 걸을수록 오솔길에서 큰 대로로 넓어져요 (5단계)"
                        },
                    style =
                        MaterialTheme
                            .typography
                            .labelSmall,
                    color =
                        MaterialTheme
                            .colorScheme
                            .onSurface,
                    modifier =
                        Modifier.padding(
                            horizontal = 12.dp,
                            vertical = 4.dp
                        )
                )
            }
        }

        if (isTerritoryView
            && !hasHistoryMapPoints
        ) {
            Spacer(
                modifier =
                    Modifier.height(6.dp)
            )

            Surface(
                shape =
                    RoundedCornerShape(12.dp),
                color =
                    MaterialTheme
                        .colorScheme
                        .primaryContainer
                        .copy(alpha = 0.92f),
                modifier =
                    Modifier.align(
                        Alignment.CenterHorizontally
                    )
            ) {
                Text(
                    text =
                        "색 테마가 있는 History를 만들면 영역이 물들어요",
                    style =
                        MaterialTheme
                            .typography
                            .labelSmall,
                    color =
                        MaterialTheme
                            .colorScheme
                            .onPrimaryContainer,
                    modifier =
                        Modifier.padding(
                            horizontal = 12.dp,
                            vertical = 4.dp
                        )
                )
            }
        }
    }
}

/**
 * 홈 화면 상단 날짜 아래에 표시되는 실시간 날씨 정보 뱃지 UI
 */
@Composable
internal fun HomeWeatherBadge(
    weather: WeatherInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRefresh()
        },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        shadowElevation = 3.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            if (isLoading && weather == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "날씨 불러오는 중...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (weather != null) {
                Text(
                    text = "${weather.condition} ${String.format(Locale.US, "%.1f°C", weather.temperature)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (weather.humidity != null) {
                    Text(
                        text = "• ${weather.humidity.roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (weather.stationName.isNotBlank()) {
                    Text(
                        text = "(${weather.stationName})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
                if (isLoading) {
                    Spacer(modifier = Modifier.width(2.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        strokeWidth = 1.5.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            } else {
                Text(
                    text = "",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = "날씨 확인하기",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}
