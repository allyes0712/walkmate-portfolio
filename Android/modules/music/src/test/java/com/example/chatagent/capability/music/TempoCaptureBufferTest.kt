package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.capture.PlaybackCaptureState
import com.example.chatagent.capability.music.capture.TempoCaptureBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoCaptureBufferTest {
    private val sampleRate = PlaybackCaptureState.SAMPLE_RATE

    @After
    fun releaseBuffer() = TempoCaptureBuffer.release()

    @Test
    fun pausedChunksDoNotIncreaseCollectedAudio() {
        val oneSecond = ShortArray(sampleRate) { 1 }
        TempoCaptureBuffer.restart("test", 30, shouldCollect = true)
        TempoCaptureBuffer.append(oneSecond, oneSecond.size)
        TempoCaptureBuffer.setCollecting(false)
        TempoCaptureBuffer.append(oneSecond, oneSecond.size)

        assertEquals(1f, TempoCaptureBuffer.state.value.collectedSeconds, 0.001f)
    }

    @Test
    fun restartDropsPreviousUnconfirmedWindow() {
        val oneSecond = ShortArray(sampleRate) { 1 }
        TempoCaptureBuffer.restart("test", 30, shouldCollect = true)
        TempoCaptureBuffer.append(oneSecond, oneSecond.size)
        TempoCaptureBuffer.restart("test", 30, shouldCollect = true)

        assertEquals(0f, TempoCaptureBuffer.state.value.collectedSeconds, 0.001f)
        assertNull(TempoCaptureBuffer.copyUpTo(30))
        assertTrue(TempoCaptureBuffer.state.value.isCollecting)
    }

    @Test
    fun collectionCanStartAfterBeginningWhilePaused() {
        val oneSecond = ShortArray(sampleRate) { 1 }
        TempoCaptureBuffer.restart("paused", 30, shouldCollect = false)
        TempoCaptureBuffer.append(oneSecond, oneSecond.size)
        TempoCaptureBuffer.setCollecting(true)
        TempoCaptureBuffer.append(oneSecond, oneSecond.size)

        assertEquals(1f, TempoCaptureBuffer.state.value.collectedSeconds, 0.001f)
    }
}
