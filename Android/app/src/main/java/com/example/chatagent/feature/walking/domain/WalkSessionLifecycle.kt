package com.example.chatagent.feature.walking.domain

/**
 * Process-local ownership gate for one active walk session.
 *
 * UI surfaces may race to start or finish the shared tracker. This class makes
 * those transitions atomic without depending on Compose or Android lifecycle.
 */
internal class WalkSessionLifecycle {
    private var nextSessionId = 0L
    private var activeSessionId: Long? = null

    @Synchronized
    fun tryStart(): Long? {
        if (activeSessionId != null) return null
        nextSessionId += 1L
        return nextSessionId.also { activeSessionId = it }
    }

    @Synchronized
    fun currentSessionId(): Long? = activeSessionId

    @Synchronized
    fun tryClaimFinish(expectedSessionId: Long?): Boolean {
        if (expectedSessionId == null || activeSessionId != expectedSessionId) return false
        activeSessionId = null
        return true
    }
}
