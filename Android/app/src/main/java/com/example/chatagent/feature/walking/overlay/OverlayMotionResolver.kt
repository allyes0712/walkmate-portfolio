package com.example.chatagent.feature.walking.overlay

import com.example.chatagent.feature.walking.domain.WalkState

internal enum class OverlayGait {
    IDLE,
    WALK,
    RUN
}

internal data class OverlayMotion(
    val gait: OverlayGait,
    val playbackRate: Float
)

/** Converts noisy GPS speed updates into a stable overlay gait and animation tempo. */
internal class OverlayMotionResolver {
    private var gait = OverlayGait.IDLE
    private var smoothedSpeedMps = 0f
    private var hasSpeedSample = false

    fun resolve(state: WalkState): OverlayMotion {
        if (!state.isTrackingActive || state.isPaused || !state.isMoving) {
            reset()
            return OverlayMotion(OverlayGait.IDLE, IDLE_PLAYBACK_RATE)
        }

        val measuredSpeed = state.currentSpeedMps.coerceIn(0f, MAX_REASONABLE_SPEED_MPS)
        smoothedSpeedMps = if (hasSpeedSample) {
            smoothedSpeedMps + SPEED_SMOOTHING * (measuredSpeed - smoothedSpeedMps)
        } else {
            measuredSpeed
        }
        hasSpeedSample = true

        gait = when (gait) {
            OverlayGait.IDLE -> if (smoothedSpeedMps >= RUN_ENTER_SPEED_MPS) {
                OverlayGait.RUN
            } else {
                OverlayGait.WALK
            }
            OverlayGait.WALK -> if (smoothedSpeedMps >= RUN_ENTER_SPEED_MPS) {
                OverlayGait.RUN
            } else {
                OverlayGait.WALK
            }
            OverlayGait.RUN -> if (smoothedSpeedMps <= RUN_EXIT_SPEED_MPS) {
                OverlayGait.WALK
            } else {
                OverlayGait.RUN
            }
        }

        return OverlayMotion(
            gait = gait,
            playbackRate = when (gait) {
                OverlayGait.IDLE -> IDLE_PLAYBACK_RATE
                OverlayGait.WALK -> scalePlaybackRate(
                    speedMps = smoothedSpeedMps,
                    speedRange = WALK_MIN_SPEED_MPS..RUN_ENTER_SPEED_MPS,
                    rateRange = WALK_MIN_PLAYBACK_RATE..WALK_MAX_PLAYBACK_RATE
                )
                OverlayGait.RUN -> scalePlaybackRate(
                    speedMps = smoothedSpeedMps,
                    speedRange = RUN_EXIT_SPEED_MPS..MAX_REASONABLE_SPEED_MPS,
                    rateRange = RUN_MIN_PLAYBACK_RATE..RUN_MAX_PLAYBACK_RATE
                )
            }
        )
    }

    private fun reset() {
        gait = OverlayGait.IDLE
        smoothedSpeedMps = 0f
        hasSpeedSample = false
    }

    private fun scalePlaybackRate(
        speedMps: Float,
        speedRange: ClosedFloatingPointRange<Float>,
        rateRange: ClosedFloatingPointRange<Float>
    ): Float {
        val fraction = ((speedMps - speedRange.start) /
            (speedRange.endInclusive - speedRange.start)).coerceIn(0f, 1f)
        return rateRange.start + fraction * (rateRange.endInclusive - rateRange.start)
    }

    private companion object {
        const val SPEED_SMOOTHING = 0.35f
        const val WALK_MIN_SPEED_MPS = 0.25f
        const val RUN_ENTER_SPEED_MPS = 2.45f
        const val RUN_EXIT_SPEED_MPS = 2.05f
        const val MAX_REASONABLE_SPEED_MPS = 5.5f

        const val IDLE_PLAYBACK_RATE = 0.65f
        const val WALK_MIN_PLAYBACK_RATE = 0.78f
        const val WALK_MAX_PLAYBACK_RATE = 1.35f
        const val RUN_MIN_PLAYBACK_RATE = 0.95f
        const val RUN_MAX_PLAYBACK_RATE = 1.55f
    }
}
