package com.example.chatagent.platform.ai.runtime

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.nehuatl.llamacpp.LlamaAndroid

sealed interface EngineStatus {
    object Unloaded : EngineStatus
    data class Loading(val modelName: String) : EngineStatus
    data class Ready(val modelName: String) : EngineStatus
    data class Generating(val partialText: String) : EngineStatus
    data class Error(val message: String) : EngineStatus
}

/** llama.cpp generation runtime. GGUF files are memory-mapped to keep model memory reclaimable. */
class LlamaEngineManager private constructor(private val context: Context) : InferenceEngine {
    private sealed interface NativeEvent {
        data class Token(val text: String) : NativeEvent
        data class Done(val durationMs: Long, val metrics: NativeInferenceMetrics?) : NativeEvent
        data class Error(val message: String, val metrics: NativeInferenceMetrics? = null) : NativeEvent
    }

    private val engineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val llama = LlamaAndroid(context.contentResolver)
    private val nativeEvents = MutableSharedFlow<NativeEvent>(extraBufferCapacity = 512)
    private val lifecycleMutex = Mutex()
    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Unloaded)
    override val status: StateFlow<EngineStatus> = _status.asStateFlow()
    @Volatile override var lastNativeMetrics: NativeInferenceMetrics? = null
        private set

    private var contextId: Int? = null
    private var activeModelName = ""
    private var loadedModelPath: String? = null
    private var loadedMmprojPath: String? = null
    private var onTokenCallback: ((String) -> Unit)? = null
    private var onDoneCallback: ((String, Int, Long) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null
    private var accumulatedText = ""
    private var generatedTokens = 0
    private var activeImagePrediction = false
    private val latestPrediction = AtomicReference<NativePredictionCancellation?>(null)

    init {
        // 완료 이벤트가 엔진 잠금을 반환하므로 첫 요청 전에 구독을 등록한다.
        engineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            nativeEvents.collect { event ->
                when (event) {
                    is NativeEvent.Token -> if (_status.value is EngineStatus.Generating) {
                        accumulatedText += event.text
                        generatedTokens++
                        _status.value = EngineStatus.Generating(accumulatedText)
                        onTokenCallback?.invoke(event.text)
                    }
                    is NativeEvent.Done -> {
                        lastNativeMetrics = event.metrics
                        _status.value = EngineStatus.Ready(activeModelName)
                        if (activeImagePrediction && generatedTokens == 0 && accumulatedText.isBlank()) {
                            val failure = if (loadedMmprojPath == null) VisionInferenceFailure.VISION_UNSUPPORTED
                                else VisionInferenceFailure.IMAGE_INFERENCE_FAILURE
                            Log.e(TAG, "${failure.logCode}: native returned an empty image completion")
                            val callback = onErrorCallback
                            clearCallbacks()
                            callback?.invoke("이미지 추론이 빈 응답으로 끝났습니다. 모델과 mmproj 파일을 확인해주세요.")
                        } else {
                            val callback = onDoneCallback
                            val text = accumulatedText
                            val count = event.metrics?.outputTokens ?: generatedTokens
                            clearCallbacks()
                            callback?.invoke(text, count, event.durationMs)
                        }
                    }
                    is NativeEvent.Error -> {
                        lastNativeMetrics = event.metrics
                        _status.value = if (contextId != null) EngineStatus.Ready(activeModelName)
                            else EngineStatus.Error(event.message)
                        val callback = onErrorCallback
                        clearCallbacks()
                        callback?.invoke(event.message)
                    }
                }
            }
        }
    }

    override fun loadModel(file: File, onLoaded: (Boolean) -> Unit) {
        loadModelInternal(file, null, onLoaded)
    }

    private fun loadModelInternal(file: File, mmproj: File?, onLoaded: (Boolean) -> Unit) {
        if (!file.isFile || file.length() == 0L) {
            _status.value = EngineStatus.Error("모델 파일을 찾을 수 없습니다: ${file.absolutePath}")
            onLoaded(false)
            return
        }
        engineScope.launch {
            lifecycleMutex.withLock {
                if (loadedModelPath == file.absolutePath && loadedMmprojPath == mmproj?.absolutePath &&
                    contextId != null && _status.value is EngineStatus.Ready
                ) {
                    onLoaded(true)
                    return@withLock
                }
                activeModelName = file.name
                _status.value = EngineStatus.Loading(activeModelName)
                releaseContextUnlocked()
                val loadStartedAt = System.nanoTime()
                runCatching {
                    startEngine(Uri.fromFile(file), DEFAULT_CONTEXT_LENGTH, mmproj?.let(Uri::fromFile))
                }.onSuccess { id ->
                    contextId = id
                    loadedModelPath = file.absolutePath
                    loadedMmprojPath = mmproj?.absolutePath
                    _status.value = EngineStatus.Ready(activeModelName)
                    Log.i(TAG, "Model mapped: ${file.name}, contextId=$id, loadMs=${(System.nanoTime() - loadStartedAt) / 1_000_000}")
                    onLoaded(true)
                }.onFailure { error ->
                    _status.value = EngineStatus.Error("모델 로드 실패: ${error.message}")
                    Log.e(TAG, "MODEL_LOAD_FAILED name=${file.name} path=${file.absolutePath} bytes=${file.length()} context=$DEFAULT_CONTEXT_LENGTH mmap=true", error)
                    onLoaded(false)
                }
            }
        }
    }

    private fun startEngine(modelUri: Uri, contextLength: Int, mmprojUri: Uri?): Int {
        val detached = ArrayList<Int>(2)
        try {
            val modelFd = context.contentResolver.openFileDescriptor(modelUri, "r")
                ?.detachFd()?.also(detached::add)
                ?: error("모델 파일 descriptor를 열 수 없습니다.")
            val params = mutableMapOf<String, Any>(
                "model" to modelUri.toString(),
                "model_fd" to modelFd,
                "use_mmap" to true,
                "use_mlock" to false,
                "n_ctx" to contextLength,
                "embedding" to false,
                "n_batch" to 512,
                "n_threads" to 0,
                "n_gpu_layers" to 0,
                "vocab_only" to false,
                "lora" to "",
                "lora_scaled" to 1.0,
                "rope_freq_base" to 0.0,
                "rope_freq_scale" to 0.0
            )
            mmprojUri?.let { uri ->
                val fd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?.detachFd()?.also(detached::add)
                    ?: error("mmproj descriptor를 열 수 없습니다.")
                params["mmproj_fd"] = fd
            }
            Log.i(TAG, "MODEL_LOAD_START uri=$modelUri context=$contextLength mmap=true projector=$mmprojUri")
            // Ownership transfers at the call boundary, including failed initialization.
            // A failed native load may already have closed the fd and reused its number.
            // Re-adopting it here can abort the process through Android fdsan.
            detached.clear()
            val result = llama.startEngine(params) { token -> nativeEvents.tryEmit(NativeEvent.Token(token)) }
                ?: error("llama.cpp context 생성 실패. Logcat의 RNLlama 로그를 확인해주세요. 모델=$modelUri")
            val id = (result["contextId"] as? Number)?.toInt()
                ?: error("llama.cpp contextId가 없습니다.")
            return id
        } finally {
            detached.forEach { fd -> runCatching { ParcelFileDescriptor.adoptFd(fd).close() } }
        }
    }

    override fun isModelLoaded(file: File): Boolean =
        loadedModelPath == file.absolutePath && contextId != null && _status.value is EngineStatus.Ready

    override suspend fun loadModelAwait(file: File): Result<Unit> {
        if (isModelLoaded(file)) return Result.success(Unit)
        return suspendCancellableCoroutine { continuation ->
            loadModel(file) { success ->
                if (continuation.isActive) continuation.resume(
                    if (success) Result.success(Unit)
                    else Result.failure(IllegalStateException(
                        (_status.value as? EngineStatus.Error)?.message ?: "모델 로드 실패: ${file.name}"
                    ))
                )
            }
        }
    }

    override suspend fun loadVisionModelAwait(file: File, projector: File): Result<Unit> {
        val mmproj = projector
        if (!mmproj.isFile || mmproj.length() == 0L) {
            return Result.failure(IllegalArgumentException("mmproj GGUF 파일을 읽을 수 없습니다."))
        }
        if (loadedModelPath == file.absolutePath && loadedMmprojPath == mmproj.absolutePath &&
            contextId != null && _status.value is EngineStatus.Ready
        ) return Result.success(Unit)
        return suspendCancellableCoroutine { continuation ->
            loadModelInternal(file, mmproj) { success ->
                if (continuation.isActive) continuation.resume(
                    if (success) Result.success(Unit)
                    else Result.failure(IllegalStateException("멀티모달 모델 로드 실패: ${file.name}, ${mmproj.name}"))
                )
            }
        }
    }

    fun loadModelFromUri(uri: Uri, displayName: String, onLoaded: (Boolean) -> Unit = {}) {
        engineScope.launch {
            lifecycleMutex.withLock {
                activeModelName = displayName
                _status.value = EngineStatus.Loading(activeModelName)
                releaseContextUnlocked()
                runCatching { startEngine(uri, DEFAULT_CONTEXT_LENGTH, null) }
                    .onSuccess { id ->
                        contextId = id
                        loadedModelPath = null
                        loadedMmprojPath = null
                        _status.value = EngineStatus.Ready(activeModelName)
                        onLoaded(true)
                    }
                    .onFailure { error ->
                        _status.value = EngineStatus.Error("URI 로드 실패: ${error.message}")
                        onLoaded(false)
                    }
            }
        }
    }

    override fun predict(
        prompt: String,
        onToken: (String) -> Unit,
        onDone: (String, Int, Long) -> Unit,
        onError: (String) -> Unit
    ) = predictInternal(prompt, null, onToken, onDone, onError)

    override fun predictJson(
        prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit
    ) = predictInternal(prompt, null, onToken, onDone, onError, jsonOutput = true)

    override fun predictToolCall(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        predictInternal(prompt, null, onToken, onDone, onError, jsonOutput = true, toolCall = true)

    override fun predictContextPlan(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        predictInternal(prompt, null, onToken, onDone, onError, jsonOutput = true, contextPlan = true)

    override fun predictWithImage(
        prompt: String,
        imagePath: String,
        onToken: (String) -> Unit,
        onDone: (String, Int, Long) -> Unit,
        onError: (String) -> Unit
    ) {
        val imageUri = runCatching {
            val imageFile = File(imagePath).canonicalFile
            require(imageFile.isAbsolute && imageFile.isFile && imageFile.length() > 0L) {
                "이미지 파일이 없거나 비어 있습니다."
            }
            Uri.fromFile(imageFile)
        }.getOrElse { error ->
            Log.e(TAG, "${VisionInferenceFailure.IMAGE_PATH_DELIVERY_FAILURE.logCode}: ${error.message}", error)
            onError("이미지 경로 전달 실패: ${error.message}")
            return
        }
        predictInternal(prompt, imageUri, onToken, onDone, onError)
    }

    private fun predictInternal(
        prompt: String,
        imageUri: Uri?,
        onToken: (String) -> Unit,
        onDone: (String, Int, Long) -> Unit,
        onError: (String) -> Unit,
        jsonOutput: Boolean = false,
        toolCall: Boolean = false,
        contextPlan: Boolean = false
    ) {
        // 접수한 요청은 엔진 스레드가 시작하기 전에도 취소할 수 있어야 한다.
        val cancellation = NativePredictionCancellation()
        latestPrediction.set(cancellation)
        engineScope.launch {
            lifecycleMutex.lock()
            val completed = AtomicBoolean(false)
            fun finish(block: () -> Unit) {
                if (completed.compareAndSet(false, true)) {
                    latestPrediction.compareAndSet(cancellation, null)
                    lifecycleMutex.unlock()
                    block()
                }
            }
            lastNativeMetrics = null
            if (cancellation.requested) {
                finish { onError("추론이 취소되었습니다.") }
                return@launch
            }
            val id = contextId
            if (id == null || _status.value !is EngineStatus.Ready) {
                finish { onError("모델이 로드되지 않았습니다. 현재 상태: ${_status.value}") }
                return@launch
            }
            onTokenCallback = onToken
            onDoneCallback = { text, count, duration -> finish { onDone(text, count, duration) } }
            onErrorCallback = { message -> finish { onError(message) } }
            activeImagePrediction = imageUri != null
            accumulatedText = ""
            generatedTokens = 0
            _status.value = EngineStatus.Generating("")
            val detachedImageFds = ArrayList<Int>(1)
            var requestMetrics: NativeInferenceMetrics? = null
            try {
                val params = mutableMapOf<String, Any>(
                    "prompt" to prompt,
                    "emit_partial_completion" to true
                )
                if (jsonOutput) {
                    params["grammar"] = if (contextPlan) ContextPlanGrammar.value else if (toolCall) ToolCallGrammar.value else JsonOutputGrammar.value
                    if (toolCall || contextPlan) params["n_predict"] = if (contextPlan) 256 else 384
                    params["temperature"] = 0.0
                }
                imageUri?.let { uri ->
                    val fd = context.contentResolver.openFileDescriptor(uri, "r")
                        ?.detachFd()?.also(detachedImageFds::add)
                        ?: error("이미지 descriptor를 열 수 없습니다.")
                    params["image_fds"] = listOf(fd)
                }
                val inputTokens = (llama.tokenize(id, prompt).first()["tokens"] as? List<*>)?.size
                Log.d(TAG, "Inference inputTokens=$inputTokens contextLimit=$DEFAULT_CONTEXT_LENGTH")
                require(inputTokens == null || inputTokens < DEFAULT_CONTEXT_LENGTH - 256) {
                    "모델 입력이 너무 깁니다 ($inputTokens tokens, context=$DEFAULT_CONTEXT_LENGTH). 입력이나 추출 프롬프트를 줄여주세요."
                }
                val startedAt = System.nanoTime()
                val completion = cancellation.run(stopNative = {
                    try {
                        llama.stopCompletion(id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not interrupt native prediction", error)
                    }
                }) {
                    llama.launchCompletion(id, params)?.also {
                        detachedImageFds.clear() // Native runtime consumed successful image descriptors.
                    }
                }
                checkNotNull(completion) { "모델 실행이 결과 없이 종료되었습니다." }
                val nativeMetrics = NativeInferenceMetrics.fromCompletion(completion)
                requestMetrics = nativeMetrics
                val nativeError = completion["native_error"] as? String
                check(nativeError.isNullOrBlank()) { nativeError.orEmpty() }
                nativeEvents.emit(NativeEvent.Done((System.nanoTime() - startedAt) / 1_000_000, nativeMetrics))
            } catch (error: Throwable) {
                val message = error.message ?: "llama.cpp 추론 오류"
                if (imageUri != null) {
                    Log.e(TAG, "${VisionInferenceError.classify(message).logCode}: $message", error)
                } else Log.e(TAG, "Prediction failed", error)
                nativeEvents.emit(NativeEvent.Error(message, requestMetrics))
            } finally {
                detachedImageFds.forEach { fd -> runCatching { ParcelFileDescriptor.adoptFd(fd).close() } }
            }
        }
    }

    override fun stopPrediction() {
        latestPrediction.get()?.request()
    }

    fun release() {
        stopPrediction()
        engineScope.launch { releaseLoadedModelAwait() }
    }

    override suspend fun releaseLoadedModelAwait() = withContext(Dispatchers.Default) {
        lifecycleMutex.withLock {
            releaseContextUnlocked()
            _status.value = EngineStatus.Unloaded
        }
    }

    private fun releaseContextUnlocked() {
        contextId?.let { id ->
            runCatching { llama.releaseContext(id) }.onFailure { Log.w(TAG, "Context release failed", it) }
        }
        contextId = null
        loadedModelPath = null
        loadedMmprojPath = null
        clearCallbacks()
    }

    private fun clearCallbacks() {
        onTokenCallback = null
        onDoneCallback = null
        onErrorCallback = null
        activeImagePrediction = false
    }

    companion object {
        private const val TAG = "LlamaEngineManager"
        private const val DEFAULT_CONTEXT_LENGTH = 2048

        @Volatile private var instance: LlamaEngineManager? = null

        fun getInstance(context: Context): LlamaEngineManager = instance ?: synchronized(this) {
            instance ?: LlamaEngineManager(context.applicationContext).also { instance = it }
        }
    }
}
