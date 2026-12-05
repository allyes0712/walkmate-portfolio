package com.example.chatagent.feature.settings.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.theme.AppThemeMode
import com.example.chatagent.designsystem.theme.AppThemePreference

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeModeSettingRow() {
    val context = LocalContext.current
    AppThemePreference.initialize(context)
    val selected by AppThemePreference.selected.collectAsState()
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("화면 테마", style = MaterialTheme.typography.bodyMedium)
        Text("선택하면 바로 적용되고 다음 실행에도 유지됩니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppThemeMode.entries.forEach { mode ->
                val active = mode == selected
                Surface(
                    modifier = Modifier.heightIn(min = 48.dp).selectable(
                        selected = active, role = Role.RadioButton,
                        onClick = { AppThemePreference.select(context, mode) }),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    border = if (active) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Text(mode.label, Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
