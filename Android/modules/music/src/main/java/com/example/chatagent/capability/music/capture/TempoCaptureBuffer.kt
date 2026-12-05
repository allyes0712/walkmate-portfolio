package com.example.chatagent.capability.music.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TempoCaptureBufferState(
    val activeKey: String? = null,
    val collectedSeconds: Float = 0f,
    val targetSeconds: Int = 60,
    val isCollecting: Boolean = false,
    val generation: Long = 0L
)

/** A bounded, PCM-only working buffer dedicated to one tempo estimation attempt. */
object TempoCaptureBuffer {
    const val MAX_SECONDS = 60
    private const val SAMPLE_RATE = PlaybackCaptureState.SAMPLE_RATE
    private const val MAX_SAMPLES = SAMPLE_RATE * MAX_SECONDS

    private val lock = Any()
    private var pcm: ShortArray? = null
    private var size = 0
    private var collecting = false
    private var generation = 0L
    private var activeKey: String? = null
    private var targetSeconds = 60
    private val _state = MutableStateFlow(TempoCaptureBufferState())
    val state: StateFlow<TempoCaptureBufferState> = _state.asStateFlow()

    fun restart(key: String, targetSeconds: Int, shouldCollect: Boolean) = synchronized(lock) {
        // Allocate lazily on the capture thread instead of zeroing a 60-second array on UI.
        pcm = null
        size = 0
        collecting = shouldCollect
        generation++
        activeKey = key
        this.targetSeconds = targetSeconds
        publishLocked()
    }

    fun setTargetSeconds(value: Int) = synchronized(lock) {
        targetSeconds = value.coerceIn(1, MAX_SECONDS)
        publishLocked()
    }

    fun setCollecting(value: Boolean) = synchronized(lock) {
        collecting = value && size < MAX_SAMPLES
        publishLocked()
    }

    fun append(samples: ShortArray, count: Int) = synchronized(lock) {
        if (!collecting || count <= 0) return@synchronized
        val target = pcm ?: ShortArray(MAX_SAMPLES).also { pcm = it }
        if (size >= target.size) return@synchronized
        val copyCount = minOf(count, target.size - size)
        samples.copyInto(target, destinationOffset = size, startIndex = 0, endIndex = copyCount)
        size += copyCount
        if (size >= target.size) collecting = false
        publishLocked()
    }

    fun copyUpTo(seconds: Int): ShortArray? = synchronized(lock) {
        val required = minOf(seconds, MAX_SECONDS) * SAMPLE_RATE
        val source = pcm ?: return@synchronized null
        if (size < required) return@synchronized null
        source.copyOf(required)
    }

    fun copyCollected(minimumSeconds: Int): ShortArray? = synchronized(lock) {
        val source = pcm ?: return@synchronized null
        if (size < minimumSeconds * SAMPLE_RATE) return@synchronized null
        source.copyOf(size)
    }

    fun release() = synchronized(lock) {
        pcm = null
        size = 0
        collecting = false
        generation++
        activeKey = null
        targetSeconds = 60
        publishLocked()
    }

    private fun publishLocked() {
        _state.value = TempoCaptureBufferState(
            activeKey = activeKey,
            collectedSeconds = size.toFloat() / SAMPLE_RATE,
            targetSeconds = targetSeconds,
            isCollecting = collecting,
            generation = generation
        )
    }
}
