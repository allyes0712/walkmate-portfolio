package com.example.chatagent.feature.memory.data

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ContextEntityType
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.FieldRecordRouting
import com.example.chatagent.feature.memory.domain.MemoryQueueStats
import com.example.chatagent.feature.memory.domain.toSnapshot

import android.content.Context
import androidx.room.withTransaction
import com.example.chatagent.feature.memory.classification.MemoryProfileClassifier
import com.example.chatagent.feature.memory.classification.MemoryTopicPair

import com.example.chatagent.feature.memory.extraction.MemoryEntityLinker
import com.example.chatagent.feature.memory.extraction.RouteUtteranceResolver
import com.example.chatagent.platform.database.conversation.AiMemoryDatabase
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.chat.data.db.ChatMessageEntity

import com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryGraphStateEntity

import com.example.chatagent.feature.chat.data.db.MessageEntityLinkEntity
import com.example.chatagent.feature.memory.data.db.ClaimEntityLinkEntity
import com.example.chatagent.feature.memory.data.db.ConversationStatementEntity
import com.example.chatagent.feature.memory.data.db.ConversationStatementFieldEntity
import com.example.chatagent.feature.memory.data.db.ConversationStatementHistoryLinkEntity
import com.example.chatagent.feature.memory.data.db.PendingExtractionEntity

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import com.example.chatagent.feature.memory.extraction.MediaFeedbackRecovery

import com.example.chatagent.feature.memory.profile.GraphFieldFactProjector
import com.example.chatagent.feature.memory.profile.ProfileTimestampRecovery
import com.example.chatagent.feature.memory.profile.AtomicMemoryTimePolicy
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

class AiMemoryRepository internal constructor(internal val database: com.example.chatagent.platform.database.AppDatabase) {
    private constructor(context: Context) : this(AiMemoryDatabase.getInstance(context))
    private val dao = database.aiMemoryDao()
    private val routeUtterances = RouteUtteranceStore(database)

    suspend fun updateAtomicClaimProfileType(claim: AtomicClaimEntity, profileType: String): Boolean =
        withContext(Dispatchers.IO) {
            require(profileType in MemoryProfileClassifier.types)
            dao.updateAtomicClaimProfileType(claim.id, claim.expression, claim.reason, claim.profileType, profileType) == 1
        }

    suspend fun attachConversationDayWeather(claim: AtomicClaimEntity, historyId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (claim.historyId != null && claim.historyId != historyId) return@withContext false
            val fields = runCatching { JSONArray(claim.historyFields) }.getOrDefault(JSONArray())
            if ((0 until fields.length()).none { fields.optString(it) == "WEATHER" }) fields.put("WEATHER")
            database.withTransaction {
                val statements = dao.getStatementsForMessage(claim.sourceMessageId)
                    .filter { it.statement.expression == claim.expression }
                if (statements.any { statement ->
                        statement.historyLinks.any { it.field == "WEATHER" && it.historyId != historyId }
                    }) return@withTransaction false
                if (dao.attachAtomicClaimWeather(claim.id, historyId, fields.toString()) != 1) {
                    return@withTransaction false
                }
                val statementIds = if (statements.isEmpty()) {
                    val id = "weather:${claim.id}"
                    val message = dao.getMessage(claim.sourceMessageId)
                        ?: error("Source message not found: ${claim.sourceMessageId}")
                    dao.upsertStatement(ConversationStatementEntity(
                        id, claim.sourceMessageId, message.createdAt, claim.expression,
                        message.text.take(600), claim.topic, claim.sentiment, claim.createdAt
                    ))
                    listOf(id)
                } else statements.map { it.statement.id }
                statementIds.forEach { id ->
                    if (statements.none { it.statement.id == id && it.fields.any { field -> field.field == "WEATHER" } }) {
                        dao.insertStatementFields(listOf(ConversationStatementFieldEntity(
                            id, "WEATHER", claim.topic, null, null
                        )))
                    }
                    dao.insertStatementHistoryLinks(listOf(ConversationStatementHistoryLinkEntity(
                        id, "WEATHER", historyId
                    )))
                }
                true
            }
        }

