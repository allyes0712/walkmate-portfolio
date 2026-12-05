package com.example.chatagent.feature.walking

import com.example.chatagent.feature.walking.domain.WalkLocationPolicy
import org.junit.Assert.*
import org.junit.Test

class WalkLocationPolicyTest {
    private val first = WalkLocationPolicy.Fix(37.0, 127.0, 5f, 100_000)
    @Test fun rejectsOldInaccurateAndInvalidFixes() {
        for (fix in listOf(first.copy(elapsedMillis = 1), first.copy(accuracyMeters = 100f),
            first.copy(accuracyMeters = Float.NaN), first.copy(latitude = Double.NaN), first.copy(longitude = 190.0))) {
            assertFalse(WalkLocationPolicy.evaluate(null, fix, 100_000).display)
        }
    }
    @Test fun rejectsOutOfOrderAndTeleport() {
        assertFalse(WalkLocationPolicy.evaluate(first, first.copy(elapsedMillis = 99_000), 102_000).display)
        assertFalse(WalkLocationPolicy.evaluate(first, first.copy(latitude = 38.0, elapsedMillis = 102_000), 102_000).record)
    }
    @Test fun jitterCanUpdateDisplayWithoutInflatingDistance() {
        val result = WalkLocationPolicy.evaluate(first, first.copy(latitude = 37.000005, elapsedMillis = 102_000), 102_000)
        assertTrue(result.display)
        assertFalse(result.record)
        assertEquals(0f, result.distanceMeters)
    }
    @Test fun plausibleMovementAddsDistance() {
        val result = WalkLocationPolicy.evaluate(first, first.copy(latitude = 37.00005, elapsedMillis = 104_000), 104_000)
        assertTrue(result.record)
        assertTrue(result.distanceMeters in 5f..6f)
    }
    @Test fun gapEstablishesBaselineWithoutChargingMissingDistance() {
        val result = WalkLocationPolicy.evaluate(first, first.copy(latitude = 37.01, elapsedMillis = 180_000), 180_000)
        assertTrue(result.record)
        assertEquals(0f, result.distanceMeters)
    }
    @Test fun vehicleSpeedIsRecordedAfterLocationGapWithoutChargingMissingDistance() {
        val fastFix = first.copy(latitude = 37.01, elapsedMillis = 180_000, speedMps = 12f)
        val result = WalkLocationPolicy.evaluate(first, fastFix, 180_000)
        assertTrue(result.record)
        assertEquals(0f, result.distanceMeters)
    }
    @Test fun trainSpeedIsRecorded() {
        val trainFix = first.copy(latitude = 37.00054, elapsedMillis = 102_000, speedMps = 30f)
        assertTrue(WalkLocationPolicy.evaluate(first, trainFix, 102_000).record)
    }
    @Test fun vehicleDisplacementIsRecordedWhenGpsSpeedIsMissing() {
        val fastFix = first.copy(latitude = 37.0005, elapsedMillis = 102_000)
        val result = WalkLocationPolicy.evaluate(first, fastFix, 102_000)
        assertTrue(result.record)
    }
    @Test fun implausibleGpsSpeedAndSensorMismatchAreRejected() {
        val impossibleSpeed = first.copy(elapsedMillis = 102_000, speedMps = 150f)
        assertTrue(WalkLocationPolicy.evaluate(first, impossibleSpeed, 102_000).implausibleMotion)
        val jump = first.copy(latitude = 37.001, elapsedMillis = 102_000, speedMps = 1f)
        assertTrue(WalkLocationPolicy.evaluate(first, jump, 102_000).implausibleMotion)
    }
    @Test fun briskWalkingSpeedStillRecords() {
        val walkingFix = first.copy(latitude = 37.00005, elapsedMillis = 102_000, speedMps = 2.8f)
        assertTrue(WalkLocationPolicy.evaluate(first, walkingFix, 102_000).record)
    }
}
