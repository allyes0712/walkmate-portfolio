package com.example.chatagent.feature.chat.application

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update

internal fun ChatSession.launchOperation(block: suspend CoroutineScope.() -> Unit): Job = sessionScope.launch {
    try {
        dependencies.gate.run { block() }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        updateState { it.copy(
            downloadProgress = null,
            notice = error.message ?: "작업을 완료하지 못했습니다."
        ) }
    }
}

internal fun ChatSession.launchTurn(block: suspend CoroutineScope.() -> Unit) {
    turns.launch(sessionScope) {
        try {
            dependencies.gate.run { block() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            updateState { it.copy(isGenerating = false, isSavingMemo = false,
                notice = error.message ?: "대화를 완료하지 못했습니다.") }
        }
    }
}