    suspend fun deleteAllExtractedMemory() = withContext(Dispatchers.IO) {
        database.withTransaction {
            dao.deleteAllPendingExtractions()
            dao.deleteAllProfileEntries()
            dao.deleteAllGraphStates()
            dao.deleteAllAtomicClaims()
            dao.deleteAllTopicAliases()
            dao.deleteAllEpisodeSummaries()
            dao.deleteAllStatements()
        }
    }

    suspend fun attachPendingExtractionHistory(sourceMessageId: String, historyId: String) =
        withContext(Dispatchers.IO) {
            database.withTransaction {
                dao.attachPendingExtractionHistory(sourceMessageId, historyId, System.currentTimeMillis())
                // A card selection can resolve evidence even if extraction has already finished.
                if (dao.getRouteUtterance(sourceMessageId) != null && routeUtterances.hasRoute(historyId)) {
                    dao.getMessage(sourceMessageId)?.let { message ->
                        val ref = RouteUtteranceResolver.forHistory(historyId, "user_selected_history")
                        routeUtterances.capture(message, listOf(ref))
                        dao.insertMessageEntityLinks(listOf(MessageEntityLinkEntity(sourceMessageId,
                            ref.type.name, ref.key, ref.label, ref.historyId, ref.evidence, ref.confidence)))
                        val newLinks = dao.getStatementsForMessage(sourceMessageId).flatMap { statement ->
                            statement.fields.filter { tag ->
                                tag.field in RouteUtteranceResolver.fields &&
                                    statement.historyLinks.none { it.field == tag.field }
                            }.map { tag -> ConversationStatementHistoryLinkEntity(statement.statement.id, tag.field, historyId) }
                        }
                        dao.insertStatementHistoryLinks(newLinks)
                    }
                }
            }
        }

    suspend fun saveMessageEntityLinks(messageId: String, links: List<ContextEntityRef>) = withContext(Dispatchers.IO) {
        database.withTransaction {
            if (links.isNotEmpty()) dao.insertMessageEntityLinks(links.map { ref ->
                MessageEntityLinkEntity(messageId, ref.type.name, ref.key, ref.label,
                    ref.historyId, ref.evidence, ref.confidence)
            })
            if (links.any { it.type == ContextEntityType.ROUTE }) {
                dao.getMessage(messageId)?.let { routeUtterances.capture(it, links) }
            }
        }
    }

    suspend fun getRouteUtterancesForHistory(historyId: String) = withContext(Dispatchers.IO) {
        dao.getRouteUtterancesForHistory(historyId)
    }

    suspend fun getUnresolvedRouteUtterances() = withContext(Dispatchers.IO) {
        dao.getUnresolvedRouteUtterances()
    }

    suspend fun getMessageEntityLinks(messageId: String): List<ContextEntityRef> = withContext(Dispatchers.IO) {
        dao.getMessageEntityLinks(messageId).mapNotNull { link ->
            val type = runCatching { ContextEntityType.valueOf(link.entityType) }.getOrNull() ?: return@mapNotNull null
            ContextEntityRef(type, link.entityKey, link.label, link.historyId, link.confidence, link.evidence)
        }
    }

    suspend fun getAtomicClaimsForEntity(type: ContextEntityType, key: String): List<AtomicClaimEntity> =
        withContext(Dispatchers.IO) { dao.getAtomicClaimsForEntity(type.name, key) }

