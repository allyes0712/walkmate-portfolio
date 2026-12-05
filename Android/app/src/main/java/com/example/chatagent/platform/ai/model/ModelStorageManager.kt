package com.example.chatagent.platform.ai.model

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.Flow
import java.io.File

object ModelStorageManager {
    private const val TAG = "ModelStorageManager"
    const val DEFAULT_MODEL_NAME = "qwen3-1.7b.gguf"
    private const val PREFS_NAME = "local_ai_model_prefs"
    private const val ACTIVE_MODEL_PATH_KEY = "active_model_path"
    private const val CONVERSATION_MODEL_PATH_KEY = "conversation_model_path"
    private const val EXTRACTION_MODEL_PATH_KEY = "extraction_model_path"
    private const val EMBEDDING_MODEL_PATH_KEY = "embedding_model_path"
    private const val TOOL_CALLING_MODEL_PATH_KEY = "tool_calling_model_path"
    private const val QUERY_EXTRACTOR_MODEL_PATH_KEY = "query_extractor_model_path"
    private const val CONVERSATION_MODEL_DISABLED_KEY = "conversation_model_disabled"
    private const val EXTRACTION_MODEL_DISABLED_KEY = "extraction_model_disabled"

    /** Compatibility delegates; file operations live in [ModelFileStorage]. */
    fun getExternalModelsDir(context: Context): File = ModelFileStorage.getExternalModelsDir(context)
    fun getInternalModelsDir(context: Context): File = ModelFileStorage.getInternalModelsDir(context)
    fun getAvailableModels(context: Context): List<File> = ModelFileStorage.getAvailableModels(context)

    /**
     * 기본 탑재/푸시된 모델(qwen3-1.7b.gguf) 또는 첫 번째 사용 가능한 GGUF 모델 반환
     */
    fun getActiveModelFile(context: Context): File? {
        return getConversationModelFile(context)
    }

