package com.example.chatagent.feature.settings.presentation

import com.example.chatagent.feature.history.data.backup.BackupInspection
import com.example.chatagent.feature.history.data.backup.DataStats
import java.io.File

data class RestoreTarget(val document: String, val inspection: BackupInspection)

data class SettingsUiState(
    val dataStats: DataStats = DataStats(0, 0, 0),
    val isProcessing: Boolean = false,
    val processingMessage: String = "",
    val pendingRestoreTarget: RestoreTarget? = null,
    val notice: String? = null,
    val shareFile: File? = null,
    val restartRequired: Boolean = false
)
