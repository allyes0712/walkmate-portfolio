package com.example.chatagent.feature.walking

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.walking.data.WalkCheckpointStore
import com.example.chatagent.feature.walking.domain.WalkState
import com.google.android.gms.maps.model.LatLng
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WalkCheckpointRecoveryTest {
    @Test
    fun checkpointRestoresPausedWalkWithoutCreatingCompletedHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = HistoryRepository.getInstance(context)
        val store = WalkCheckpointStore(context)
        val id = UUID.randomUUID().toString()
        val startedAtMillis = System.currentTimeMillis() - 312_000L
        val route = listOf(LatLng(37.5, 127.0), LatLng(37.5001, 127.0001))
        val timings = listOf(
            RoutePointTiming(1_700_000_000_000L, 100_000L, 1.2f, 4f),
            RoutePointTiming(1_700_000_002_000L, 102_000L, 1.5f, 5f)
        )
        try {
            store.save(
                WalkState(
                    recordId = id,
                    isTrackingActive = true,
                    startedAtMillis = startedAtMillis,
                    durationSeconds = 312L,
                    totalDistanceMeters = 42f,
                    liveStepCount = 78L,
                    routePoints = route,
                    routePointTimings = timings,
                    memo = "테스트 산책"
                )
            )
            val recovered = store.recoverIfNeeded(repository)
            assertNotNull(recovered)
            recovered!!
            assertEquals(id, recovered.recordId)
            assertEquals(startedAtMillis, recovered.startedAtMillis)
            assertEquals(312L, recovered.durationSeconds)
            assertEquals(route, recovered.routePoints)
            assertEquals(timings, recovered.routePointTimings)
            assertEquals(42f, recovered.totalDistanceMeters, 0.001f)
            assertEquals(78L, recovered.liveStepCount)
            assertEquals("테스트 산책", recovered.memo)
            assertTrue(recovered.isTrackingActive)
            assertTrue(recovered.isPaused)
            assertTrue(recovered.needsResumeConfirmation)
            assertFalse(repository.getAllRecords().any { it.id == id })
            assertEquals(id, store.recoverIfNeeded(repository)?.recordId)
            store.clear(id)
            assertNull(store.recoverIfNeeded(repository))
        } finally {
            repository.deleteRecord(id)
            store.clear(id)
        }
    }
}
