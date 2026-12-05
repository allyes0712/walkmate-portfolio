package com.example.chatagent.capability.music.analysis

import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.PlaybackCaptureState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class YamnetUiSnapshot(
    val status: YamnetAnalysisStatus = YamnetAnalysisStatus.INPUT_INSUFFICIENT,
    val result: YamnetAnalysisResult? = null,
    val lastTrigger: AnalysisTrigger? = null,
    val automaticCount: Int = 0,
    val errorMessage: String? = null,
    val modelFailed: Boolean = false
)

data class YamnetAnalysisRequest(
    val media: CurrentMediaInfo,
    val captureSessionId: Long,
    val trigger: AnalysisTrigger,
    val moodWindow: MoodAnalysisWindow?,
    val songElapsedMs: Long,
    val pcmProvider: suspend () -> ShortArray?
)

/** Owns YAMNet inference cancellation, stale-result protection and persistence. */
class YamnetAnalysisCoordinator(
    private val scope: CoroutineScope,
    private val classifier: PlaybackAudioClassifier,
    private val ensureSession: suspend (CurrentMediaInfo, Long) -> String?,
    private val appendAnalysis: suspend (
        sessionId: String,
        result: YamnetAnalysisResult,
        trigger: AnalysisTrigger,
        moodWindow: MoodAnalysisWindow?,
        analyzedAtEpochMs: Long,
        songElapsedMs: Long
    ) -> Unit,
    private val onStorageMessage: suspend (String) -> Unit,
    private val onScheduledCompleted: () -> Unit,
    private val wallClockNow: () -> Long = System::currentTimeMillis,
    private val analysisAllowed: () -> Boolean = { true }
) {
    private val mutableState = MutableStateFlow(YamnetUiSnapshot())
    val state = mutableState.asStateFlow()

    private var job: Job? = null
    private var generation = 0L

    val isBusy: Boolean get() = job?.isActive == true

    fun updateCaptureAvailability(hasAnalysisWindow: Boolean) {
        mutableState.update { current ->
            if (current.status in setOf(
                    YamnetAnalysisStatus.RUNNING,
                    YamnetAnalysisStatus.COMPLETE,
                    YamnetAnalysisStatus.FAILED
                )
            ) current
            else current.copy(
                status = if (hasAnalysisWindow) YamnetAnalysisStatus.READY
                else YamnetAnalysisStatus.INPUT_INSUFFICIENT
            )
        }
    }

    fun analyze(request: YamnetAnalysisRequest) {
        if (isBusy || !analysisAllowed()) return
        val currentGeneration = ++generation
        job = scope.launch {
            if (!analysisAllowed()) return@launch
            mutableState.update {
                it.copy(
                    status = YamnetAnalysisStatus.RUNNING,
                    result = null,
                    errorMessage = null,
                    modelFailed = false
                )
            }
            try {
                val sessionId = ensureSession(request.media, request.captureSessionId)
                    ?: error("No writable walk session; analysis was not started")
                val pcm = request.pcmProvider()
                    ?: error("Scheduled PCM window is no longer available")
                val result = classifier.classify(pcm, PlaybackCaptureState.SAMPLE_RATE)
                if (currentGeneration != generation) return@launch
                val storageError = run {
                    runCatching {
                        appendAnalysis(
                            sessionId,
                            result,
                            request.trigger,
                            request.moodWindow,
                            wallClockNow(),
                            request.songElapsedMs
                        )
                    }.exceptionOrNull()
                }
                if (currentGeneration != generation) return@launch

                mutableState.update {
                    it.copy(
                        status = YamnetAnalysisStatus.COMPLETE,
                        result = result,
                        lastTrigger = request.trigger,
                        automaticCount = it.automaticCount +
                            if (request.trigger == AnalysisTrigger.AUTOMATIC) 1 else 0,
                        errorMessage = null
                    )
                }
                onStorageMessage(
                    if (storageError == null) "Analysis saved to the current track session"
                    else "Analysis completed, but saving failed: ${storageError.message}"
                )
                if (request.moodWindow != null && currentGeneration == generation) {
                    onScheduledCompleted()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (currentGeneration == generation) {
                    mutableState.update {
                        it.copy(
                            status = YamnetAnalysisStatus.FAILED,
                            errorMessage = error.message ?: "YAMNet inference failed",
                            modelFailed = true
                        )
                    }
                }
            }
        }
    }

    fun reset(resetAutomaticCount: Boolean) {
        generation++
        job?.cancel()
        mutableState.update {
            YamnetUiSnapshot(automaticCount = if (resetAutomaticCount) 0 else it.automaticCount)
        }
    }

    fun clear() = reset(resetAutomaticCount = false)

    fun close() {
        generation++
        job?.cancel()
    }
}
