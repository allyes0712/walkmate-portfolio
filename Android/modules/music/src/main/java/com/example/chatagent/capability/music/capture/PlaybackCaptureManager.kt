package com.example.chatagent.capability.music.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

enum class CaptureStatus {
    IDLE,
    REQUESTING_PERMISSION,
    RUNNING,
    STOPPING,
    STOPPED,
    PERMISSION_DENIED,
    ERROR
}

data class PlaybackCaptureState(
    val status: CaptureStatus = CaptureStatus.IDLE,
    val captureSessionId: Long = 0L,
    val sampleRate: Int = SAMPLE_RATE,
    val rms: Float = 0f,
    val peak: Float = 0f,
    val capturedSeconds: Float = 0f,
    val bufferedSeconds: Float = 0f,
    val errorMessage: String? = null
) {
    val hasAnalysisWindow: Boolean
        get() = bufferedSeconds >= WINDOW_SECONDS

    companion object {
        const val SAMPLE_RATE = 48_000
        const val WINDOW_SECONDS = 10f
    }
}

/**
 * Process-local bridge between the foreground capture service and Activity-scoped analysis consumers.
 * PCM is retained only in this fixed-size in-memory ring buffer and is never written to disk.
 */
object PlaybackCaptureManager {
    private const val SAMPLE_RATE = PlaybackCaptureState.SAMPLE_RATE
    private const val WINDOW_SAMPLE_COUNT =
        (SAMPLE_RATE * PlaybackCaptureState.WINDOW_SECONDS).toInt()

    private val lock = Any()
    private val ringBuffer = ShortArray(WINDOW_SAMPLE_COUNT)
    private var writeIndex = 0
    private var bufferedSamples = 0
    private var totalCapturedSamples = 0L
    private var captureSessionId = 0L

    private val _state = MutableStateFlow(PlaybackCaptureState())
    val state: StateFlow<PlaybackCaptureState> = _state.asStateFlow()

    fun markPermissionRequestStarted() = synchronized(lock) {
        resetBufferLocked()
        _state.value = PlaybackCaptureState(status = CaptureStatus.REQUESTING_PERMISSION)
    }

    fun markPermissionDenied(message: String) = synchronized(lock) {
        _state.value = _state.value.copy(
            status = CaptureStatus.PERMISSION_DENIED,
            errorMessage = message
        )
    }

    fun markRunning() = synchronized(lock) {
        captureSessionId++
        _state.value = _state.value.copy(
            status = CaptureStatus.RUNNING,
            captureSessionId = captureSessionId,
            sampleRate = SAMPLE_RATE,
            errorMessage = null
        )
    }

    fun append(samples: ShortArray, count: Int) = synchronized(lock) {
        if (count <= 0) return@synchronized

        var sumSquares = 0.0
        var peakValue = 0
        for (index in 0 until count) {
            val sample = samples[index]
            ringBuffer[writeIndex] = sample
            writeIndex = (writeIndex + 1) % ringBuffer.size
            if (bufferedSamples < ringBuffer.size) bufferedSamples++

            val value = sample.toDouble()
            sumSquares += value * value
            peakValue = maxOf(peakValue, abs(sample.toInt()))
        }
        totalCapturedSamples += count

        _state.value = _state.value.copy(
            status = CaptureStatus.RUNNING,
            rms = (sqrt(sumSquares / count) / Short.MAX_VALUE).toFloat(),
            peak = (peakValue.toFloat() / Short.MAX_VALUE).coerceIn(0f, 1f),
            capturedSeconds = totalCapturedSamples.toFloat() / SAMPLE_RATE,
            bufferedSeconds = bufferedSamples.toFloat() / SAMPLE_RATE,
            errorMessage = null
        )
    }

    fun markStopped() = synchronized(lock) {
        if (_state.value.status != CaptureStatus.ERROR &&
            _state.value.status != CaptureStatus.PERMISSION_DENIED
        ) {
            _state.value = _state.value.copy(status = CaptureStatus.STOPPED)
        }
    }

    fun markStopping() = synchronized(lock) {
        if (_state.value.status == CaptureStatus.RUNNING) {
            _state.value = _state.value.copy(status = CaptureStatus.STOPPING)
        }
    }

    fun markError(message: String) = synchronized(lock) {
        _state.value = _state.value.copy(
            status = CaptureStatus.ERROR,
            errorMessage = message
        )
    }

    fun clear() = synchronized(lock) {
        val currentStatus = _state.value.status
        resetBufferLocked()
        _state.value = PlaybackCaptureState(
            captureSessionId = captureSessionId,
            status = if (currentStatus == CaptureStatus.RUNNING) {
                CaptureStatus.RUNNING
            } else {
                CaptureStatus.IDLE
            }
        )
    }

    fun copyAnalysisWindow(): ShortArray? = synchronized(lock) {
        if (bufferedSamples < ringBuffer.size) return@synchronized null

        ShortArray(ringBuffer.size).also { result ->
            for (index in result.indices) {
                result[index] = ringBuffer[(writeIndex + index) % ringBuffer.size]
            }
        }
    }

    private fun resetBufferLocked() {
        ringBuffer.fill(0)
        writeIndex = 0
        bufferedSamples = 0
        totalCapturedSamples = 0L
    }
}
