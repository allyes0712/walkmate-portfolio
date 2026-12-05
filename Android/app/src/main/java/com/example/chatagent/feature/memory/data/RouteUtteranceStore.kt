package com.example.chatagent.feature.memory.data

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ContextEntityType

import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.memory.data.db.RouteUtteranceEntity
import com.example.chatagent.feature.memory.data.db.RouteUtteranceTargetEntity
import com.example.chatagent.platform.database.AppDatabase

/** Call inside the message/link transaction. Original evidence is independent of extraction. */
internal class RouteUtteranceStore(private val database: AppDatabase) {
    private val dao get() = database.aiMemoryDao()

    fun hasRoute(historyId: String): Boolean =
        database.historyRecordDao().record(historyId).singleOrNull()?.isWalkRecord == true &&
            database.historyRecordDao().routesFor(historyId).size >= 2

    fun capture(message: ChatMessageEntity, refs: List<ContextEntityRef> = emptyList()) {
        if (message.role != "user" || message.text.isBlank()) return
        dao.insertRouteUtterance(RouteUtteranceEntity(message.id, message.text, message.createdAt))
        refs.filter { it.type == ContextEntityType.ROUTE }.forEach { ref ->
            val historyId = ref.historyId ?: return@forEach
            if (!hasRoute(historyId)) return@forEach
            dao.insertRouteUtteranceTarget(RouteUtteranceTargetEntity(
                message.id, historyId, ref.evidence, ref.confidence
            ))
        }
    }
}
