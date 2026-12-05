package com.example.chatagent.feature.history.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import java.io.File
import android.content.Context
import android.net.Uri
import com.example.chatagent.platform.map.theme.MapPaletteExtractor
import com.example.chatagent.feature.walking.domain.PhotoColorMatch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes user edits; success is delivered only after the transaction commits. */
class HistoryMutationViewModel(private val repository: HistoryRepository) : ViewModel() {
    internal val screenState = HistoryUiState()
    private var pendingPhotoPath: String? = null

    internal fun processPhoto(context: Context, uri: Uri, target: HistoryItem) {
        if (screenState.isProcessingExistingPhoto) return
        val appContext = context.applicationContext
        screenState.isProcessingExistingPhoto = true
        viewModelScope.launch {
            var copiedPath: String? = null
            try {
                // Capture the returned path even if cancellation arrives during the blocking copy.
                withContext(NonCancellable) {
                    copiedPath = MapPaletteExtractor.saveImageLocally(appContext, uri)
                }
                ensureActive()
                val savedPath = copiedPath ?: error("사진을 저장하지 못했습니다.")
                val theme = MapPaletteExtractor.extractMapTheme(savedPath)
                discardPendingPhoto()
                pendingPhotoPath = savedPath
                screenState.eyedropperRecordTarget = EyedropperHistoryTarget(target, savedPath, theme?.accentColorHex, theme)
                copiedPath = null // Ownership transferred to the pending editor.
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure.value = "사진 처리 중 오류: ${error.message}"
            } finally {
                copiedPath?.let { File(it).delete() }
                screenState.isProcessingExistingPhoto = false
                screenState.targetRecordForPhoto = null
            }
        }
    }

    internal fun discardPendingPhoto() {
        pendingPhotoPath?.let { path ->
            if (repository.records.value.none { it.photoPath == path }) File(path).delete()
        }
        pendingPhotoPath = null
        screenState.eyedropperRecordTarget = null
    }

    internal fun savePhoto(updated: HistoryItem) {
        // The save owns this copy until commit/cleanup; onCleared must not delete it mid-write.
        val ownedPath = pendingPhotoPath?.takeIf { it == updated.photoPath }
        if (ownedPath != null) pendingPhotoPath = null
        submit {
            val matched = if (updated.photoPath != null && updated.colorFindTargetHex != null) {
                withContext(Dispatchers.IO) {
                    PhotoColorMatch.matches(updated.photoPath, updated.colorFindTargetHex)
                }
            } else null
            withContext(NonCancellable) {
                repository.updateRecord(updated.id) { latest -> latest.copy(
                    photoPath = updated.photoPath,
                    themeMapJson = updated.themeMapJson,
                    accentColorHex = updated.accentColorHex,
                    colorFindTargetHex = if (updated.photoPath == null) null else latest.colorFindTargetHex,
                    colorFindMatched = if (updated.photoPath == null) null else if (updated.photoPath != latest.photoPath) matched else latest.colorFindMatched
                ) }
                check(repository.records.value.any { it.id == updated.id && it.photoPath == updated.photoPath }) {
                    "사진을 저장할 기록이 삭제되었습니다."
                }
            }
        }.invokeOnCompletion {
            if (ownedPath != null && repository.records.value.none { it.photoPath == ownedPath }) {
                File(ownedPath).delete()
            }
        }
    }

    override fun onCleared() { discardPendingPhoto() }

    private val writes = Mutex()
    private val failure = MutableStateFlow<String?>(null)
    val error = failure.asStateFlow()
    fun consumeError() { failure.value = null }
    fun delete(id: String, onSuccess: () -> Unit = {}) = submit(onSuccess) { repository.deleteRecord(id) }
    fun update(id: String, onSuccess: () -> Unit = {}, transform: (HistoryItem) -> HistoryItem) =
        submit(onSuccess) { repository.updateRecord(id, transform) }

    fun updateRecords(ids: Set<String>, onSuccess: () -> Unit = {}, transform: (HistoryItem) -> HistoryItem) =
        submit(onSuccess) { repository.updateRecords(ids, transform) }

    private fun submit(onSuccess: () -> Unit = {}, write: suspend () -> Unit) =
        viewModelScope.launch {
            writes.withLock {
                try { write(); onSuccess() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { failure.value = "기록을 저장하지 못했습니다: ${error.message.orEmpty()}" }
            }
        }

    companion object {
        fun factory(repository: HistoryRepository) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == HistoryMutationViewModel::class.java)
                @Suppress("UNCHECKED_CAST")
                return HistoryMutationViewModel(repository) as T
            }
        }
    }
}
