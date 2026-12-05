package com.example.chatagent.feature.onboarding

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatagent.platform.ai.model.ModelStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class SetupModel(val title: String, val description: String, val fileName: String, val url: String)

val setupModels = listOf(
    SetupModel(
        "대화 · 기억 정리",
        "Gemma 4 E2B 한국어 · Q4_K_M · 약 3.42 GB",
        "gemma-4-E2B-it-korean-request-temporal-v3-epoch3-GGUF-Q4_K_M.gguf",
        "https://huggingface.co/Daydong/gemma-4-E2B-it-korean-request-temporal-v3-epoch3-GGUF-public/resolve/main/gemma-4-E2B-it-korean-request-temporal-v3-epoch3-GGUF-Q4_K_M.gguf"
    ),
    SetupModel(
        "기록 검색",
        "EmbeddingGemma 300M · Q8_0 · 약 329 MB",
        "embeddinggemma-300M-Q8_0.gguf",
        "https://huggingface.co/unsloth/embeddinggemma-300m-GGUF/resolve/main/embeddinggemma-300M-Q8_0.gguf"
    ),
    SetupModel(
        "대화 · 기억 정리",
        "Qwen3 1.7B 한국어 · Q4_K_M · 약 1.11 GB",
        "Qwen3-1.7B-korean-request-temporal-v3-epoch3-GGUF-Q4_K_M.gguf",
        "https://huggingface.co/Daydong/Qwen3-1.7B-korean-request-temporal-v3-epoch3-GGUF-public/resolve/main/Qwen3-1.7B-korean-request-temporal-v3-epoch3-GGUF-Q4_K_M.gguf"
    )
)

data class OnboardingState(
    val step: Int = 0,
    val completed: Boolean = false,
    val downloading: Int? = null,
    val progress: Float = 0f,
    val ready: Set<Int> = emptySet(),
    val error: String? = null,
    val generationIndex: Int = 0
) {
    val selectedIndices get() = listOf(generationIndex, 1)
    val selectedModelsReady get() = ready.containsAll(selectedIndices)
    val storageDescription get() = if (generationIndex == 2) "약 1.5 GB" else "약 3.8 GB"
}

class OnboardingViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("onboarding", 0)
    private val state = MutableStateFlow(OnboardingState(
        step = preferences.getInt("step", 0).coerceIn(0, 3),
        completed = preferences.getBoolean("completed", false),
        generationIndex = preferences.getInt("generation_index", 0).takeIf { it == 0 || it == 2 } ?: 0,
        ready = setupModels.indices.filter { file(it).let { f -> f.exists() && f.length() > 0 } }.toSet()
    ))
    val uiState = state.asStateFlow()
    private fun file(index: Int) = File(ModelStorageManager.getExternalModelsDir(getApplication()), setupModels[index].fileName)

    fun moveTo(step: Int) {
        val target = step.coerceIn(0, 3)
        preferences.edit().putInt("step", target).apply()
        state.value = state.value.copy(step = target)
    }

    fun finish() {
        preferences.edit().putBoolean("completed", true).apply()
        state.value = state.value.copy(completed = true)
    }

    fun refreshModels() {
        if (state.value.downloading != null) return
        state.value = state.value.copy(ready = setupModels.indices.filter {
            file(it).let { model -> model.isFile && model.length() > 0 }
        }.toSet())
    }

    fun selectGeneration(index: Int) {
        if (index !in listOf(0, 2) || state.value.downloading != null) return
        preferences.edit().putInt("generation_index", index).apply()
        state.value = state.value.copy(generationIndex = index, error = null)
    }

    fun applyDownloadedModels() {
        if (!state.value.selectedModelsReady || state.value.downloading != null) return
        assignModel(state.value.generationIndex)
        assignModel(1)
    }

    private fun assignModel(index: Int) {
        if (index != 1) {
            ModelStorageManager.setConversationModelFile(getApplication(), file(index))
            ModelStorageManager.setExtractionModelFile(getApplication(), file(index))
            ModelStorageManager.setQueryExtractorModelFile(getApplication(), file(index))
        } else ModelStorageManager.setEmbeddingModelFile(getApplication(), file(index))
    }

    fun download(applyModels: Boolean = true) {
        if (state.value.downloading != null) return
        refreshModels()
        state.value = state.value.copy(downloading = 0, error = null)
        val selectedIndices = state.value.selectedIndices
        viewModelScope.launch {
            try {
                selectedIndices.forEach { index ->
                    val model = setupModels[index]
                    if (index !in state.value.ready) {
                        state.value = state.value.copy(downloading = index, progress = 0f)
                        ModelStorageManager.downloadModel(getApplication(), model.url, model.fileName).collect {
                            state.value = state.value.copy(progress = it)
                        }
                        check(file(index).exists() && file(index).length() > 0) { "모델 파일을 저장하지 못했습니다." }
                        state.value = state.value.copy(ready = state.value.ready + index)
                    }
                    if (applyModels) assignModel(index)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.value = state.value.copy(error = "다운로드를 완료하지 못했어요. 연결과 저장 공간을 확인한 뒤 다시 시도해 주세요.\n${error.message.orEmpty()}")
            } finally {
                state.value = state.value.copy(downloading = null)
            }
        }
    }
}
