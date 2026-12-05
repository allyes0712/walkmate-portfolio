package com.example.chatagent.feature.walking

import com.example.chatagent.feature.walking.domain.commitWalkFinish
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WalkFinishCommitTest {
    @Test fun failedPersistenceKeepsSessionAndCheckpointRetryable() = runTest {
        val events = mutableListOf<String>()
        try {
            commitWalkFinish("route", { events += "checkpoint" }, { error("Disk full") },
                { events += "stop" }, { events += "clear" })
            fail()
        } catch (_: IllegalStateException) { }
        assertEquals(listOf("checkpoint"), events)
        commitWalkFinish("route", { events += "checkpoint" }, { events += "persist" },
            { events += "stop" }, { events += "clear" })
        assertEquals(listOf("checkpoint", "checkpoint", "persist", "stop", "clear"), events)
    }
    @Test fun leavingScreenDuringSaveDoesNotStrandSession() = runTest {
        val disk = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val job = launch {
            commitWalkFinish("route", { events += "checkpoint" }, { disk.await(); events += "persist" },
                { events += "stop" }, { events += "clear" })
        }
        runCurrent()
        job.cancel()
        disk.complete(Unit)
        job.join()
        assertEquals(listOf("checkpoint", "persist", "stop", "clear"), events)
    }
}
