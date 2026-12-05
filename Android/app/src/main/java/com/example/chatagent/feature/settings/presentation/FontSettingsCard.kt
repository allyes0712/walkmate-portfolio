package com.example.chatagent.feature.settings.presentation

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.designsystem.theme.AppFonts
import com.example.chatagent.designsystem.theme.AppTextSize
import kotlin.math.roundToInt

@Composable
internal fun FontSettingsCard() {
    val context = LocalContext.current
    val fonts = remember(context) { listOf("") + AppFonts.available(context) }
    val selected by AppFonts.selected.collectAsState()
    val selectedTextSize by AppFonts.textSize.collectAsState()
    Surface(Modifier.fillMaxWidth(), shape = AppCardDefaults.Shape,
        color = AppCardDefaults.color(), border = AppCardDefaults.border(),
        shadowElevation = AppCardDefaults.Elevation) {
        Column(Modifier.padding(16.dp)) {
            Text("앱 글꼴", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("선택하면 바로 적용되고 다음 실행에도 유지됩니다.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.selectableGroup()) {
                fonts.forEach { id ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                        selected = id == selected, role = Role.RadioButton,
                        onClick = {
                            if (!AppFonts.select(context, id)) Toast.makeText(context,
                                "폰트를 읽지 못했습니다. 다른 폰트를 선택해 주세요.", Toast.LENGTH_SHORT).show()
                        }
                    ).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = id == selected, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(AppFonts.label(id), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            Text("가나다 ABC 123 · 오늘의 산책 기록", Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyLarge)

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text("글씨 크기", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("슬라이더를 움직이면 앱 전체 글씨에 바로 적용됩니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text("현재: ${selectedTextSize.label}", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface)
            Slider(
                value = selectedTextSize.ordinal.toFloat(),
                onValueChange = { value ->
                    val size = AppTextSize.entries[value.roundToInt().coerceIn(0, AppTextSize.entries.lastIndex)]
                    if (size != selectedTextSize) AppFonts.selectTextSize(context, size)
                },
                valueRange = 0f..AppTextSize.entries.lastIndex.toFloat(),
                steps = AppTextSize.entries.size - 2,
                modifier = Modifier.fillMaxWidth().testTag("fontSizeSlider")
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(AppTextSize.entries.first().label, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(AppTextSize.entries.last().label, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
