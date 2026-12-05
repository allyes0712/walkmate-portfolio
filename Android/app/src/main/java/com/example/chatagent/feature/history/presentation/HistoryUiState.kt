package com.example.chatagent.feature.history.presentation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.map.theme.ExtractedMapTheme

internal data class EyedropperHistoryTarget(
    val record: HistoryItem,
    val photoPath: String,
    val defaultHex: String?,
    val theme: ExtractedMapTheme?
)

/** Transient UI state shared by the History screen and its dialogs. */
@Stable
internal class HistoryUiState {

    var recordToDelete by mutableStateOf<HistoryItem?>(null)
    var recordToEditMemo by mutableStateOf<HistoryItem?>(null)
    var editMemo by mutableStateOf("")


    var targetRecordForPhoto by mutableStateOf<HistoryItem?>(null)
    var showPhotoOptionsDialog by mutableStateOf(false)
    var isProcessingExistingPhoto by mutableStateOf(false)
    var tempCameraUri by mutableStateOf<Uri?>(null)

    var eyedropperRecordTarget by mutableStateOf<EyedropperHistoryTarget?>(null)

    fun dismissPhotoOptions() {
        showPhotoOptionsDialog = false
        targetRecordForPhoto = null
    }
}

@Composable
internal fun rememberHistoryUiState(): HistoryUiState = remember { HistoryUiState() }
