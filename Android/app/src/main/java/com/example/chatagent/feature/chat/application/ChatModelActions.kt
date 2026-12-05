package com.example.chatagent.feature.chat.application

import android.net.Uri
import com.example.chatagent.platform.ai.model.ModelFileStorage
import com.example.chatagent.platform.ai.model.ModelPathResolver
import com.example.chatagent.platform.ai.runtime.EngineStatus
import kotlinx.coroutines.flow.update
import java.io.File

internal fun ChatSession.scanAndAutoLoadModel(modelPath: String? = null) {
        val available = models.getAvailableModels()
        val active = models.getConversationModelFile()
        val extraction = models.getExtractionModelFile()
        val queryExtractor = models.getQueryExtractorModelFile()
        val toolCalling = models.getToolCallingModelFile()
        val embedding = models.getEmbeddingModelFile()

        val requested = modelPath?.let { ModelPathResolver.resolve(it) }
        val modelToLoad = requested?.getOrNull() ?: active
        updateState {
            it.copy(
                availableModels = (available + listOfNotNull(modelToLoad)).distinctBy { file -> file.absolutePath },
                activeModelFile = modelToLoad,
                extractionModelFile = extraction,
                queryExtractorModelFile = queryExtractor,
                toolCallingModelFile = toolCalling,
                projectorFile = models.getProjectorFile(),
                embeddingModelFile = embedding,
                memoryInspector = it.memoryInspector.copy(
                    embeddingModelName = embedding?.name.orEmpty()
                )
            )
        }

        if (requested?.isFailure == true) {
            updateState { it.copy(notice = requested.exceptionOrNull()?.message) }
            return
        }
        if (requested?.isSuccess == true && modelToLoad != null) {
            models.setConversationModelFile(modelToLoad)
        }
    }

/** Loads the selected conversation model only when a turn actually needs inference. */
internal suspend fun ChatSession.ensureConversationModelLoaded(): Result<Unit> {
    val selectedModel = uiState.value.activeModelFile ?: models.getConversationModelFile()
    if (selectedModel == null) {
        return if (engineManager.status.value is EngineStatus.Ready) Result.success(Unit)
        else Result.failure(IllegalStateException("대화 모델을 먼저 선택해주세요."))
    }
    if (engineManager.isModelLoaded(selectedModel)) return Result.success(Unit)

    updateState { it.copy(activeModelFile = selectedModel, status = EngineStatus.Loading(selectedModel.name)) }
    return engineManager.loadModelAwait(selectedModel).onSuccess {
        models.setConversationModelFile(selectedModel)
    }
}

/** Frees native AI memory before route, map, and media capture start. */
internal suspend fun ChatSession.prepareForWalk() {
    cancelIdleMemoryProcessing()
    turns.cancel()

    dependencies.gate.run {
        embeddingEngineManager.unload()
        engineManager.releaseLoadedModelAwait()
    }
    updateState {
        it.copy(
            status = EngineStatus.Unloaded,
            isGenerating = false,
            memoryInspector = it.memoryInspector.copy(
                embeddingBusy = false,
                embeddingIndexing = false
            )
        )
    }
}

/** Loads an already accessible local file; URI imports remain a separate copy-first flow. */
internal fun ChatSession.loadModelFromPath(path: String) {
    ModelPathResolver.resolve(path).fold(
        onSuccess = { loadModel(it) },
        onFailure = { error -> updateState { it.copy(notice = error.message) } }
    )
}

internal fun ChatSession.loadModel(file: File, showNotice: Boolean = true) {
    if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
    val previousModel = uiState.value.activeModelFile
    updateState { it.copy(activeModelFile = file, status = EngineStatus.Loading(file.name)) }
    launchOperation {
        val loadResult = engineManager.loadModelAwait(file)
        val success = loadResult.isSuccess
        if (success) models.setConversationModelFile(file)
        updateState { it.copy(
            availableModels = (models.getAvailableModels() + if (success) listOf(file) else emptyList())
                .distinctBy { it.absolutePath },
            activeModelFile = if (success) file else previousModel,
            downloadProgress = null,
            notice = when {
                success && showNotice -> "${file.name} 모델을 불러왔습니다."
                !success -> loadResult.exceptionOrNull()?.message
                    ?: "${file.name} 모델을 불러오지 못했습니다."
                else -> it.notice
            }
        ) }
    }
}

