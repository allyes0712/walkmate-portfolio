package com.example.chatagent.capability.ai.model

import android.content.Context
import android.net.Uri
import com.example.chatagent.platform.ai.model.ModelFileStorage
import com.example.chatagent.platform.ai.model.ModelStorageManager
import java.io.File

interface AiModelStore {
    fun getProjectorFile(): File?
    fun setProjectorFile(file: File?)
    fun getAvailableModels(): List<File>
    fun getConversationModelFile(): File?
    fun getExtractionModelFile(): File?
    fun getQueryExtractorModelFile(): File?
    fun getToolCallingModelFile(): File?
    fun getEmbeddingModelFile(): File?
    fun setConversationModelFile(file: File)
    fun setExtractionModelFile(file: File)
    fun setQueryExtractorModelFile(file: File)
    fun setToolCallingModelFile(file: File)
    fun setEmbeddingModelFile(file: File)
    fun clearConversationModel()
    fun clearExtractionModel()
    fun clearQueryExtractorModel()
    fun clearToolCallingModel()
    fun clearEmbeddingModel()
    fun getDisplayName(uri: Uri): String
    suspend fun copyModelFromUri(sourceUri: Uri, targetFileName: String, onProgress: (Float) -> Unit): Result<File>
    suspend fun deleteModel(file: File): Result<Unit>
}

class AndroidAiModelStore(context: Context) : AiModelStore {
    private val context = context.applicationContext
    override fun getProjectorFile() = ModelStorageManager.getProjectorFile(context)
    override fun setProjectorFile(file: File?) = ModelStorageManager.setProjectorFile(context, file)
    override fun getAvailableModels() = ModelFileStorage.getAvailableModels(context)
    override fun getConversationModelFile() = ModelStorageManager.getConversationModelFile(context)
    override fun getExtractionModelFile() = ModelStorageManager.getExtractionModelFile(context)
    override fun getQueryExtractorModelFile() = ModelStorageManager.getQueryExtractorModelFile(context)
    override fun getToolCallingModelFile() = ModelStorageManager.getToolCallingModelFile(context)
    override fun getEmbeddingModelFile() = ModelStorageManager.getEmbeddingModelFile(context)
    override fun setConversationModelFile(file: File) = ModelStorageManager.setConversationModelFile(context, file)
    override fun setExtractionModelFile(file: File) = ModelStorageManager.setExtractionModelFile(context, file)
    override fun setQueryExtractorModelFile(file: File) = ModelStorageManager.setQueryExtractorModelFile(context, file)
    override fun setToolCallingModelFile(file: File) = ModelStorageManager.setToolCallingModelFile(context, file)
    override fun setEmbeddingModelFile(file: File) = ModelStorageManager.setEmbeddingModelFile(context, file)
    override fun clearConversationModel() = ModelStorageManager.clearConversationModel(context)
    override fun clearExtractionModel() = ModelStorageManager.clearExtractionModel(context)
    override fun clearQueryExtractorModel() = ModelStorageManager.clearQueryExtractorModel(context)
    override fun clearToolCallingModel() = ModelStorageManager.clearToolCallingModel(context)
    override fun clearEmbeddingModel() = ModelStorageManager.clearEmbeddingModel(context)
    override fun getDisplayName(uri: Uri) = ModelFileStorage.getDisplayName(context, uri)
    override suspend fun copyModelFromUri(sourceUri: Uri, targetFileName: String, onProgress: (Float) -> Unit) =
        ModelFileStorage.copyModelFromUri(context, sourceUri, targetFileName, onProgress)
    override suspend fun deleteModel(file: File) = ModelFileStorage.deleteModel(context, file)
}
