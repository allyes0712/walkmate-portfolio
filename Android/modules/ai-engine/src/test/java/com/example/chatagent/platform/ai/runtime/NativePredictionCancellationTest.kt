package com.example.chatagent.platform.ai.runtime

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativePredictionCancellationTest {
    @Test fun cancellationBeforeDispatchSkipsBothNativeCalls() = runBlocking {
        val cancellation = NativePredictionCancellation()
        cancellation.request()
        val result = runCatching {
            cancellation.run(stopNative = { error("unexpected stop") }) { error("unexpected completion") }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test fun completionWaitsForAnAlreadyDispatchedStop() = runBlocking {
        val cancellation = NativePredictionCancellation()
        val entered = CompletableDeferred<Unit>()
        val stopping = CompletableDeferred<Unit>()
        val stopFinished = AtomicBoolean()
        val releaseStop = CountDownLatch(1)
        val releaseCompletion = CountDownLatch(1)
        val prediction = async(Dispatchers.Default) {
            cancellation.run(stopNative = {
                stopping.complete(Unit)
                assertTrue(releaseStop.await(5, TimeUnit.SECONDS))
                stopFinished.set(true)
            }) {
                entered.complete(Unit)
                assertTrue(releaseCompletion.await(5, TimeUnit.SECONDS))
            }
        }
        try {
            withTimeout(5_000) {
                entered.await()
                cancellation.request()
                stopping.await()
                releaseCompletion.countDown()
                assertFalse(prediction.isCompleted)
                releaseStop.countDown()
                prediction.await()
                assertTrue(stopFinished.get())
            }
        } finally {
            releaseStop.countDown()
            releaseCompletion.countDown()
        }
    }
}
