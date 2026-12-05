package com.example.chatagent.feature.walking.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.walking.domain.WalkState
import com.example.chatagent.platform.weather.WeatherInfo
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ActiveWalkInfoPanel(
    dateString: String,
    weather: WeatherInfo?,
    isWeatherLoading: Boolean,
    weatherStatusMessage: String,
    walkState: WalkState,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        shadowElevation = 5.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WalkDateAndWeather(dateString, weather, isWeatherLoading, weatherStatusMessage)
            NowPlayingSummary(walkState)
            WalkStats(walkState)
            CompactWalkStat(
                icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                value = walkState.liveStepCount?.let {
                    String.format(Locale.KOREA, "%,d 걸음", it)
                } ?: "걸음 센서 사용 불가",
                label = "휴대폰 걸음 센서",
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WalkDateAndWeather(
    dateString: String,
    weather: WeatherInfo?,
    isLoading: Boolean,
    statusMessage: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = dateString,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        when {
            weather != null -> Text(
                text = buildString {
                    append(weather.condition)
                    append(' ')
                    append(String.format(Locale.KOREA, "%.1f°C", weather.temperature))
                    weather.humidity?.let { append(" · ${it.roundToInt()}%") }
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            isLoading -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
            else -> Text(
                text = statusMessage,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun NowPlayingSummary(walkState: WalkState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.secondary
        )
        Text(
            text = walkState.currentMedia?.let { media ->
                listOf(media.title, media.artist)
                    .filter(String::isNotBlank)
                    .joinToString(" · ")
                    .ifBlank { "재생 중인 음악 없음" }
            } ?: "재생 중인 음악 없음",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WalkStats(walkState: WalkState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val minutes = walkState.durationSeconds / 60
        val seconds = walkState.durationSeconds % 60
        CompactWalkStat(
            icon = Icons.Default.LocationOn,
            value = if (walkState.totalDistanceMeters >= 1000f) {
                String.format(Locale.KOREA, "%.2f km", walkState.totalDistanceMeters / 1000f)
            } else {
                "${walkState.totalDistanceMeters.toInt()} m"
            },
            label = "거리",
            modifier = Modifier.weight(1f)
        )
        CompactWalkStat(
            icon = Icons.Default.Timer,
            value = String.format(Locale.KOREA, "%02d:%02d", minutes, seconds),
            label = "시간",
            modifier = Modifier.weight(1f)
        )
        CompactWalkStat(
            icon = Icons.Default.Speed,
            value = String.format(Locale.KOREA, "%.1f", walkState.currentSpeedMps * 3.6f),
            label = "km/h",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CompactWalkStat(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(13.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.secondary)
            Column {
                Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
