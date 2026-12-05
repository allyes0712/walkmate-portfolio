package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.SerializedModelRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SerializedModelRuntimeTest {
    @Test fun closeWaitsForRunningInference() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closeCount = AtomicInteger()
        val runtime = SerializedModelRuntime("model-test") { closeCount.incrementAndGet() }
        val result = async(Dispatchers.Default) {
            runtime.run {
                started.countDown()
                check(release.await(2, TimeUnit.SECONDS))
                7
            }
        }

        assertTrue(started.await(2, TimeUnit.SECONDS))
        runtime.close()
        assertEquals(0, closeCount.get())
        release.countDown()

        assertEquals(7, result.await())
        runtime.awaitClosed()
        assertEquals(1, closeCount.get())
    }

    @Test fun closeIsIdempotentAndRejectsNewInference() = runBlocking {
        val closeCount = AtomicInteger()
        val runtime = SerializedModelRuntime("model-test") { closeCount.incrementAndGet() }

        runtime.close()
        runtime.close()
        runtime.awaitClosed()

        assertEquals(1, closeCount.get())
        val error = runCatching { runtime.run { 1 } }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
    }

    @Test fun callerCancellationStopsAtNextCheckpoint() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val runtime = SerializedModelRuntime("model-test") {}
        val job = launch(Dispatchers.Default) {
            runtime.run { checkCancelled ->
                started.complete(Unit)
                try {
                    while (true) {
                        checkCancelled()
                        Thread.sleep(5L)
                    }
                } finally {
                    stopped.complete(Unit)
                }
            }
        }

        started.await()
        job.cancelAndJoin()
        stopped.await()
        runtime.close()
        runtime.awaitClosed()
        assertTrue(job.isCancelled)
    }
}
