package com.example.chatagent.capability.music.capture

/** Activity recreation-safe intent state; the service remains the owner of actual PCM capture. */
class PlaybackCaptureRequestSession(initialStatus: CaptureStatus) {
    var isWanted: Boolean = initialStatus in ACTIVE_REQUEST_STATUSES
        private set

    private var restartAfterStop = false

    fun begin(currentStatus: CaptureStatus): CaptureRequestDecision {
        if (currentStatus == CaptureStatus.STOPPING ||
            (currentStatus in ACTIVE_REQUEST_STATUSES && !isWanted)
        ) {
            restartAfterStop = true
            return CaptureRequestDecision.WAIT_FOR_STOP
        }
        if (currentStatus in ACTIVE_REQUEST_STATUSES) return CaptureRequestDecision.IGNORE_ACTIVE
        restartAfterStop = false
        isWanted = true
        return CaptureRequestDecision.START_PERMISSION_FLOW
    }

    fun cancel() {
        isWanted = false
        restartAfterStop = false
    }

    fun onStatusChanged(status: CaptureStatus): Boolean {
        if (!restartAfterStop || status == CaptureStatus.STOPPING || status in ACTIVE_REQUEST_STATUSES) {
            return false
        }
        restartAfterStop = false
        isWanted = true
        return true
    }

    companion object {
        private val ACTIVE_REQUEST_STATUSES = setOf(
            CaptureStatus.REQUESTING_PERMISSION,
            CaptureStatus.RUNNING
        )
    }
}

enum class CaptureRequestDecision {
    START_PERMISSION_FLOW,
    WAIT_FOR_STOP,
    IGNORE_ACTIVE
}

fun shouldRequestPlaybackCaptureForWalk(
    isTrackingActive: Boolean,
    isAppForeground: Boolean,
    captureRequested: Boolean,
    status: CaptureStatus
): Boolean = isTrackingActive &&
    isAppForeground &&
    !captureRequested &&
    status !in setOf(
        CaptureStatus.RUNNING,
        CaptureStatus.REQUESTING_PERMISSION,
        CaptureStatus.STOPPING
    )

enum class RecaptureCaptureDecision {
    WAITING,
    COLLECTING,
    FINISHED
}

/** Defines when a temporary History recapture should wait, collect, or terminate. */
class RecaptureCaptureLifecycle {
    private var hasRun = false

    fun update(status: CaptureStatus): RecaptureCaptureDecision = when (status) {
        CaptureStatus.RUNNING -> {
            hasRun = true
            RecaptureCaptureDecision.COLLECTING
        }
        CaptureStatus.IDLE,
        CaptureStatus.REQUESTING_PERMISSION -> if (hasRun) {
            RecaptureCaptureDecision.FINISHED
        } else {
            RecaptureCaptureDecision.WAITING
        }
        CaptureStatus.STOPPED,
        CaptureStatus.STOPPING,
        CaptureStatus.PERMISSION_DENIED,
        CaptureStatus.ERROR -> RecaptureCaptureDecision.FINISHED
    }
}
