package com.example.chatagent.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Shared date and refreshable weather badge for Home and the garden. */
@Composable
fun DateWeatherHeader(dateString: String, weatherText: String, onRefreshWeather: () -> Unit,
    modifier: Modifier = Modifier,
    dateColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Row(modifier.testTag("dateWeatherHeader"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(dateString, modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleLarge, color = dateColor,
            fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (weatherText.isNotBlank()) {
            Surface(Modifier.widthIn(max = 112.dp).testTag("weatherBadge")
                .clickable(onClickLabel = "현재 날씨 새로고침", onClick = onRefreshWeather),
                shape = AppCardDefaults.InsetShape, color = AppCardDefaults.color(inset = true),
                border = AppCardDefaults.border(), shadowElevation = AppCardDefaults.InsetElevation) {
                Text(weatherText, Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun rememberCurrentDateText(): String {
    var date by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            date = LocalDate.now()
            delay(60_000L)
        }
    }
    return remember(date) { date.format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREA)) }
}