internal fun ChatSession.selectExtractionModel(file: File) {
        // This only changes the model assigned to the next memory job. It does not
        // touch the conversation engine, so an in-flight answer must not block it.
        if (uiState.value.isMemoryProcessing) return
        models.setExtractionModelFile(file)
        updateState {
            it.copy(
                extractionModelFile = file,
                notice = "${file.name} 모델을 메모리 정리용으로 지정했습니다."
            )
        }
    }

internal fun ChatSession.selectQueryExtractorModel(file: File) {
        if (uiState.value.isMemoryProcessing) return
        models.setQueryExtractorModelFile(file)
        updateState { it.copy(queryExtractorModelFile = file, notice = "${file.name} 모델을 구조화용으로 지정했습니다.") }
    }

internal fun ChatSession.clearQueryExtractorModel() {
        if (uiState.value.isMemoryProcessing) return
        models.clearQueryExtractorModel()
        updateState { it.copy(queryExtractorModelFile = null, notice = "구조화 모델을 선택하지 않았습니다.") }
    }

internal fun ChatSession.selectToolCallingModel(file: File) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        models.setToolCallingModelFile(file)
        updateState { it.copy(toolCallingModelFile = file, notice = "${file.name} 모델을 Tool calling용으로 지정했습니다.") }
    }

internal fun ChatSession.clearToolCallingModel() {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        models.clearToolCallingModel()
        updateState { it.copy(toolCallingModelFile = null, notice = "Tool calling 모델을 자동 선택합니다.") }
    }

internal fun ChatSession.clearConversationModel() {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        launchOperation {
            engineManager.releaseLoadedModelAwait()
            models.clearConversationModel()
            updateState { it.copy(activeModelFile = null, status = EngineStatus.Unloaded, notice = "대화 모델을 선택하지 않았습니다.") }
        }
    }

internal fun ChatSession.clearExtractionModel() {
        if (uiState.value.isMemoryProcessing) return
        models.clearExtractionModel()
        updateState { it.copy(extractionModelFile = null, notice = "메모리 정리 모델을 선택하지 않았습니다.") }
    }

internal fun ChatSession.selectEmbeddingModel(file: File) {
        if (uiState.value.isMemoryProcessing || uiState.value.memoryInspector.embeddingBusy) return
        if (!ModelFileStorage.isEmbeddingModel(file)) {
            updateState {
                it.copy(notice = "임베딩용 GGUF 모델을 선택해주세요.")
            }
            return
        }
        models.setEmbeddingModelFile(file)
        updateState {
            it.copy(
                embeddingModelFile = file,
                memoryInspector = it.memoryInspector.copy(
                    embeddingModelName = file.name,
                    embeddingError = null
                ),
                notice = "${file.name} 모델을 임베딩용으로 지정했습니다. 필요한 기록의 임베딩은 검색할 때 자동 생성됩니다."
            )
        }
    }

internal fun ChatSession.clearEmbeddingModel() {
        if (uiState.value.isMemoryProcessing || uiState.value.memoryInspector.embeddingBusy) return
        models.clearEmbeddingModel()
        updateState {
            it.copy(
                embeddingModelFile = null,
                memoryInspector = it.memoryInspector.copy(embeddingModelName = "", embeddingError = null),
                notice = "임베딩 모델을 선택하지 않았습니다."
            )
        }
    }

