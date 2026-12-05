package com.example.chatagent.feature.walking.domain

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Once finishing starts, UI cancellation cannot strand a committed record in an active session. */
internal suspend fun <T> commitWalkFinish(
    snapshot: T,
    checkpoint: suspend (T) -> Unit,
    persist: suspend (T) -> Unit,
    stop: () -> Unit,
    clearCheckpoint: suspend () -> Unit
): T = withContext(NonCancellable) {
    checkpoint(snapshot)
    persist(snapshot)
    stop()
    clearCheckpoint()
    snapshot
}
