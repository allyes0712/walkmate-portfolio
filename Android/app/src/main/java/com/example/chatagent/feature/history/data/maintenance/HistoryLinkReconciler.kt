package com.example.chatagent.feature.history.data.maintenance

import com.example.chatagent.feature.history.data.storage.HistoryRecordStore
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.CancellationException

interface HistoryLinkQueue {
    fun pending(): Map<String, String>
    fun acknowledge(id: String, version: String)
}

/** Desired-state replay; failures retain entries and newer work cannot be acknowledged away. */
class HistoryLinkReconciler(
    private val queue: HistoryLinkQueue,
    private val source: HistoryRecordStore,
    private val reconcile: suspend (String, HistoryItem?) -> Unit
) {
    suspend fun drain(): Boolean {
        var succeeded = true
        for ((id, version) in queue.pending()) {
            try {
                reconcile(id, source.records.value.firstOrNull { it.id == id })
                queue.acknowledge(id, version)
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { succeeded = false }
        }
        return succeeded && queue.pending().isEmpty()
    }
}
