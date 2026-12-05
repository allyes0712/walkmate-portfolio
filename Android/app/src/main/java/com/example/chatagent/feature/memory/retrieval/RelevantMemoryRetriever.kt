package com.example.chatagent.feature.memory.retrieval

import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.data.MemoryStore
import com.example.chatagent.feature.memory.data.RepositoryMemoryStore

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity
import java.util.Locale

data class RelevantMemory(
    val claims: List<AtomicClaimEntity> = emptyList(),
    val summaries: List<EpisodeSummaryEntity> = emptyList(),
    val scopeHistoryIds: Set<String> = emptySet(),
    val matchedMediaIds: Set<String> = emptySet()
) {
    val isEmpty: Boolean get() = claims.isEmpty() && summaries.isEmpty()

    companion object {
        val EMPTY = RelevantMemory()
    }
}

/** 답변 직전에 DB에서 claim/summary를 읽고 현재 History/Topic/Media 범위로 제한한다. */
object RelevantMemoryRetriever {
    suspend fun retrieve(
        repository: AiMemoryRepository,
        activeHistoryId: String?,
        candidateHistoryIds: Collection<String> = emptyList(),
        mediaIds: Collection<String> = emptyList()
    ): RelevantMemory = retrieve(RepositoryMemoryStore(repository), activeHistoryId, candidateHistoryIds, mediaIds)

    private const val MAX_CLAIMS = 8
    private const val MAX_SUMMARIES = 3

    suspend fun retrieve(
        repository: MemoryStore,
        activeHistoryId: String?,
        candidateHistoryIds: Collection<String> = emptyList(),
        mediaIds: Collection<String> = emptyList()
    ): RelevantMemory {
        val candidates = candidateHistoryIds.filter { it.isNotBlank() }.toSet()
        val media = mediaIds.filter { it.isNotBlank() }.toSet()

        val queriedClaims = if (!activeHistoryId.isNullOrBlank()) {
            // Active episode가 있으면 topic/media의 다른 episode 결과를 절대 합치지 않는다.
            repository.getAtomicClaimsForHistory(activeHistoryId)
        } else {
            buildList {
                media.forEach { addAll(repository.getAtomicClaimsForMedia(it)) }
            }
        }

        val scopeIds = when {
            !activeHistoryId.isNullOrBlank() -> setOf(activeHistoryId)
            candidates.isNotEmpty() -> candidates
            else -> emptySet()
        }
        val scopedClaims = scopeAndDeduplicateClaims(
            claims = queriedClaims,
            allowedHistoryIds = scopeIds.takeIf { it.isNotEmpty() }
        )

        val summaryHistoryIds = when {
            !activeHistoryId.isNullOrBlank() -> setOf(activeHistoryId)
            candidates.isNotEmpty() -> candidates
            else -> scopedClaims.mapNotNull { it.historyId }.toSet()
        }
        val summaries = summaryHistoryIds
            .mapNotNull { repository.getEpisodeSummaryForHistory(it) }
            .distinctBy { it.historyId }
            .sortedByDescending { it.updatedAt }
            .take(MAX_SUMMARIES)

        return RelevantMemory(
            claims = scopedClaims.take(MAX_CLAIMS),
            summaries = summaries,
            scopeHistoryIds = scopeIds,
            matchedMediaIds = media
        )
    }

    internal fun scopeAndDeduplicateClaims(
        claims: List<AtomicClaimEntity>,
        allowedHistoryIds: Set<String>?
    ): List<AtomicClaimEntity> {
        return claims
            .asSequence()
            .filter { claim -> allowedHistoryIds == null || claim.historyId in allowedHistoryIds }
            .sortedByDescending { it.createdAt }
            .distinctBy { claim ->
                Triple(
                    claim.historyId,
                    claim.topic,
                    claim.expression.lowercase(Locale.KOREA).replace(Regex("\\s+"), " ").trim()
                )
            }
            .toList()
    }
}
