package com.example.chatagent.capability.music.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MoodCaptureBufferState(
    val activeKey: String? = null,
    val collectedSeconds: Float = 0f,
    val targetSeconds: Int = 0,
    val isCollecting: Boolean = false
)

/** Holds only the currently scheduled YAMNet mood window; no PCM is written to disk. */
object MoodCaptureBuffer {
    private const val SAMPLE_RATE = PlaybackCaptureState.SAMPLE_RATE
    private const val MAX_SECONDS = 20
    private const val MAX_SAMPLES = SAMPLE_RATE * MAX_SECONDS
    private val lock = Any()
    private var pcm: ShortArray? = null
    private var size = 0
    private var targetSamples = 0
    private var activeKey: String? = null
    private var collecting = false
    private val _state = MutableStateFlow(MoodCaptureBufferState())
    val state: StateFlow<MoodCaptureBufferState> = _state.asStateFlow()

    fun restart(key: String, seconds: Int, shouldCollect: Boolean) = synchronized(lock) {
        val boundedSeconds = seconds.coerceIn(1, MAX_SECONDS)
        pcm = null
        size = 0
        targetSamples = boundedSeconds * SAMPLE_RATE
        activeKey = key
        collecting = shouldCollect
        publishLocked()
    }

    fun setCollecting(value: Boolean) = synchronized(lock) {
        collecting = value && size < targetSamples
        publishLocked()
    }

    fun append(samples: ShortArray, count: Int) = synchronized(lock) {
        if (!collecting || count <= 0 || targetSamples <= 0) return@synchronized
        val target = pcm ?: ShortArray(MAX_SAMPLES).also { pcm = it }
        val copyCount = minOf(count, targetSamples - size)
        if (copyCount <= 0) return@synchronized
        samples.copyInto(target, destinationOffset = size, endIndex = copyCount)
        size += copyCount
        if (size >= targetSamples) collecting = false
        publishLocked()
    }

    fun copyCompleted(): ShortArray? = synchronized(lock) {
        val source = pcm ?: return@synchronized null
        if (targetSamples <= 0 || size < targetSamples) return@synchronized null
        source.copyOf(targetSamples)
    }

    fun release() = synchronized(lock) {
        pcm = null
        size = 0
        targetSamples = 0
        activeKey = null
        collecting = false
        publishLocked()
    }

    private fun publishLocked() {
        _state.value = MoodCaptureBufferState(
            activeKey = activeKey,
            collectedSeconds = size.toFloat() / SAMPLE_RATE,
            targetSeconds = targetSamples / SAMPLE_RATE,
            isCollecting = collecting
        )
    }
}
