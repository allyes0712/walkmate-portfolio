package com.example.chatagent.capability.music.analysis

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Serializes native inference and deferred resource closure on one owned worker thread. */
internal class SerializedModelRuntime(
    threadName: String,
    private val closeResource: () -> Unit
) : AutoCloseable {
    private enum class State { OPEN, CLOSING, CLOSED }

    private val state = AtomicReference(State.OPEN)
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, threadName).apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val closed = CompletableDeferred<Unit>()

    suspend fun <T> run(block: (() -> Unit) -> T): T {
        check(state.get() == State.OPEN) { "Model runtime is closing" }
        val callerJob = currentCoroutineContext()[Job]
        return withContext(dispatcher) {
            check(state.get() == State.OPEN) { "Model runtime is closing" }
            block {
                callerJob?.ensureActive()
                if (state.get() != State.OPEN) throw CancellationException("Model runtime is closing")
            }
        }
    }

    override fun close() {
        if (!state.compareAndSet(State.OPEN, State.CLOSING)) return
        executor.execute {
            try {
                closeResource()
            } finally {
                state.set(State.CLOSED)
                closed.complete(Unit)
                executor.shutdown()
            }
        }
    }

    internal suspend fun awaitClosed() = closed.await()
}