internal fun ChatSession.deleteModel(file: File) {
    val state = uiState.value
    if (state.isDeletingModel || state.isGenerating || state.isMemoryProcessing ||
        state.memoryInspector.embeddingBusy || state.status is EngineStatus.Loading ||
        state.downloadProgress != null || dependencies.gate.isBusy) return
    if (state.availableModels.none { it.absolutePath == file.absolutePath }) return

    updateState { it.copy(isDeletingModel = true, notice = null) }
    launchOperation {
        try {
            // launchOperation already owns the shared task gate.
            val current = uiState.value
            val isConversation = current.activeModelFile?.absolutePath == file.absolutePath
            val isExtraction = current.extractionModelFile?.absolutePath == file.absolutePath
            val isQueryExtractor = current.queryExtractorModelFile?.absolutePath == file.absolutePath
            val isToolCalling = current.toolCallingModelFile?.absolutePath == file.absolutePath
            val isEmbedding = current.embeddingModelFile?.absolutePath == file.absolutePath

            if (isConversation) engineManager.releaseLoadedModelAwait()
            if (isEmbedding) embeddingEngineManager.unload()
            models.deleteModel(file).getOrThrow()

            if (current.projectorFile == file) models.setProjectorFile(null)
            if (isConversation) models.clearConversationModel()
            if (isExtraction) models.clearExtractionModel()
            if (isQueryExtractor) models.clearQueryExtractorModel()
            if (isToolCalling) models.clearToolCallingModel()
            if (isEmbedding) models.clearEmbeddingModel()
            updateState {
                it.copy(
                    availableModels = models.getAvailableModels(),
                    activeModelFile = if (isConversation) null else it.activeModelFile,
                    extractionModelFile = if (isExtraction) null else it.extractionModelFile,
                    queryExtractorModelFile = if (isQueryExtractor) null else it.queryExtractorModelFile,
                    toolCallingModelFile = if (isToolCalling) null else it.toolCallingModelFile,
                    projectorFile = models.getProjectorFile(),
                    embeddingModelFile = if (isEmbedding) null else it.embeddingModelFile,
                    memoryInspector = if (isEmbedding) it.memoryInspector.copy(embeddingModelName = "", embeddingError = null) else it.memoryInspector,
                    status = if (isConversation) EngineStatus.Unloaded else it.status,
                    notice = "${file.name} 모델을 삭제했습니다."
                )
            }
        } catch (error: Exception) {
            updateState { it.copy(notice = "모델을 삭제하지 못했습니다: ${error.message ?: "알 수 없는 오류"}") }
        } finally {
            updateState { it.copy(isDeletingModel = false) }
        }
    }
}

internal fun ChatSession.loadModelFromUri(uri: Uri, displayName: String) {
        if (uiState.value.isGenerating || uiState.value.status is EngineStatus.Loading || uiState.value.downloadProgress != null) return
        launchOperation {
            updateState { it.copy(downloadProgress = 0f, notice = null) }
            val resolvedName = models.getDisplayName(uri)
                .ifBlank { displayName }
            var lastProgressPercent = -1
            val result = models.copyModelFromUri(

                sourceUri = uri,
                targetFileName = resolvedName,
                onProgress = { progress ->
                    val progressPercent = (progress * 100).toInt()
                    if (progressPercent != lastProgressPercent) {
                        lastProgressPercent = progressPercent
                        updateState { it.copy(downloadProgress = progress) }
                    }
                }
            )
            result.onSuccess { copiedFile ->
                updateState {
                    it.copy(
                        availableModels = models.getAvailableModels(),
                        downloadProgress = null
                    )
                }
                loadModel(copiedFile)
            }.onFailure { error ->
                updateState {
                    it.copy(
                        downloadProgress = null,
                        notice = "모델 파일을 불러오지 못했습니다: ${error.message ?: "알 수 없는 오류"}"
                    )
                }
            }
        }
    }

internal fun ChatSession.loadEmbeddingModelFromUri(uri: Uri, displayName: String) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing || uiState.value.memoryInspector.embeddingBusy) return
        launchOperation {
            updateState { it.copy(downloadProgress = 0f, notice = null) }
            val resolvedName = models.getDisplayName(uri).ifBlank { displayName }
            val result = models.copyModelFromUri(
                sourceUri = uri, targetFileName = resolvedName,
                onProgress = { progress -> updateState { state -> state.copy(downloadProgress = progress) } }
            )
            result.onSuccess { copiedFile ->
                if (!ModelFileStorage.isEmbeddingModel(copiedFile)) {
                    updateState {
                        it.copy(
                            availableModels = models.getAvailableModels(),
                            downloadProgress = null,
                            notice = "임베딩용 GGUF 모델을 선택해주세요."
                        )
                    }
                    return@onSuccess
                }
                models.setEmbeddingModelFile(copiedFile)
                updateState {
                    it.copy(
                        availableModels = models.getAvailableModels(),
                        embeddingModelFile = copiedFile,
                        downloadProgress = null,
                        memoryInspector = it.memoryInspector.copy(embeddingModelName = copiedFile.name, embeddingError = null),
                        notice = "${copiedFile.name} 모델을 임베딩용으로 지정했습니다. 필요한 기록의 임베딩은 검색할 때 자동 생성됩니다."
                    )
                }
            }.onFailure { error ->
                updateState { it.copy(downloadProgress = null, notice = "임베딩 모델을 불러오지 못했습니다: ${error.message ?: "알 수 없는 오류"}") }
            }
        }
    }

