package com.example.chatagent.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatagent.feature.settings.data.SettingsBackupService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Activity-owned: tab changes and rotation retain operations and pending results.
 * Process death cancels work; the user must reselect the document after restart.
 * Optional scope allows JVM tests to exercise the same state transitions.
 */
class SettingsViewModel(
    private val backup: SettingsBackupService,
    private val workScope: CoroutineScope? = null
) : ViewModel() {
    private val scope get() = workScope ?: viewModelScope
    private val state = MutableStateFlow(SettingsUiState())
    val uiState = state.asStateFlow()

    fun refresh() = scope.launch {
        try {
            val stats = backup.stats()
            state.update { it.copy(dataStats = stats) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            state.update { it.copy(notice = "데이터 현황을 읽지 못했습니다: ${error.message}") }
        }
    }

    fun inspect(document: String) = runOperation("백업 파일 검사 중...") {
        val inspection = backup.inspect(document)
        state.update { it.copy(pendingRestoreTarget = RestoreTarget(document, inspection)) }
    }

    fun createBackup() = runOperation("데이터를 ZIP 파일로 압축하는 중...") {
        val file = backup.create()
        state.update { it.copy(shareFile = file) }
    }

    fun restore(overwrite: Boolean) {
        val target = state.value.pendingRestoreTarget ?: return
        runOperation("백업 데이터를 복원하는 중...", refreshAfter = !target.inspection.isFullBackup) {
            val result = backup.restore(target.document, overwrite)
            state.update { it.copy(
                pendingRestoreTarget = null,
                restartRequired = result.requiresRestart,
                notice = if (result.requiresRestart) {
                    "전체 복원 준비 완료! 앱을 완전히 종료한 뒤 다시 열면 적용됩니다."
                } else {
                    "${if (overwrite) "덮어쓰기" else "병합"} 복원 완료! (기록 ${result.restoredRecords}개, 사진 ${result.restoredPhotos}장)"
                }
            ) }
        }
    }

    fun dismissRestore() {
        if (!state.value.isProcessing) state.update { it.copy(pendingRestoreTarget = null) }
    }
    fun consumeNotice() = state.update { it.copy(notice = null) }
    fun consumeShare() = state.update { it.copy(shareFile = null) }

    private fun runOperation(message: String, refreshAfter: Boolean = true, block: suspend () -> Unit) {
        if (state.value.isProcessing) return
        // Reserve before launch so two clicks in the same frame cannot enqueue two writes.
        state.update { it.copy(isProcessing = true, processingMessage = message, notice = null) }
        scope.launch {
            try {
                block()
                if (refreshAfter) {
                    val stats = backup.stats()
                    state.update { it.copy(dataStats = stats) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                state.update { it.copy(notice = "백업 작업 실패: ${error.message ?: "알 수 없는 오류"}") }
            } finally {
                state.update { it.copy(isProcessing = false, processingMessage = "") }
            }
        }
    }
}
