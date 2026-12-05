package com.example.chatagent.feature.memory.profile

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import org.json.JSONArray

/** Re-evaluate profile freshness from each claim's preferred event timestamp. */
object ProfileTimestampRecovery {
    fun sourceClaimIds(entries: List<ProfileEntryEntity>): List<String> = entries.asSequence()
        .flatMap { ids(it.sourceClaimIds).asSequence() }.distinct().toList()

    fun evaluate(entries: List<ProfileEntryEntity>, claimTimes: Map<String, Long>, now: Long): List<ProfileEntryEntity> =
        entries.map { entry ->
            val effectiveAt = ids(entry.sourceClaimIds).mapNotNull(claimTimes::get).maxOrNull()
            val withTime = if (effectiveAt == null || effectiveAt == entry.latestSourceMessageAt) entry else ProfileEntryEntity(
                entry.id, entry.l1Key, entry.l1Label, entry.l2Key, entry.l2Label,
                entry.type, entry.subject, entry.statement, entry.status,
                entry.sourceClaimIds, effectiveAt, entry.cleanedAt
            )
            ProfilePostProcessor.evaluate(withTime, now)
        }

    private fun ids(json: String): List<String> = JSONArray(json).let { array ->
        (0 until array.length()).map(array::getString)
    }
}