    suspend fun enqueuePendingExtraction(
        conversationId: String,
        sourceMessageId: String,
        historyId: String?,
        triggerReason: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            if (triggerReason == "user_message") {
                check(dao.getMessage(sourceMessageId) != null) {
                    "메모리 대기열에 넣을 사용자 메시지가 없습니다: $sourceMessageId"
                }
            }
            dao.insertPendingExtraction(
                PendingExtractionEntity(
                    UUID.randomUUID().toString(),
                    conversationId,
                    sourceMessageId,
                    historyId,
                    triggerReason,
                    "pending",
                    0,
                    now,
                    now,
                    null
                )
            )
        }
    }

    suspend fun getPendingExtractions(limit: Int = 10) = withContext(Dispatchers.IO) {
        dao.getPendingExtractions(limit)
    }

    suspend fun getPendingAtomicExtractions(limit: Int = 10) = withContext(Dispatchers.IO) {
        dao.getPendingAtomicExtractions(limit)
    }

    suspend fun getPendingConversationSummaries(limit: Int = 10) = withContext(Dispatchers.IO) {
        dao.getPendingConversationSummaries(limit)
    }

    suspend fun getPendingConversationSummary(sourceMessageId: String) = withContext(Dispatchers.IO) {
        dao.getPendingConversationSummary(sourceMessageId)
    }

    suspend fun recoverStaleProcessing(
        staleAfterMs: Long = 5 * 60 * 1_000L
    ): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.recoverStaleProcessing(
            now - staleAfterMs,
            now,
            "이전 처리 세션이 종료되어 pending으로 복구됨"
        )
    }

    suspend fun getRecentExtractions(limit: Int = 20) = withContext(Dispatchers.IO) {
        dao.getRecentExtractions(limit)
    }

    suspend fun getQueueStats() = withContext(Dispatchers.IO) {
        MemoryQueueStats(
            pending = dao.countPendingExtractions(),
            processing = dao.countProcessingExtractions(),
            done = dao.countDoneExtractions(),
            failed = dao.countFailedExtractions(),
            failedSummaries = dao.countFailedConversationSummaries(),
            pendingSummaries = dao.countPendingConversationSummaries(),
            pendingTopicClassifications = dao.countUnclassifiedAtomicClaims(),
            missedMediaFeedback = missedMediaFeedback(limit = 100).size,
            pendingFieldBackfills = dao.countStatementsWithoutAtomicClaim()
        )
    }

    suspend fun retryFailedExtractions(): Int = withContext(Dispatchers.IO) {
        database.withTransaction {
            // A deleted conversation cannot be reconstructed by rerunning the model.
            dao.deleteFailedExtractionsWithoutSource()
            dao.retryFailedExtractions(System.currentTimeMillis())
        }
    }

    suspend fun missedMediaFeedback(limit: Int = 100): List<PendingExtractionEntity> = withContext(Dispatchers.IO) {
        dao.getRecentDoneUserExtractions(limit).filter { pending ->
            val message = dao.getMessage(pending.sourceMessageId) ?: return@filter false
            MediaFeedbackRecovery.isDirectFeedback(message.text) &&
                dao.countAtomicClaimsForMessage(message.id) == 0 &&
                dao.countMediaRecordsForMessage(message.id) == 0
        }
    }

    suspend fun getPreviousAssistantMessage(conversationId: String, before: Long): ChatMessageEntity? =
        withContext(Dispatchers.IO) { dao.getPreviousAssistantMessage(conversationId, before) }

    suspend fun markExtractionProcessing(id: String): Boolean = withContext(Dispatchers.IO) {
        dao.markExtractionProcessing(id, System.currentTimeMillis()) == 1
    }

    suspend fun requeueExtraction(id: String, reason: String) = withContext(Dispatchers.IO) {
        dao.requeueExtraction(id, System.currentTimeMillis(), reason.take(500))
    }

    suspend fun completeConversationSummary(taskId: String, historyId: String, summary: String, dateLabel: String) =
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val task = dao.getExtraction(taskId) ?: error("요약 작업이 삭제되었습니다.")
                check(task.triggerReason == "conversation_summary")
                if (task.status == "done") return@withTransaction
                check(task.status == "processing" && task.historyId == historyId)
                val old = com.example.chatagent.platform.database.HistoryRecordMapping.readOne(database, historyId)
                    ?: error("요약 대상 History가 삭제되었습니다.")
                val note = com.example.chatagent.feature.memory.summary.ConversationMemoFormatter.append(old.note, summary, dateLabel)
                com.example.chatagent.platform.database.HistoryTransactions.upsert(database, old.copy(note = note), old)
                dao.markExtractionDone(taskId, System.currentTimeMillis())
            }
        }

    suspend fun markExtractionDone(id: String) = withContext(Dispatchers.IO) {
        dao.markExtractionDone(id, System.currentTimeMillis())
    }

    suspend fun markExtractionFailed(id: String, error: String) = withContext(Dispatchers.IO) {
        dao.markExtractionFailed(id, System.currentTimeMillis(), error.take(500))
    }

    suspend fun saveExtractedFacts(
        sourceMessageId: String,
        fallbackHistoryId: String?,
        fallbackMediaId: String?,
        claims: List<ExtractedAtomicClaim>
    ): List<String> = persistClaims(sourceMessageId, fallbackHistoryId, fallbackMediaId, claims, true)

    /** Direct atomic insertion is retained for existing callers and imported memories. */
    suspend fun saveAtomicClaims(
        sourceMessageId: String,
        fallbackHistoryId: String?,
        fallbackMediaId: String?,
        claims: List<ExtractedAtomicClaim>
    ): List<String> = persistClaims(sourceMessageId, fallbackHistoryId, fallbackMediaId, claims, false)

    private suspend fun persistClaims(
        sourceMessageId: String,
        fallbackHistoryId: String?,
        fallbackMediaId: String?,
        claims: List<ExtractedAtomicClaim>,
        storeStatements: Boolean
    ): List<String> = withContext(Dispatchers.IO) {
        if (claims.isEmpty()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val atomicClaims = claims.filter(FieldRecordRouting::keepsAtomicMemory)
        val entities = atomicClaims.map { claim ->
            AtomicClaimEntity(
                UUID.randomUUID().toString(),
                sourceMessageId,
                claim.historyId ?: fallbackHistoryId,
                claim.mediaId ?: fallbackMediaId.takeIf { "MEDIA" in claim.historyFields },
                claim.expression,
                claim.reason,
                claim.topic,
                JSONArray(claim.historyFields).toString(),
                claim.sentiment,
                claim.profileType,
                now
            )
        }
        database.withTransaction {
            if (storeStatements) dao.deleteStatementsForMessage(sourceMessageId)
            dao.insertAtomicClaims(entities)
            val messageTime = dao.getMessageCreatedAt(sourceMessageId)
                ?: error("Source message not found: $sourceMessageId")
            val sourceText = dao.getMessage(sourceMessageId)?.text.orEmpty()
            val contextLinks = dao.getMessageEntityLinks(sourceMessageId).mapNotNull { link ->
                val type = runCatching { ContextEntityType.valueOf(link.entityType) }.getOrNull() ?: return@mapNotNull null
                ContextEntityRef(type, link.entityKey, link.label, link.historyId, link.confidence, link.evidence)
            }.toMutableList()
            // Field assignments already carry route/location/walk semantics. Preserve every related
            // statement, including one-off records, and reuse the app-resolved History identity.
            val routeRefsByClaim = claims.associateWith { claim ->
                RouteUtteranceResolver.forClaim(claim, fallbackHistoryId, contextLinks)
                    ?.takeIf { it.historyId?.let(routeUtterances::hasRoute) == true }
            }
            if (claims.any(RouteUtteranceResolver::isRouteRelated)) {
                dao.getMessage(sourceMessageId)?.let { message ->
                    routeUtterances.capture(message, routeRefsByClaim.values.filterNotNull())
                }
            }
            dao.insertClaimEntityLinks(entities.zip(atomicClaims).flatMap { (entity, claim) ->
                (MemoryEntityLinker.forClaim(claim, contextLinks) + listOfNotNull(routeRefsByClaim[claim]))
                    .distinctBy { it.type to it.key }.map { ref ->
                        ClaimEntityLinkEntity(entity.id, ref.type.name, ref.key, ref.label,
                            ref.historyId, ref.evidence, ref.confidence)
                    }
            })
            (if (storeStatements) claims else emptyList()).forEachIndexed { index, claim ->
                val fields = FieldRecordRouting.tagsFor(claim)
                if (fields.isEmpty()) return@forEachIndexed
                val statementId = "$sourceMessageId:$index"
                dao.upsertStatement(ConversationStatementEntity(
                    statementId, sourceMessageId, messageTime, claim.expression,
                    claim.reason.takeIf { it.isNotBlank() && it in sourceText } ?: sourceText.take(600),
                    claim.topic, claim.sentiment, now
                ))
                // A retry replaces this fact's complete tag/link set; removed tags must not linger.
                dao.deleteStatementFields(statementId)
                val tags = mutableListOf<ConversationStatementFieldEntity>()
                val historyLinks = mutableListOf<ConversationStatementHistoryLinkEntity>()
                fields.forEach { field ->
                    val fieldLink = MemoryEntityLinker.forClaim(claim, contextLinks)
                        .firstOrNull { it.type.name == field }
                    val routeRef = routeRefsByClaim[claim].takeIf { field in RouteUtteranceResolver.fields }
                    val linked = fieldLink ?: routeRef.takeIf { field == "ROUTE" || field == "WALK" }
                    tags += ConversationStatementFieldEntity(statementId, field,
                        claim.fieldValues[field] ?: fieldLink?.label ?: claim.topic, linked?.key, linked?.label)
                    (linked?.historyId ?: routeRef?.historyId ?: claim.historyId ?: fallbackHistoryId)?.let { historyId ->
                        historyLinks += ConversationStatementHistoryLinkEntity(statementId, field, historyId)
                    }
                }
                dao.insertStatementFields(tags)
                dao.insertStatementHistoryLinks(historyLinks)
            }
        }
        entities.map { it.id }
    }

    suspend fun saveEpisodeSummary(
        historyId: String,
        summary: String,
        sourceClaimIds: List<String>
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.insertEpisodeSummary(
            EpisodeSummaryEntity(
                "summary_$historyId",
                historyId,
                summary,
                sourceClaimIds.joinToString(","),
                now,
                now
            )
        )
    }

    suspend fun getAtomicClaimsForHistory(historyId: String) = withContext(Dispatchers.IO) {
        dao.getAtomicClaimsForHistory(historyId)
    }

    suspend fun getAtomicClaimsForMedia(mediaId: String) = withContext(Dispatchers.IO) {
        dao.getAtomicClaimsForMedia(mediaId)
    }

    suspend fun getRecentAtomicClaims(limit: Int = 20) = withContext(Dispatchers.IO) {
        dao.getRecentAtomicClaims(limit)
    }

    suspend fun getRecentFieldRecords(limit: Int = 30): List<ConversationFieldRecordSnapshot> = withContext(Dispatchers.IO) {
        if (limit <= 0) emptyList() else graphFieldRecords().take(limit)
    }

    suspend fun getProfileFieldRecords(limitPerField: Int = 40): List<ConversationFieldRecordSnapshot> =
        withContext(Dispatchers.IO) {
            if (limitPerField <= 0) emptyList() else graphFieldRecords()
                .groupBy { it.field }.values.flatMap { it.take(limitPerField) }
                .sortedByDescending { it.sourceMessageCreatedAt }
        }

    suspend fun getRecentWeatherFieldRecords(limit: Int = 100): List<ConversationFieldRecordSnapshot> = withContext(Dispatchers.IO) {
        if (limit <= 0) emptyList() else graphFieldRecords().filter { it.field == "WEATHER" }.take(limit)
    }

    suspend fun getRouteFieldRecordsForHistories(historyIds: List<String>, limit: Int = 20): List<ConversationFieldRecordSnapshot> =
        withContext(Dispatchers.IO) {
            if (historyIds.isEmpty() || limit <= 0) emptyList() else graphFieldRecords()
                .filter { it.field in setOf("LOCATION", "WALK", "ROUTE") && it.historyId in historyIds }
                .groupBy { it.id }.values.take(limit).flatten()
        }

    private fun graphFieldRecords(): List<ConversationFieldRecordSnapshot> {
        val claims = dao.getAllAtomicClaims()
        val messageTimes = claims.map { it.sourceMessageId }.distinct().chunked(500)
            .flatMap(dao::getMessagesByIds).associate { it.id to it.createdAt }
        return GraphFieldFactProjector.project(claims, dao.getTopicAssignments(), dao.getClaimRelations(),
            dao.getAllFieldRecords().map { it.value.toSnapshot(it.id, it.field) }, messageTimes)
    }

    suspend fun getAllAtomicClaims() = withContext(Dispatchers.IO) { dao.getAllAtomicClaims() }

    /** Mirror legacy field-only statements into L3 claims so the normal topic pass can classify them. */
    suspend fun backfillFieldStatements(limit: Int = 100): Int = withContext(Dispatchers.IO) {
        database.withTransaction {
            val missing = dao.getStatementsWithoutAtomicClaim(limit)
            dao.insertAtomicClaims(missing.map { row ->
                val statement = row.statement
                val historyId = row.historyLinks.map { it.historyId }.distinct().singleOrNull()
                AtomicClaimEntity(
                    "statement:${statement.id}", statement.sourceMessageId, historyId, null,
                    statement.expression, statement.sourceEvidence, statement.topic,
                    JSONArray(row.fields.map { it.field }.distinct()).toString(),
                    statement.sentiment, "none", statement.createdAt
                )
            })
            missing.size
        }
    }

    suspend fun getSourceMessageCreatedAt(sourceMessageId: String): Long? = withContext(Dispatchers.IO) {
        dao.getMessageCreatedAt(sourceMessageId)
    }

    suspend fun getEffectiveClaimTimes(ids: List<String>): Map<String, Long> = withContext(Dispatchers.IO) {
        ids.distinct().chunked(500).flatMap(dao::getClaimTimesByIds).associate { row ->
            row.claimId to AtomicMemoryTimePolicy.resolve(row.historyAt, row.messageAt, row.generatedAt)
        }
    }

    suspend fun getUnclassifiedAtomicClaims(limit: Int = 20) = withContext(Dispatchers.IO) {
        dao.getUnclassifiedAtomicClaims(limit)
    }

    suspend fun getTopicAssignments() = withContext(Dispatchers.IO) { dao.getTopicAssignments() }

    /** Atomically replaces derived graph data after every atomic claim was classified. */
    suspend fun replaceGraphTopicAssignments(topicsByClaim: Map<String, List<MemoryTopicPair>>) =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            database.withTransaction {
                dao.deleteAllClaimRelations()
                dao.deleteAllGraphStates()
                dao.deleteAllTopicAliases()
                dao.deleteAllTopicAssignments()
                dao.insertTopicAssignments(topicsByClaim.flatMap { (claimId, topics) ->
                    topics.distinctBy { it.l1Key to it.l2Key }.map { topic ->
                        MemoryTopicAssignmentEntity(claimId, topic.l1Key, topic.l1Label,
                            topic.l2Key, topic.l2Label, now)
                    }
                })
            }
        }

    suspend fun getTopicAliases(): List<MemoryTopicAliasEntity> = withContext(Dispatchers.IO) {
        dao.getTopicAliases()
    }

    suspend fun getClaimRelations(): List<MemoryClaimRelationEntity> = withContext(Dispatchers.IO) {
        dao.getClaimRelations()
    }

    suspend fun getGraphStates(): List<MemoryGraphStateEntity> = withContext(Dispatchers.IO) {
        dao.getGraphStates()
    }

    /** Rewrite all assignments to the selected representative while retaining old names as aliases. */
    suspend fun mergeL2Topics(l1Key: String, canonicalKey: String, canonicalLabel: String,
                              members: List<Pair<String, String>>) = withContext(Dispatchers.IO) {
        require(members.any { it.first == canonicalKey })
        val now = System.currentTimeMillis()
        database.withTransaction {
            val memberKeys = members.map { it.first }.distinct()
            dao.redirectTopicAliases(l1Key, memberKeys, canonicalKey, canonicalLabel, now)
            dao.upsertTopicAliases(members.map { (key, _) ->
                MemoryTopicAliasEntity(l1Key, key, canonicalKey, canonicalLabel, now)
            })
            members.filter { it.first != canonicalKey }.forEach { (oldKey, _) ->
                val originals = dao.getTopicAssignmentsForTopic(l1Key, oldKey)
                dao.insertTopicAssignmentsIfAbsent(originals.map { old ->
                    MemoryTopicAssignmentEntity(old.claimId, l1Key, old.l1Label,
                        canonicalKey, canonicalLabel, old.createdAt)
                })
                dao.deleteTopicAssignmentsForTopic(l1Key, oldKey)
                dao.deleteClaimRelationsForTopic(l1Key, oldKey)
                dao.deleteGraphState(l1Key, oldKey)
            }
            dao.deleteGraphState(l1Key, canonicalKey)
        }
    }

    suspend fun replaceClaimRelationsForTopic(l1Key: String, l2Key: String,
                                              relations: List<MemoryClaimRelationEntity>,
                                              inputFingerprint: String? = null) = withContext(Dispatchers.IO) {
        require(relations.all { it.l1Key == l1Key && it.l2Key == l2Key })
        database.withTransaction {
            dao.deleteClaimRelationsForTopic(l1Key, l2Key)
            if (relations.isNotEmpty()) dao.insertClaimRelations(relations)
            if (inputFingerprint == null) dao.deleteGraphState(l1Key, l2Key)
            else dao.upsertGraphState(MemoryGraphStateEntity(l1Key, l2Key, inputFingerprint,
                System.currentTimeMillis()))
        }
    }

    suspend fun getTopicAssignmentsForTopics(topics: Set<Pair<String, String>>): List<MemoryTopicAssignmentEntity> =
        withContext(Dispatchers.IO) {
            topics.flatMap { (l1, l2) -> dao.getTopicAssignmentsForTopic(l1, l2) }
        }

    suspend fun getAtomicClaimsByIds(ids: List<String>): List<AtomicClaimEntity> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) emptyList() else dao.getAtomicClaimsByIds(ids)
    }

    suspend fun getProfileEntries(): List<ProfileEntryEntity> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        resolvedProfileEntries(now)
    }

    suspend fun getActiveProfileEntries(): List<ProfileEntryEntity> = withContext(Dispatchers.IO) {
        resolvedProfileEntries(System.currentTimeMillis()).filter { it.status == "active" }
    }

    private fun resolvedProfileEntries(now: Long): List<ProfileEntryEntity> {
        val entries = dao.getProfileEntries()
        val claimIds = ProfileTimestampRecovery.sourceClaimIds(entries)
        val effectiveTimes = claimIds.chunked(500).flatMap(dao::getClaimTimesByIds).associate { row ->
            row.claimId to AtomicMemoryTimePolicy.resolve(row.historyAt, row.messageAt, row.generatedAt)
        }
        return ProfileTimestampRecovery.evaluate(entries, effectiveTimes, now)
    }

    suspend fun replaceProfileEntries(entries: List<ProfileEntryEntity>) = withContext(Dispatchers.IO) {
        database.withTransaction {
            dao.deleteAllProfileEntries()
            if (entries.isNotEmpty()) dao.insertProfileEntries(entries)
        }
    }

    suspend fun replaceProfileEntriesForTopic(
        l1Key: String, l2Key: String, entries: List<ProfileEntryEntity>
    ) = withContext(Dispatchers.IO) {
        require(entries.all { it.l1Key == l1Key && it.l2Key == l2Key })
        database.withTransaction {
            dao.deleteProfileEntriesForTopic(l1Key, l2Key)
            if (entries.isNotEmpty()) dao.insertProfileEntries(entries)
        }
    }

    suspend fun pruneProfileEntries(activeTopics: Set<Pair<String, String>>) = withContext(Dispatchers.IO) {
        database.withTransaction {
            dao.getProfileEntries().map { it.l1Key to it.l2Key }.distinct()
                .filterNot { it in activeTopics }
                .forEach { (l1, l2) -> dao.deleteProfileEntriesForTopic(l1, l2) }
        }
    }

    suspend fun replaceTopicAssignments(claimId: String, topics: List<MemoryTopicPair>) = withContext(Dispatchers.IO) {
        require(topics.isNotEmpty()) { "분류할 L1·L2 Topic이 없습니다." }
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.deleteTopicAssignmentsForClaim(claimId)
            dao.insertTopicAssignments(topics.map { topic ->
                val alias = dao.getTopicAlias(topic.l1Key, topic.l2Key)
                MemoryTopicAssignmentEntity(claimId, topic.l1Key, topic.l1Label,
                    alias?.canonicalKey ?: topic.l2Key, alias?.canonicalLabel ?: topic.l2Label, now)
            }.distinctBy { it.l1Key to it.l2Key })
        }
    }

    suspend fun getRecentEpisodeSummaries(limit: Int = 10) = withContext(Dispatchers.IO) {
        dao.getRecentEpisodeSummaries(limit)
    }

    suspend fun getEpisodeSummaryForHistory(historyId: String) = withContext(Dispatchers.IO) {
        dao.getEpisodeSummaryForHistory(historyId)
    }

    suspend fun getRecentContextLinks(limit: Int = 20) = withContext(Dispatchers.IO) {
        dao.getRecentContextLinks(limit)
    }

    suspend fun getContextLinksForMessage(messageId: String) = withContext(Dispatchers.IO) {
        dao.getContextLinksForMessage(messageId)
    }

    suspend fun getMessages(conversationId: String): List<ChatMessageEntity> = withContext(Dispatchers.IO) {
        dao.getMessages(conversationId)
    }

    suspend fun getMessage(id: String): ChatMessageEntity? = withContext(Dispatchers.IO) {
        dao.getMessage(id)
    }

    companion object {
        @Volatile
        private var INSTANCE: AiMemoryRepository? = null

        fun getInstance(context: Context): AiMemoryRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AiMemoryRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
