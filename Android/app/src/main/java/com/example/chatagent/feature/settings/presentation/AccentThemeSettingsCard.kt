package com.example.chatagent.feature.settings.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.designsystem.theme.AppAccentColor
import com.example.chatagent.designsystem.theme.AppAccentTheme
import kotlin.math.roundToInt

@Composable
internal fun AccentThemeSettingsCard() {
    val context = LocalContext.current
    val selection by AppAccentTheme.selected.collectAsState()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.Shape,
        color = AppCardDefaults.color(),
        border = AppCardDefaults.border(),
        shadowElevation = AppCardDefaults.Elevation
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("UI 테마", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                "포인트 컬러를 선택하면 앱 전체에 바로 적용됩니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(AppAccentColor.entries) { accent ->
                    val selected = accent == selection.color
                    Surface(
                        modifier = Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription = accent.label
                                this.selected = selected
                            }
                            .clip(CircleShape)
                            .clickable { AppAccentTheme.selectColor(context, accent) },
                        shape = CircleShape,
                        color = accent.seed,
                        border = BorderStroke(
                            if (selected) 3.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.8f)
                        )
                    ) {
                        if (selected) {
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .background(MaterialTheme.colorScheme.onPrimary, CircleShape)
                                )
                            }
                        }
                    }
                }
            }
            if (selection.color == AppAccentColor.MONOCHROME) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "주요 버튼과 선택 표시에 중립 회색을 사용합니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("채도", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        "${(selection.saturation * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Slider(
                    value = selection.saturation,
                    onValueChange = { AppAccentTheme.selectSaturation(context, it) },
                    valueRange = 0.45f..1.35f
                )
            }
        }
    }
}
