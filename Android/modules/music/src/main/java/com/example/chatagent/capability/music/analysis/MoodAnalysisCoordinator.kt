package com.example.chatagent.capability.music.analysis

import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.MoodCaptureBuffer

data class MoodUiSnapshot(
    val schedule: String,
    val activeWindow: MoodAnalysisWindow?,
    val targetSeconds: Int,
    val insufficient: Boolean
)

data class ScheduledMoodAnalysis(val window: MoodAnalysisWindow, val songElapsedMs: Long)

data class MoodLifecycleUpdate(
    val resetAnalysis: Boolean = false,
    val ui: MoodUiSnapshot? = null,
    val analysis: ScheduledMoodAnalysis? = null
)

/** Owns mood window planning and capture-buffer transitions for the active track. */
class MoodAnalysisCoordinator {
    private var trackKey: String? = null
    private var plans: List<MoodWindowPlan> = emptyList()
    private var planIndex = 0
    private var windowStarted = false
    private var schedule = "Waiting for track duration"

    fun update(
        media: CurrentMediaInfo,
        identity: String?,
        captureRunning: Boolean,
        isPlaying: Boolean,
        analysisBusy: Boolean
    ): MoodLifecycleUpdate {
        var reset = false
        var changed = false
        if (identity != null && identity != trackKey && isPlaying) {
            setup(identity, media.durationMs)
            reset = true
            changed = true
        }

        val plan = plans.getOrNull(planIndex)
        val positionMs = media.playbackPositionMs
        if (plan == null || positionMs == null || !captureRunning || !isPlaying) {
            MoodCaptureBuffer.setCollecting(false)
            return MoodLifecycleUpdate(reset, ui = snapshot().takeIf { changed })
        }
        if (!windowStarted && positionMs > plan.startMs + plan.durationSeconds * 1_000L) {
            planIndex++
            windowStarted = false
            MoodCaptureBuffer.release()
            return MoodLifecycleUpdate(reset, snapshot())
        }
        if (positionMs >= plan.startMs) {
            if (!windowStarted) {
                windowStarted = true
                MoodCaptureBuffer.restart("${checkNotNull(trackKey)}|${plan.window.name}", plan.durationSeconds, true)
                changed = true
            } else MoodCaptureBuffer.setCollecting(true)
        }
        return MoodLifecycleUpdate(reset, snapshot().takeIf { changed }, readyAnalysis(analysisBusy))
    }

    fun readyAnalysis(analysisBusy: Boolean): ScheduledMoodAnalysis? {
        val buffer = MoodCaptureBuffer.state.value
        val plan = plans.getOrNull(planIndex) ?: return null
        if (!windowStarted || buffer.targetSeconds <= 0 ||
            buffer.collectedSeconds + PROGRESS_EPSILON < buffer.targetSeconds || analysisBusy
        ) return null
        MoodCaptureBuffer.setCollecting(false)
        return ScheduledMoodAnalysis(plan.window, plan.startMs)
    }

    fun complete(): MoodUiSnapshot {
        MoodCaptureBuffer.release()
        planIndex++
        windowStarted = false
        return snapshot()
    }

    fun clear() {
        MoodCaptureBuffer.release()
        trackKey = null
        plans = emptyList()
        planIndex = 0
        windowStarted = false
        schedule = "Waiting for track duration"
    }

    private fun setup(key: String, durationMs: Long?) {
        MoodCaptureBuffer.release()
        trackKey = key
        planIndex = 0
        windowStarted = false
        plans = MoodAnalysisPlanner.create(durationMs)
        schedule = when {
            durationMs == null -> "Duration unavailable · analyze 20–40 sec"
            durationMs < MoodAnalysisPlanner.MIN_DURATION_MS -> "Track shorter than 30 sec · insufficient"
            durationMs <= MoodAnalysisPlanner.SHORT_TRACK_MAX_MS -> "≤3 min · analyze 20–40 sec once"
            else -> ">3 min · analyze 10 sec at 20%, 40%, and 60%"
        }
    }

    private fun snapshot(): MoodUiSnapshot {
        val plan = plans.getOrNull(planIndex)
        return MoodUiSnapshot(schedule, plan?.window, plan?.durationSeconds ?: 0, plans.isEmpty())
    }

    companion object { private const val PROGRESS_EPSILON = 0.01f }
}
