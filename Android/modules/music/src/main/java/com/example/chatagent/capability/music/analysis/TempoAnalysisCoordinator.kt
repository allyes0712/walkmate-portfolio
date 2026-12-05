package com.example.chatagent.capability.music.analysis

import android.os.SystemClock
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.PlaybackCaptureState
import com.example.chatagent.capability.music.capture.TempoCaptureBuffer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.math.abs

data class TempoUiSnapshot(
    val status: TempoAnalysisStatus = TempoAnalysisStatus.IDLE,
    val collectedSeconds: Float = 0f,
    val targetSeconds: Int = 60,
    val bpm: Float? = null,
    val rawBpm: Float? = null,
    val analyzedSeconds: Float? = null,
    val confidence: Float? = null,
    val isConfident: Boolean? = null,
    val message: String? = null
)

/** Owns BeatThis capture, generation, cache and persistence lifecycle. */
class TempoAnalysisCoordinator(
    private val scope: CoroutineScope,
    private val estimator: TempoEstimator,
    private val activeSessionId: () -> String?,
    private val ensureSession: suspend (CurrentMediaInfo) -> String?,
    private val saveTempo: suspend (String, TempoAnalysisStatus, Float?, Float, Float, String?, String) -> Unit,
    private val onStorageMessage: suspend (String) -> Unit,
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime,
    private val processingDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val analysisAllowed: () -> Boolean = { true }
) {
    private val mutableState = MutableStateFlow(TempoUiSnapshot())
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var generation = 0L
    var activeKey: String? = null
        private set
    private var measurementId: String? = null
    private var targetSeconds = FIRST_WINDOW_SECONDS
    private var lastPlaybackPositionMs: Long? = null
    private var lastPositionObservedAtMs: Long? = null
    private var currentMedia = CurrentMediaInfo()
    private var captureRunning = false

    fun onMedia(media: CurrentMediaInfo, identity: String?, anonymousKey: String,
        captureRunning: Boolean, isPlaying: Boolean, wasPlaying: Boolean) {
        if (!analysisAllowed()) return
        currentMedia = media
        this.captureRunning = captureRunning
        if (wasPlaying && media.playbackState in setOf(PAUSED_STATE, STOPPED_STATE) &&
            state.value.status == TempoAnalysisStatus.COLLECTING
        ) finalizeInterrupted(if (media.playbackState == PAUSED_STATE) "PARTIAL_PAUSED" else "PARTIAL_TRACK_ENDED")

        val currentKey = activeKey
        when {
            identity != null && identity != currentKey && isPlaying -> begin(identity, captureRunning)
            currentKey == null && captureRunning -> begin(identity ?: anonymousKey, isPlaying || !media.hasMedia)
            identity == currentKey -> {
                detectSeek(media, isPlaying, wasPlaying)
                if (state.value.status == TempoAnalysisStatus.COLLECTING) TempoCaptureBuffer.setCollecting(captureRunning && isPlaying)
            }
            identity == null && currentKey != null -> {
                detectSeek(media, isPlaying, wasPlaying)
                if (state.value.status == TempoAnalysisStatus.COLLECTING) TempoCaptureBuffer.setCollecting(captureRunning && (isPlaying || !media.hasMedia))
            }
        }
        if (!isPlaying) TempoCaptureBuffer.setCollecting(false)
        lastPlaybackPositionMs = media.playbackPositionMs
        lastPositionObservedAtMs = elapsedNow()
    }

    fun onCaptureStarted(media: CurrentMediaInfo, captureSessionId: Long, identity: String?, mayCollect: Boolean) {
        if (!analysisAllowed()) return
        currentMedia = media
        captureRunning = true
        val existing = TempoCaptureBuffer.state.value.activeKey?.takeIf {
            it.startsWith("$captureSessionId|") || it == "capture:$captureSessionId"
        }
        begin(identity ?: existing ?: "capture:$captureSessionId", mayCollect)
    }

    fun onRecordingEnded() {
        captureRunning = false
        TempoCaptureBuffer.setCollecting(false)
        // An estimator already running owns its original session and may finish saving.
        if (job?.isActive != true) {
            TempoCaptureBuffer.release()
            mutableState.value = TempoUiSnapshot()
        }
    }

    fun onCaptureEnded() {
        if (!analysisAllowed()) {
            onRecordingEnded()
            return
        }
        captureRunning = false
        if (job?.isActive == true) return
        if (state.value.status !in setOf(TempoAnalysisStatus.COMPLETED, TempoAnalysisStatus.UNAVAILABLE)) {
            finalizeInterrupted("PARTIAL_CAPTURE_ENDED")
        }
    }

    fun onBufferProgress(collectedSeconds: Float) {
        if (state.value.status == TempoAnalysisStatus.COLLECTING) {
            mutableState.update { it.copy(collectedSeconds = collectedSeconds) }
        }
        if (state.value.status == TempoAnalysisStatus.COLLECTING && job?.isActive != true &&
            collectedSeconds + PROGRESS_EPSILON >= targetSeconds
        ) runAnalysis(targetSeconds, null)
    }

    fun reanalyze(identity: String?, anonymousKey: String, mayCollect: Boolean) {
        val key = activeKey ?: identity ?: anonymousKey
        TempoSessionMemoryCache.remove(key)
        begin(key, captureRunning && mayCollect, forceRestart = true)
    }

    fun clearForDeletedTrack() {
        activeKey?.let(TempoSessionMemoryCache::remove)
        TempoCaptureBuffer.release()
        generation++
        job?.cancel()
        activeKey = null
        measurementId = null
        mutableState.value = TempoUiSnapshot()
    }

    fun close() {
        generation++
        job?.cancel()
    }

    private fun detectSeek(media: CurrentMediaInfo, isPlaying: Boolean, wasPlaying: Boolean) {
        val current = media.playbackPositionMs ?: return
        val previous = lastPlaybackPositionMs ?: return
        val observedAt = lastPositionObservedAtMs ?: return
        if (!isPlaying || !wasPlaying || state.value.status !in
            setOf(TempoAnalysisStatus.COLLECTING, TempoAnalysisStatus.ANALYZING)) return
        val expected = ((elapsedNow() - observedAt) * media.playbackSpeed).toLong()
        if (abs((current - previous) - expected) >= SEEK_RESET_THRESHOLD_MS) {
            begin(checkNotNull(activeKey), captureRunning, forceRestart = true)
            mutableState.update { it.copy(message = "Seek detected; BPM collection restarted at the new position") }
        }
    }

    private fun begin(key: String, shouldCollect: Boolean, forceRestart: Boolean = false) {
        if (!analysisAllowed()) return
        generation++
        job?.cancel()
        activeKey = key
        targetSeconds = FIRST_WINDOW_SECONDS
        lastPlaybackPositionMs = currentMedia.playbackPositionMs
        lastPositionObservedAtMs = elapsedNow()
        val cached = TempoSessionMemoryCache.get(key)
        if (cached != null) {
            measurementId = cached.measurementId
            TempoCaptureBuffer.release()
            mutableState.value = TempoUiSnapshot(cached.status, cached.analyzedSeconds,
                cached.analyzedSeconds.toInt(), cached.bpm, cached.bpm, cached.analyzedSeconds,
                cached.confidence, cached.isConfident, cached.message)
            persist(cached.status, cached.bpm, cached.confidence, cached.analyzedSeconds, cached.message)
            return
        }
        val buffer = TempoCaptureBuffer.state.value
        if (!forceRestart && buffer.activeKey == key && buffer.collectedSeconds > 0f) {
            if (measurementId == null) measurementId = UUID.randomUUID().toString()
            targetSeconds = buffer.targetSeconds
            TempoCaptureBuffer.setCollecting(shouldCollect)
            mutableState.value = TempoUiSnapshot(TempoAnalysisStatus.COLLECTING, buffer.collectedSeconds,
                buffer.targetSeconds, message = "Resumed the in-memory BPM window for this capture session")
            onBufferProgress(buffer.collectedSeconds)
            return
        }
        measurementId = UUID.randomUUID().toString()
        TempoCaptureBuffer.restart(key, FIRST_WINDOW_SECONDS, shouldCollect)
        mutableState.value = TempoUiSnapshot(TempoAnalysisStatus.COLLECTING, targetSeconds = FIRST_WINDOW_SECONDS,
            message = if (shouldCollect) "Collecting from the current playback position" else "Waiting for playback")
    }

    private fun runAnalysis(requestedSeconds: Int, partialFlag: String?) {
        if (job?.isActive == true || !analysisAllowed()) return
        val mediaAtStart = currentMedia
        val sessionAtStart = activeSessionId()
        val currentGeneration = ++generation
        TempoCaptureBuffer.setCollecting(false)
        mutableState.update { it.copy(status = TempoAnalysisStatus.ANALYZING,
            message = partialFlag?.let { flag -> "$flag · analyzing the captured partial window" }
                ?: "Analyzing one $requestedSeconds-second captured playback window") }
        job = scope.launch {
            try {
                if (!analysisAllowed()) return@launch
                val sessionId = sessionAtStart ?: ensureSession(mediaAtStart)
                    ?: error("No writable walk session; analysis was not started")
                if (sessionId != null) {
                    saveTempo(sessionId, TempoAnalysisStatus.ANALYZING, null, 0f,
                        requestedSeconds.toFloat(), "Analyzing captured playback window", checkNotNull(measurementId))
                    onStorageMessage("60-second BPM window collected; analysis started")
                }
                val pcm = withContext(processingDispatcher) {
                    if (partialFlag == null) TempoCaptureBuffer.copyUpTo(requestedSeconds)
                    else TempoCaptureBuffer.copyCollected(MIN_PARTIAL_SECONDS)
                } ?: error("Tempo PCM window is no longer available")
                val raw = estimator.estimate(pcm, PlaybackCaptureState.SAMPLE_RATE)
                if (currentGeneration != generation) return@launch
                val estimate = if (partialFlag == null) raw else raw.copy(
                    uncertaintyMessage = listOfNotNull(partialFlag, raw.uncertaintyMessage).joinToString(" · "))
                finish(estimate, if (estimate.bpm != null) TempoAnalysisStatus.COMPLETED else TempoAnalysisStatus.UNAVAILABLE, sessionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (currentGeneration == generation) {
                    TempoCaptureBuffer.release()
                    mutableState.update { it.copy(status = TempoAnalysisStatus.FAILED, bpm = null,
                        rawBpm = null, isConfident = false, message = error.message ?: "BPM estimation failed") }
                }
            }
        }
    }

    private fun finalizeInterrupted(flag: String) {
        val collected = TempoCaptureBuffer.state.value.collectedSeconds
        if (collected + PROGRESS_EPSILON < MIN_PARTIAL_SECONDS) {
            finish(TempoEstimate(null, analyzedSeconds = collected, confidence = 0f, isConfident = false,
                uncertaintyMessage = "$flag · less than 30 seconds collected"), TempoAnalysisStatus.UNAVAILABLE)
        } else runAnalysis(collected.toInt(), flag)
    }

    private fun finish(estimate: TempoEstimate, status: TempoAnalysisStatus, sessionId: String? = null) {
        val bpm = estimate.bpm?.takeIf { status == TempoAnalysisStatus.COMPLETED }
        val message = if (status == TempoAnalysisStatus.UNAVAILABLE) {
            estimate.uncertaintyMessage ?: "No reliable tempo after 60 seconds"
        } else estimate.uncertaintyMessage
        activeKey?.let { key -> TempoSessionMemoryCache.put(key, CachedTempoResult(status, bpm,
            estimate.analyzedSeconds, estimate.confidence, message, estimate.isConfident, checkNotNull(measurementId))) }
        TempoCaptureBuffer.release()
        mutableState.value = TempoUiSnapshot(status, estimate.analyzedSeconds, estimate.analyzedSeconds.toInt(),
            bpm, estimate.rawBpm, estimate.analyzedSeconds, estimate.confidence, estimate.isConfident, message)
        persist(status, bpm, estimate.confidence, estimate.analyzedSeconds, message, sessionId)
    }

    private fun persist(status: TempoAnalysisStatus, bpm: Float?, confidence: Float, seconds: Float, message: String?, pinnedSessionId: String? = null) {
        val media = currentMedia
        val id = checkNotNull(measurementId)
        val originalSessionId = pinnedSessionId ?: activeSessionId().takeIf { analysisAllowed() }
        scope.launch {
            val sessionId = originalSessionId ?: if (analysisAllowed()) ensureSession(media) else null
            if (sessionId == null) {
                onStorageMessage("BPM completed, but no track session was writable")
                return@launch
            }
            val error = runCatching { saveTempo(sessionId, status, bpm, confidence, seconds, message, id) }.exceptionOrNull()
            onStorageMessage(if (error == null) "BPM result saved to the current track session" else "BPM result save failed: ${error.message}")
        }
    }

    companion object {
        private const val PAUSED_STATE = "PAUSED"
        private const val STOPPED_STATE = "STOPPED"
        private const val FIRST_WINDOW_SECONDS = 60
        private const val MIN_PARTIAL_SECONDS = 30
        private const val PROGRESS_EPSILON = 0.01f
        private const val SEEK_RESET_THRESHOLD_MS = 4_000L
    }
}
