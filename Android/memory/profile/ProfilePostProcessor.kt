package com.example.chatagent.feature.memory.profile

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity

/** Profile freshness follows the claim's event time: linked record, chat, then extraction. */
object ProfilePostProcessor {
    const val CURRENT_REVIEW_MS = 7L * 24 * 60 * 60 * 1_000

    fun reviewAt(type: String, latestSourceMessageAt: Long?): Long? =
        if (type == "current") latestSourceMessageAt?.plus(CURRENT_REVIEW_MS) else null

    fun status(type: String, hasConflict: Boolean, latestSourceMessageAt: Long?, now: Long): String = when {
        hasConflict -> "conflict"
        type == "current" && (latestSourceMessageAt == null ||
            now >= latestSourceMessageAt + CURRENT_REVIEW_MS) -> "stale"
        else -> "active"
    }

    fun status(entry: ProfileEntryEntity, now: Long): String =
        if (entry.status == "superseded") "superseded"
        else status(entry.type, entry.status == "conflict", entry.latestSourceMessageAt, now)

    fun evaluate(entry: ProfileEntryEntity, now: Long): ProfileEntryEntity {
        val effectiveStatus = status(entry, now)
        if (effectiveStatus == entry.status) return entry
        return ProfileEntryEntity(
            entry.id, entry.l1Key, entry.l1Label, entry.l2Key, entry.l2Label,
            entry.type, entry.subject, entry.statement, effectiveStatus,
            entry.sourceClaimIds, entry.latestSourceMessageAt, entry.cleanedAt
        )
    }

    fun activeEntries(entries: List<ProfileEntryEntity>, now: Long): List<ProfileEntryEntity> =
        entries.map { evaluate(it, now) }.filter { it.status == "active" }
}
