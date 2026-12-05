package com.example.chatagent.platform.ai.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A stop belongs to the submitted prediction, including time spent waiting for the engine. */
internal class NativePredictionCancellation {
    private val stopped = CompletableDeferred<Unit>()
    val requested: Boolean get() = stopped.isCompleted

    fun request() { stopped.complete(Unit) }

    suspend fun <T> run(stopNative: suspend () -> Unit, completeNative: () -> T): T = coroutineScope {
        if (requested) throw CancellationException("추론이 취소되었습니다.")
        val interrupt = launch(Dispatchers.IO) {
            stopped.await()
            // JNI가 시작 시 중단 플래그를 초기화할 수 있어 해당 호출이 반환될 때까지 중단을 재요청한다.
            while (isActive) {
                stopNative()
                delay(STOP_RETRY_MS)
            }
        }
        try {
            completeNative()
        } finally {
            // 다음 작업이 같은 context를 받기 전에 지연된 stopCompletion까지 모두 끝낸다.
            interrupt.cancelAndJoin()
        }
    }

    private companion object {
        const val STOP_RETRY_MS = 50L
    }
}