    fun getConversationModelFile(context: Context): File? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(CONVERSATION_MODEL_DISABLED_KEY, false)) return null
        validInferenceModelFile(prefs.getString(CONVERSATION_MODEL_PATH_KEY, null))?.let { return it }

        // 기존 단일 모델 설정을 대화 모델 설정으로 자연스럽게 이전한다.
        validInferenceModelFile(prefs.getString(ACTIVE_MODEL_PATH_KEY, null))?.let { legacy ->
            setConversationModelFile(context, legacy)
            return legacy
        }

        return defaultModelFile(context)
    }

    fun getExtractionModelFile(context: Context): File? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(EXTRACTION_MODEL_DISABLED_KEY, false)) return null
        val savedPath = prefs
            .getString(EXTRACTION_MODEL_PATH_KEY, null)
        validInferenceModelFile(savedPath)?.let { return it }

        return ModelFileStorage.getAvailableInferenceModels(context).firstOrNull { file ->
            file.name.contains("qwen", ignoreCase = true)
        }
    }

    private const val PROJECTOR_PATH_KEY = "vision_projector_path"

    fun getProjectorFile(context: Context): File? {
        val path = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(PROJECTOR_PATH_KEY, null)
        if (path != null) return validModelFile(path)?.takeIf(ModelFileStorage::isVisionProjector)
        // 기존 테스트 화면으로 가져온 Gemma 프로젝터도 첫 실행부터 계속 사용한다.
        return getAvailableModels(context).firstOrNull {
            ModelFileStorage.isVisionProjector(it) && it.name.contains("gemma", ignoreCase = true)
        }
    }

    fun setProjectorFile(context: Context, file: File?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(PROJECTOR_PATH_KEY, file?.absolutePath).apply()
    }

    fun getEmbeddingModelFile(context: Context): File? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedPath = prefs.getString(EMBEDDING_MODEL_PATH_KEY, null)
        val file = validModelFile(savedPath)?.takeIf(ModelFileStorage::isEmbeddingModel)
        if (file == null && !savedPath.isNullOrBlank()) {
            // Older builds exposed mmproj files in the embedding picker.
            prefs.edit().remove(EMBEDDING_MODEL_PATH_KEY).apply()
        }
        return file
    }

    fun getQueryExtractorModelFile(context: Context): File? = validInferenceModelFile(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(QUERY_EXTRACTOR_MODEL_PATH_KEY, null)
    )

    fun getToolCallingModelFile(context: Context): File? = validInferenceModelFile(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(TOOL_CALLING_MODEL_PATH_KEY, null)
    )

    private fun defaultModelFile(context: Context): File? {
        val savedPath = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(ACTIVE_MODEL_PATH_KEY, null)
        validInferenceModelFile(savedPath)?.let { return it }

        val extDir = getExternalModelsDir(context)
        val defaultFile = File(extDir, DEFAULT_MODEL_NAME)
        if (defaultFile.exists() && defaultFile.length() > 0) {
            return defaultFile
        }

        val allModels = ModelFileStorage.getAvailableInferenceModels(context)
        return allModels.firstOrNull()
    }

    fun setActiveModelFile(context: Context, file: File) {
        setConversationModelFile(context, file)
    }

    fun setConversationModelFile(context: Context, file: File) {
        require(ModelFileStorage.isInferenceModel(file)) { "텍스트 생성 모델을 선택해주세요." }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CONVERSATION_MODEL_DISABLED_KEY, false)
            .putString(CONVERSATION_MODEL_PATH_KEY, file.absolutePath)
            .putString(ACTIVE_MODEL_PATH_KEY, file.absolutePath)
            .apply()
    }

    fun setExtractionModelFile(context: Context, file: File) {
        require(ModelFileStorage.isInferenceModel(file)) { "텍스트 생성 모델을 선택해주세요." }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(EXTRACTION_MODEL_DISABLED_KEY, false)
            .putString(EXTRACTION_MODEL_PATH_KEY, file.absolutePath)
            .apply()
    }

    fun setEmbeddingModelFile(context: Context, file: File) {
        require(ModelFileStorage.isEmbeddingModel(file)) { "임베딩 GGUF 모델을 선택해주세요." }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(EMBEDDING_MODEL_PATH_KEY, file.absolutePath)
            .apply()
    }

    fun setQueryExtractorModelFile(context: Context, file: File) {
        require(ModelFileStorage.isInferenceModel(file)) { "텍스트 생성 모델을 선택해주세요." }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(QUERY_EXTRACTOR_MODEL_PATH_KEY, file.absolutePath).apply()
    }

    fun clearQueryExtractorModel(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(QUERY_EXTRACTOR_MODEL_PATH_KEY).apply()
    }

    fun setToolCallingModelFile(context: Context, file: File) {
        require(ModelFileStorage.isInferenceModel(file)) { "텍스트 생성 모델을 선택해주세요." }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(TOOL_CALLING_MODEL_PATH_KEY, file.absolutePath).apply()
    }

    fun clearToolCallingModel(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(TOOL_CALLING_MODEL_PATH_KEY).apply()
    }

    fun clearConversationModel(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(CONVERSATION_MODEL_DISABLED_KEY, true)
            .remove(CONVERSATION_MODEL_PATH_KEY)
            .remove(ACTIVE_MODEL_PATH_KEY)
            .apply()
    }

    fun clearExtractionModel(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(EXTRACTION_MODEL_DISABLED_KEY, true)
            .remove(EXTRACTION_MODEL_PATH_KEY)
            .apply()
    }

    fun clearEmbeddingModel(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(EMBEDDING_MODEL_PATH_KEY)
            .apply()
    }

    private fun validModelFile(path: String?): File? {
        if (path.isNullOrBlank()) return null
        return File(path).takeIf { candidate ->
            candidate.isFile && candidate.length() > 0L && candidate.extension.equals("gguf", true)
        }
    }

    private fun validInferenceModelFile(path: String?): File? =
        validModelFile(path)?.takeIf(ModelFileStorage::isInferenceModel)

    fun getDisplayName(context: Context, uri: Uri): String = ModelFileStorage.getDisplayName(context, uri)

    suspend fun copyModelFromUri(
        context: Context,
        sourceUri: Uri,
        targetFileName: String,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = ModelFileStorage.copyModelFromUri(context, sourceUri, targetFileName, onProgress)

    fun downloadModel(
        context: Context,
        downloadUrl: String,
        targetFileName: String
    ): Flow<Float> = ModelFileStorage.downloadModel(context, downloadUrl, targetFileName)
}
