package com.example.chatagent.feature.walking

import com.example.chatagent.feature.walking.domain.WalkSessionLifecycle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkSessionLifecycleTest {
    @Test
    fun `one active session can be claimed for finish only once`() {
        val lifecycle = WalkSessionLifecycle()

        val first = lifecycle.tryStart()
        assertTrue(first != null)
        assertEquals(null, lifecycle.tryStart())
        assertTrue(lifecycle.tryClaimFinish(first))
        assertFalse(lifecycle.tryClaimFinish(first))
        val second = lifecycle.tryStart()
        assertTrue(second != null)
        assertFalse(lifecycle.tryClaimFinish(first))
        assertTrue(lifecycle.tryClaimFinish(second))
    }

    @Test
    fun `concurrent finish requests have one winner`() {
        val lifecycle = WalkSessionLifecycle()
        val sessionId = lifecycle.tryStart()
        assertTrue(sessionId != null)
        val executor = Executors.newFixedThreadPool(8)
        val ready = CountDownLatch(8)
        val fire = CountDownLatch(1)
        val done = CountDownLatch(8)
        val winners = AtomicInteger()

        repeat(8) {
            executor.execute {
                ready.countDown()
                fire.await()
                if (lifecycle.tryClaimFinish(sessionId)) winners.incrementAndGet()
                done.countDown()
            }
        }

        assertTrue(ready.await(2, TimeUnit.SECONDS))
        fire.countDown()
        assertTrue(done.await(2, TimeUnit.SECONDS))
        executor.shutdownNow()
        assertEquals(1, winners.get())
    }
}
