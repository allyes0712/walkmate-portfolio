package com.example.chatagent.feature.walking.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.walking.domain.DailyFindColor

@Composable
internal fun ActiveWalkSideControls(
    hasPhoto: Boolean,
    isSavingPhoto: Boolean,
    findColor: DailyFindColor?,
    onTakePhoto: () -> Unit,
    onAddOrEditPhoto: () -> Unit,
    onRecenter: () -> Unit,
    onStopWalk: () -> Unit,
    onFindRoute: () -> Unit,
    guideButtonStops: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WalkSideButton(
            icon = Icons.Default.PhotoCamera,
            description = "사진 찍기",
            onClick = onTakePhoto,
            enabled = !isSavingPhoto,
            customColor = findColor?.composeColor
        )
        WalkSideButton(
            icon = if (hasPhoto) Icons.Default.Edit else Icons.Default.AddPhotoAlternate,
            description = if (hasPhoto) "사진 편집" else "사진 추가",
            onClick = onAddOrEditPhoto,
            enabled = !isSavingPhoto
        )
        WalkSideButton(
            icon = Icons.Default.LocationOn,
            description = "현재 위치로 이동",
            onClick = onRecenter,
            emphasized = true
        )
        WalkSideButton(
            icon = Icons.Default.Stop,
            description = "산책 중지",
            onClick = onStopWalk,
            isDestructive = true
        )
        WalkSideButton(
            icon = if (guideButtonStops) Icons.Default.Close else Icons.AutoMirrored.Filled.DirectionsWalk,
            description = if (guideButtonStops) "경로 표시 종료" else "선택한 좌표로 길찾기",
            onClick = onFindRoute,
            emphasized = true
        )
    }
}

@Composable
private fun WalkSideButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    isDestructive: Boolean = false,
    customColor: Color? = null
) {
    val containerColor = when {
        isDestructive -> MaterialTheme.colorScheme.error
        emphasized -> MaterialTheme.colorScheme.primary
        customColor != null -> customColor
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        isDestructive -> MaterialTheme.colorScheme.onError
        emphasized -> MaterialTheme.colorScheme.onPrimary
        customColor != null -> Color.White
        else -> MaterialTheme.colorScheme.secondary
    }
    SmallFloatingActionButton(
        onClick = { if (enabled) onClick() },
        modifier = Modifier.size(48.dp),
        shape = CircleShape,
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        if (enabled) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(21.dp))
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(19.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
        }
    }
}