internal fun ChatSession.loadQueryExtractorModelFromUri(uri: Uri, displayName: String) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        launchOperation {
            updateState { it.copy(downloadProgress = 0f, notice = null) }
            val resolvedName = models.getDisplayName(uri).ifBlank { displayName }
            val result = models.copyModelFromUri(
                sourceUri = uri, targetFileName = resolvedName,
                onProgress = { progress -> updateState { state -> state.copy(downloadProgress = progress) } }
            )
            result.onSuccess { copiedFile ->
                models.setQueryExtractorModelFile(copiedFile)
                updateState {
                    it.copy(availableModels = models.getAvailableModels(), queryExtractorModelFile = copiedFile, downloadProgress = null, notice = "${copiedFile.name} 모델을 구조화용으로 지정했습니다.")
                }
            }.onFailure { error ->
                updateState { it.copy(downloadProgress = null, notice = "구조화 모델을 불러오지 못했습니다: ${error.message ?: "알 수 없는 오류"}") }
            }
        }
    }

internal fun ChatSession.loadToolCallingModelFromUri(uri: Uri, displayName: String) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        launchOperation {
            updateState { it.copy(downloadProgress = 0f, notice = null) }
            val resolvedName = models.getDisplayName(uri).ifBlank { displayName }
            val result = models.copyModelFromUri(
                sourceUri = uri, targetFileName = resolvedName,
                onProgress = { progress -> updateState { state -> state.copy(downloadProgress = progress) } }
            )
            result.onSuccess { copiedFile ->
                models.setToolCallingModelFile(copiedFile)
                updateState {
                    it.copy(availableModels = models.getAvailableModels(), toolCallingModelFile = copiedFile, downloadProgress = null, notice = "${copiedFile.name} 모델을 Tool calling용으로 지정했습니다.")
                }
            }.onFailure { error ->
                updateState { it.copy(downloadProgress = null, notice = "Tool calling 모델을 불러오지 못했습니다: ${error.message ?: "알 수 없는 오류"}") }
            }
        }
    }

internal fun ChatSession.loadExtractionModelFromUri(uri: Uri, displayName: String) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        launchOperation {
            updateState { it.copy(downloadProgress = 0f, notice = null) }
            val resolvedName = models.getDisplayName(uri).ifBlank { displayName }
            val result = models.copyModelFromUri(
                sourceUri = uri, targetFileName = resolvedName,
                onProgress = { progress -> updateState { state -> state.copy(downloadProgress = progress) } }
            )
            result.onSuccess { copiedFile ->
                selectExtractionModel(copiedFile)
                updateState { it.copy(availableModels = models.getAvailableModels(), downloadProgress = null) }
            }.onFailure { error ->
                updateState { it.copy(downloadProgress = null, notice = "메모리 모델을 불러오지 못했습니다: ${error.message ?: "알 수 없는 오류"}") }
            }
        }
    }

internal fun ChatSession.importProjector(uri: Uri) {
    val state = uiState.value
    if (state.isGenerating || state.isMemoryProcessing || state.downloadProgress != null || state.isDeletingModel) return
    updateState { it.copy(downloadProgress = 0f, notice = null) }
    launchOperation {
        val name = models.getDisplayName(uri)
        require(name.endsWith(".gguf", ignoreCase = true) && ModelFileStorage.isVisionProjector(File(name))) {
            "이미지 모델용 mmproj GGUF 파일을 선택해주세요."
        }
        val file = models.copyModelFromUri(uri, name) { progress ->
            updateState { it.copy(downloadProgress = progress) }
        }.getOrThrow()
        // 복사와 GGUF 검증이 끝난 파일만 다음 사진 대화에 적용한다.
        models.setProjectorFile(file)
        updateState { it.copy(projectorFile = file, availableModels = models.getAvailableModels(),
            downloadProgress = null, notice = "이미지 모델을 설정했습니다.") }
    }
}
