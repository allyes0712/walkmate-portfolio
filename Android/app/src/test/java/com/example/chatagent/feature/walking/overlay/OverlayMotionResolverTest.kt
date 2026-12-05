package com.example.chatagent.feature.walking.overlay

import com.example.chatagent.feature.walking.domain.WalkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMotionResolverTest {
    @Test
    fun stationaryOrPausedWalkUsesIdleAnimation() {
        val resolver = OverlayMotionResolver()

        assertEquals(OverlayGait.IDLE, resolver.resolve(activeState(speed = 0f, moving = false)).gait)
        assertEquals(OverlayGait.IDLE, resolver.resolve(activeState(speed = 3f, paused = true)).gait)
    }

    @Test
    fun animationTempoIncreasesWithWalkingSpeed() {
        val slow = OverlayMotionResolver().resolve(activeState(speed = 0.6f))
        val fast = OverlayMotionResolver().resolve(activeState(speed = 1.9f))

        assertEquals(OverlayGait.WALK, slow.gait)
        assertEquals(OverlayGait.WALK, fast.gait)
        assertTrue(fast.playbackRate > slow.playbackRate)
    }

    @Test
    fun runningUsesSeparateGaitAndScalesItsTempo() {
        val moderateRun = OverlayMotionResolver().resolve(activeState(speed = 2.6f))
        val fastRun = OverlayMotionResolver().resolve(activeState(speed = 4.5f))

        assertEquals(OverlayGait.RUN, moderateRun.gait)
        assertEquals(OverlayGait.RUN, fastRun.gait)
        assertTrue(fastRun.playbackRate > moderateRun.playbackRate)
    }

    @Test
    fun runToWalkTransitionHasHysteresis() {
        val resolver = OverlayMotionResolver()
        assertEquals(OverlayGait.RUN, resolver.resolve(activeState(speed = 3f)).gait)

        repeat(3) { resolver.resolve(activeState(speed = 2.2f)) }
        assertEquals(OverlayGait.RUN, resolver.resolve(activeState(speed = 2.2f)).gait)

        repeat(4) { resolver.resolve(activeState(speed = 1.5f)) }
        assertEquals(OverlayGait.WALK, resolver.resolve(activeState(speed = 1.5f)).gait)
    }

    private fun activeState(
        speed: Float,
        moving: Boolean = true,
        paused: Boolean = false
    ) = WalkState(
        isTrackingActive = true,
        isPaused = paused,
        isMoving = moving,
        currentSpeedMps = speed
    )
}
