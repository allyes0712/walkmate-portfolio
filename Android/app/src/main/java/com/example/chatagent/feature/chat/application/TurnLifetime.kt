package com.example.chatagent.feature.chat.application

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/** Cancellation invalidates callbacks before cancelling the coroutine/native operation. */
class TurnLifetime {
    private val sequence = AtomicLong()
    private var job: Job? = null
    val current: Long get() = sequence.get()
    fun isCurrent(token: Long): Boolean = sequence.get() == token
    fun cancel() {
        sequence.incrementAndGet()
        job?.cancel()
        job = null
    }
    fun launch(scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit) {
        cancel()
        job = scope.launch(start = CoroutineStart.LAZY, block = block).also { it.start() }
    }
}
