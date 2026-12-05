package com.example.chatagent.platform.ai.runtime

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.nehuatl.llamacpp.LlamaAndroid
import java.io.File

/**
 * Embedding 전용 GGUF lifecycle.
 *
 * LlamaHelper는 chat용으로 embedding=false가 고정되어 있으므로, llamacpp-kotlin의
 * 저수준 LlamaAndroid를 사용해 embedding=true context를 별도로 만든다.
 * load/embed/unload는 하나의 Mutex로 직렬화한다.
 */
/** Android llama.cpp embedding runtime. */
class EmbeddingEngineManager private constructor(context: Context) : EmbeddingEngine {
    private val appContext = context.applicationContext
    private val llama = LlamaAndroid(appContext.contentResolver)
    private val lifecycleMutex = Mutex()

    private var contextId: Int? = null
    private var loadedModelPath: String? = null
    override val modelIdentity: String get() = loadedModelPath?.let {
        val file = File(it)
        "gguf:$it:${file.length()}:${file.lastModified()}:embedding-v2-full-input"
    } ?: "unloaded"

    override suspend fun loadModel(file: File, contextLength: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            lifecycleMutex.withLock {
                runCatching {
                    require(file.isFile) { "임베딩 모델을 찾을 수 없습니다: ${file.absolutePath}" }
                    if (loadedModelPath == file.absolutePath && contextId != null) return@runCatching

                    releaseUnlocked()
                    val modelUri = Uri.fromFile(file)
                    val modelPfd = appContext.contentResolver.openFileDescriptor(modelUri, "r")
                        ?: error("임베딩 모델 파일을 열 수 없습니다: ${file.absolutePath}")
                    val modelFd = modelPfd.detachFd()
                    val params = mapOf<String, Any>(
                        "model" to modelUri.toString(),
                        "model_fd" to modelFd,
                        "use_mmap" to false,
                        "use_mlock" to false,
                        "n_ctx" to contextLength,
                        "embedding" to true,
                        "n_batch" to 512,
                        "n_threads" to 0,
                        "n_gpu_layers" to 0,
                        "vocab_only" to false,
                        "lora" to "",
                        "lora_scaled" to 1.0,
                        "rope_freq_base" to 0.0,
                        "rope_freq_scale" to 0.0
                    )
                    val result = llama.startEngine(params) { }
                        ?: error("임베딩 context 생성에 실패했습니다: ${file.name}")
                    contextId = (result["contextId"] as? Number)?.toInt()
                        ?: error("임베딩 contextId가 없습니다: ${file.name}")
                    loadedModelPath = file.absolutePath
                    Log.i(TAG, "Embedding model loaded: ${file.name}, contextId=$contextId")
                }
            }
        }

    override suspend fun embed(text: String): Result<FloatArray> = withContext(Dispatchers.IO) {
        lifecycleMutex.withLock {
            runCatching {
                require(text.isNotBlank()) { "임베딩 대상 텍스트가 비어 있습니다." }
                val id = contextId ?: error("임베딩 모델이 로드되지 않았습니다.")
                val result = llama.embedding(id, text).single()
                val values = result["embedding"] ?: result["embeddings"]
                    ?: error("임베딩 결과 필드를 찾을 수 없습니다: ${result.keys}")
                when (values) {
                    is FloatArray -> values
                    is DoubleArray -> FloatArray(values.size) { index -> values[index].toFloat() }
                    is List<*> -> FloatArray(values.size) { index ->
                        (values[index] as? Number)?.toFloat()
                            ?: error("임베딩 벡터에 숫자가 아닌 값이 있습니다.")
                    }
                    else -> error("지원하지 않는 임베딩 결과 타입: ${values::class.java.name}")
                }
            }
        }
    }

    override suspend fun unload() {
        withContext(Dispatchers.IO) {
            lifecycleMutex.withLock { releaseUnlocked() }
        }
    }

    override fun isLoaded(file: File?): Boolean =
        contextId != null && (file == null || loadedModelPath == file.absolutePath)

    private fun releaseUnlocked() {
        contextId?.let { id ->
            runCatching { llama.releaseContext(id) }
                .onFailure { Log.w(TAG, "Embedding context release failed", it) }
        }
        contextId = null
        loadedModelPath = null
    }

    companion object {
        private const val TAG = "EmbeddingEngineManager"
        private const val DEFAULT_CONTEXT_LENGTH = 512

        @Volatile
        private var INSTANCE: EmbeddingEngineManager? = null

        fun getInstance(context: Context): EmbeddingEngineManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: EmbeddingEngineManager(context).also { INSTANCE = it }
            }
    }
}
