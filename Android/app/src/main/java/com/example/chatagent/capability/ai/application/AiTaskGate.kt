package com.example.chatagent.capability.ai.application

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A whole query/switch/generate/restore sequence owns the engine, not a single call. */
class AiTaskGate {
    private val mutex = Mutex()
    val isBusy: Boolean get() = mutex.isLocked
    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock { block() }
}
