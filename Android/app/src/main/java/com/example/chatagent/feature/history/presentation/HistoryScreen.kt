package com.example.chatagent.feature.history.presentation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.history.domain.HistorySubView
import com.example.chatagent.feature.sharing.FriendSharingApi
import com.example.chatagent.feature.sharing.FriendSharingSheet
import com.example.chatagent.feature.history.presentation.components.formatRecordDateGroup
import com.example.chatagent.feature.history.presentation.components.historyMatchesKeyword
import java.io.File
import java.util.Calendar

@Composable
internal fun HistoryScreen(
    historyRepository: HistoryRepository,
    friendSharing: FriendSharingApi,
    modifier: Modifier = Modifier,
    onChatWithHistory: (String) -> Unit = {},
    bottomNavigationPadding: Dp = 0.dp
) {
    val context = LocalContext.current
    val edits: HistoryMutationViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = HistoryMutationViewModel.factory(historyRepository))
    val editError by edits.error.collectAsState()
    androidx.compose.runtime.LaunchedEffect(editError) {
        editError?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); edits.consumeError() }
    }
    val records by historyRepository.records.collectAsState()
    val loadError by historyRepository.loadError.collectAsState()
    if (loadError != null) {
        androidx.compose.material3.Text(
            "기록 파일을 읽지 못했습니다. 원본 보호를 위해 기록 변경을 중단했습니다. 파일 복구 후 앱을 다시 실행해 주세요.",
            modifier = modifier
        )
        return
    }

    val viewPreferences = remember(context) {
        context.applicationContext.getSharedPreferences("history_view", Context.MODE_PRIVATE)
    }
    var currentSubView by rememberSaveable {
        val savedName = viewPreferences.getString("last_sub_view", null)
        mutableStateOf(HistorySubView.entries.firstOrNull { it.name == savedName } ?: HistorySubView.LIST)
    }

    val uiState = edits.screenState
    var recordToDelete by uiState::recordToDelete
    var recordToEditMemo by uiState::recordToEditMemo
    var editMemoInput by uiState::editMemo
    var targetRecordForPhoto by uiState::targetRecordForPhoto
    var showPhotoOptionsDialog by uiState::showPhotoOptionsDialog
    var isProcessingExistingPhoto by uiState::isProcessingExistingPhoto
    var tempCameraUri by uiState::tempCameraUri
    var eyedropperRecordTarget by uiState::eyedropperRecordTarget

    var routeMemoTarget by remember { mutableStateOf<Pair<String, RouteMemo>?>(null) }
    var routeMemoInput by remember { mutableStateOf("") }

    var historySearchQuery by rememberSaveable { mutableStateOf("") }
    var showFriends by rememberSaveable { mutableStateOf(false) }
    var sharingRecordId by rememberSaveable { mutableStateOf<String?>(null) }

    fun processPhotoForRecord(uri: Uri, target: HistoryItem) = edits.processPhoto(context, uri, target)

    // 기존 기록용 사진 삭제 함수
    fun removePhotoFromRecord(target: HistoryItem) {
        edits.update(target.id, onSuccess = {
            targetRecordForPhoto = null
            Toast.makeText(context, "사진 및 수채화 테마가 제거되었습니다.", Toast.LENGTH_SHORT).show()
        }) { latest -> latest.copy(
            photoPath = null,
            themeMapJson = null,
            accentColorHex = null,
            colorFindTargetHex = null,
            colorFindMatched = null
        ) }
    }

    // 기존 기록 카메라 촬영 런처
    val recordCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && tempCameraUri != null && targetRecordForPhoto != null) {
            processPhotoForRecord(tempCameraUri!!, targetRecordForPhoto!!)
        }
    }

    // 기존 기록 카메라 권한 런처
    val recordCameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            try {
                val cacheDir = File(context.cacheDir, "images").apply { if (!exists()) mkdirs() }
                val file = File(cacheDir, "history_photo_${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                tempCameraUri = uri
                recordCameraLauncher.launch(uri)
            } catch (e: Exception) {
                Toast.makeText(context, "카메라를 실행할 수 없습니다: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "카메라 권한이 필요합니다.", Toast.LENGTH_SHORT).show()
        }
    }

    // 기존 기록 카메라 실행 헬퍼
    fun launchCameraForRecord() {
        val hasCamPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCamPermission) {
            try {
                val cacheDir = File(context.cacheDir, "images").apply { if (!exists()) mkdirs() }
                val file = File(cacheDir, "history_photo_${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                tempCameraUri = uri
                recordCameraLauncher.launch(uri)
            } catch (e: Exception) {
                Toast.makeText(context, "카메라를 실행할 수 없습니다: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            recordCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 기존 기록 갤러리 선택 런처
    val recordGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && targetRecordForPhoto != null) {
            processPhotoForRecord(uri, targetRecordForPhoto!!)
        }
    }

    // 날짜별 그룹핑
    val filteredRecords = remember(records, historySearchQuery) {
        val keyword = historySearchQuery.trim()
        records.filter { record ->
            keyword.isBlank() || historyMatchesKeyword(record, keyword)
        }
    }
    val groupedRecords = remember(filteredRecords) {
        filteredRecords.groupBy { formatRecordDateGroup(it.timestamp) }
    }

    // 통계 지표 계산
    val todayRecordsCount = remember(filteredRecords) {
        val now = Calendar.getInstance()
        filteredRecords.count {
            val cal = Calendar.getInstance().apply { timeInMillis = it.timestamp }
            now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
                    now.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
        }
    }
    val mediaConnectedCount = remember(filteredRecords) {
        filteredRecords.count { it.hasRecordedMedia }
    }

    HistoryContent(
        modifier = modifier,
        currentSubView = currentSubView,
        onSubViewSelected = {
            currentSubView = it
            viewPreferences.edit().putString("last_sub_view", it.name).apply()
        },
        bottomNavigationPadding = bottomNavigationPadding,
        searchQuery = historySearchQuery,
        onSearchQueryChange = { historySearchQuery = it },
        records = records,
        filteredRecords = filteredRecords,
        groupedRecords = groupedRecords,
        todayRecordsCount = todayRecordsCount,
        mediaConnectedCount = mediaConnectedCount,
        onOpenFriends = { sharingRecordId = null; showFriends = true },
        onShareRecord = { sharingRecordId = it.id; showFriends = true },
        onDeleteRecord = { recordToDelete = it },
        onPhotoOption = {
            targetRecordForPhoto = it
            showPhotoOptionsDialog = true
        },
        onEditMemo = {
            recordToEditMemo = it
            editMemoInput = it.note
        },
        onEditRouteMemo = { record, memo ->
            routeMemoTarget = record.id to memo
            routeMemoInput = memo.text
        },
        onChatWithHistory = { onChatWithHistory(it.id) }
    )

    if (showFriends) FriendSharingSheet(api = friendSharing,
        record = records.firstOrNull { it.id == sharingRecordId }, onDismiss = { showFriends = false })

    HistoryDeleteDialog(
        record = recordToDelete,
        onDismiss = { recordToDelete = null },
        onConfirm = { record ->
            edits.delete(record.id) {
                recordToDelete = null
                Toast.makeText(context, "기록이 삭제되었습니다.", Toast.LENGTH_SHORT).show()
            }
        }
    )

    HistoryMemoDialog(
        record = recordToEditMemo,
        memo = editMemoInput,
        onMemoChange = { editMemoInput = it },
        onDismiss = { recordToEditMemo = null },
        onSave = { record ->
            val memo = editMemoInput.trim()
            edits.update(record.id, onSuccess = {
                recordToEditMemo = null
                Toast.makeText(context, "메모가 저장되었습니다.", Toast.LENGTH_SHORT).show()
            }) { it.copy(note = memo) }
        }
    )

    routeMemoTarget?.let { (recordId, memo) ->
        HistoryRouteMemoDialog(
            memo = memo,
            text = routeMemoInput,
            onTextChange = { routeMemoInput = it },
            onDismiss = { routeMemoTarget = null },
            onSave = {
                val text = routeMemoInput.trim()
                if (text.isNotEmpty()) {
                    edits.update(recordId, onSuccess = {
                        routeMemoTarget = null
                        Toast.makeText(context, "발자국 위치 메모가 저장되었습니다.", Toast.LENGTH_SHORT).show()
                    }) { latest ->
                        latest.copy(routeMemos = latest.routeMemos.map { saved ->
                            if (saved.id == memo.id) saved.copy(text = text) else saved
                        })
                    }
                }
            }
        )
    }

    HistoryPhotoProcessingDialog(visible = isProcessingExistingPhoto)

    HistoryPhotoOptionsDialog(
        uiState = uiState,
        onTakePhoto = ::launchCameraForRecord,
        onPickPhoto = {
            recordGalleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onRemovePhoto = ::removePhotoFromRecord
    )

    HistoryColorPickerDialogs(
        uiState = uiState,
        onDiscardPhoto = edits::discardPendingPhoto,
        onUpdateRecord = edits::savePhoto
    )
}
