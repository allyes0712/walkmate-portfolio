package com.example.chatagent.platform.database.conversation;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.feature.memory.data.db.*;

import androidx.annotation.Nullable;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface AiMemoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertRouteUtterance(RouteUtteranceEntity utterance);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertRouteUtteranceTarget(RouteUtteranceTargetEntity target);

    @Query("SELECT * FROM route_utterances WHERE sourceMessageId = :messageId")
    @Nullable
    RouteUtteranceEntity getRouteUtterance(String messageId);

    @androidx.room.Transaction
    @Query("SELECT u.* FROM route_utterances u INNER JOIN route_utterance_targets t ON t.sourceMessageId = u.sourceMessageId WHERE t.historyId = :historyId ORDER BY u.spokenAt DESC, u.sourceMessageId")
    List<RouteUtteranceWithMemories> getRouteUtterancesForHistory(String historyId);

    @androidx.room.Transaction
    @Query("SELECT * FROM route_utterances WHERE sourceMessageId NOT IN (SELECT sourceMessageId FROM route_utterance_targets) ORDER BY spokenAt DESC")
    List<RouteUtteranceWithMemories> getUnresolvedRouteUtterances();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveRecommendationEvent(RecommendationEventEntity event);

    @Query("SELECT * FROM recommendation_events WHERE messageId IN (:messageIds)")
    List<RecommendationEventEntity> getRecommendationEvents(List<String> messageIds);


    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertConversation(ConversationEntity conversation);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertMessage(ChatMessageEntity message);

    @androidx.room.Upsert
    void upsertMessage(ChatMessageEntity message);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertContextLink(MessageContextLinkEntity link);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertContextLinks(List<MessageContextLinkEntity> links);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertMessageEntityLinks(List<MessageEntityLinkEntity> links);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertClaimEntityLinks(List<ClaimEntityLinkEntity> links);

    @Query("SELECT * FROM message_entity_links WHERE messageId = :messageId")
    List<MessageEntityLinkEntity> getMessageEntityLinks(String messageId);

    @Query("SELECT * FROM claim_entity_links WHERE claimId = :claimId")
    List<ClaimEntityLinkEntity> getClaimEntityLinks(String claimId);

    @Query("SELECT * FROM claim_entity_links WHERE entityType = :type AND entityKey = :key")
    List<ClaimEntityLinkEntity> getClaimsForEntity(String type, String key);

    @Query("SELECT c.* FROM atomic_claims c INNER JOIN claim_entity_links e ON e.claimId = c.id WHERE e.entityType = :type AND e.entityKey = :key ORDER BY c.createdAt DESC")
    List<AtomicClaimEntity> getAtomicClaimsForEntity(String type, String key);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAtomicClaim(AtomicClaimEntity claim);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAtomicClaims(List<AtomicClaimEntity> claims);

    @androidx.room.Upsert
    void upsertStatement(ConversationStatementEntity statement);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertStatementFields(List<ConversationStatementFieldEntity> fields);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertStatementHistoryLinks(List<ConversationStatementHistoryLinkEntity> links);

    @Query("DELETE FROM conversation_statement_fields WHERE statementId = :statementId")
    void deleteStatementFields(String statementId);

    @Query("DELETE FROM conversation_statements")
    void deleteAllStatements();

    @Query("DELETE FROM conversation_statements WHERE sourceMessageId = :messageId")
    void deleteStatementsForMessage(String messageId);

    @androidx.room.Transaction
    @Query("SELECT * FROM conversation_statements WHERE sourceMessageId = :messageId ORDER BY id")
    List<ConversationStatementWithFields> getStatementsForMessage(String messageId);

    @androidx.room.Transaction
    @Query("SELECT * FROM conversation_statements s WHERE NOT EXISTS (" +
            "SELECT 1 FROM atomic_claims c WHERE c.sourceMessageId = s.sourceMessageId AND c.expression = s.expression" +
            ") ORDER BY s.createdAt ASC, s.id ASC LIMIT :limit")
    List<ConversationStatementWithFields> getStatementsWithoutAtomicClaim(int limit);

    @Query("SELECT COUNT(*) FROM conversation_statements s WHERE NOT EXISTS (" +
            "SELECT 1 FROM atomic_claims c WHERE c.sourceMessageId = s.sourceMessageId AND c.expression = s.expression)")
    int countStatementsWithoutAtomicClaim();

    @Query("SELECT * FROM conversation_field_records WHERE id IN (SELECT id FROM conversation_statements ORDER BY createdAt DESC, id LIMIT :limit) ORDER BY createdAt DESC, id, field, historyId")
    List<ConversationFieldRecordRow> getRecentFieldRecords(int limit);

    @Query("SELECT * FROM conversation_field_records ORDER BY createdAt DESC, id, field, historyId")
    List<ConversationFieldRecordRow> getAllFieldRecords();

    @Query("SELECT * FROM chat_messages WHERE id IN (:ids)")
    List<ChatMessageEntity> getMessagesByIds(List<String> ids);

    @Query("SELECT * FROM conversation_field_records WHERE field = :field ORDER BY createdAt DESC, id, historyId LIMIT :limit")
    List<ConversationFieldRecordRow> getRecentFieldRecordsForField(String field, int limit);

    @Query("SELECT * FROM conversation_field_records WHERE field IN ('LOCATION','WALK','ROUTE') AND historyId IN (:historyIds) " +
        "AND id IN (SELECT id FROM conversation_field_records WHERE field IN ('LOCATION','WALK','ROUTE') AND historyId IN (:historyIds) GROUP BY id ORDER BY MAX(sourceMessageCreatedAt) DESC, id LIMIT :limit) " +
        "ORDER BY sourceMessageCreatedAt DESC, id, field, historyId")
    List<ConversationFieldRecordRow> getRouteRecordsForHistories(List<String> historyIds, int limit);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertTopicAssignments(List<MemoryTopicAssignmentEntity> assignments);

    @Query("DELETE FROM memory_topic_assignments WHERE claimId = :claimId")
    void deleteTopicAssignmentsForClaim(String claimId);

    @Query("DELETE FROM memory_topic_assignments")
    void deleteAllTopicAssignments();

    @Query("SELECT * FROM memory_topic_assignments ORDER BY createdAt DESC")
    List<MemoryTopicAssignmentEntity> getTopicAssignments();

    @Query("SELECT * FROM memory_topic_assignments WHERE claimId = :claimId")
    List<MemoryTopicAssignmentEntity> getTopicAssignmentsForClaim(String claimId);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertTopicAssignmentsIfAbsent(List<MemoryTopicAssignmentEntity> assignments);

    @Query("DELETE FROM memory_topic_assignments WHERE l1Key = :l1Key AND l2Key = :l2Key")
    void deleteTopicAssignmentsForTopic(String l1Key, String l2Key);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertTopicAliases(List<MemoryTopicAliasEntity> aliases);

    @Query("SELECT * FROM memory_topic_aliases WHERE l1Key = :l1Key AND aliasKey = :aliasKey LIMIT 1")
    @Nullable MemoryTopicAliasEntity getTopicAlias(String l1Key, String aliasKey);

    @Query("UPDATE memory_topic_aliases SET canonicalKey = :canonicalKey, canonicalLabel = :canonicalLabel, updatedAt = :updatedAt WHERE l1Key = :l1Key AND canonicalKey IN (:mergedKeys)")
    void redirectTopicAliases(String l1Key, List<String> mergedKeys, String canonicalKey, String canonicalLabel, long updatedAt);

    @Query("SELECT * FROM memory_topic_aliases ORDER BY l1Key, aliasKey")
    List<MemoryTopicAliasEntity> getTopicAliases();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertClaimRelations(List<MemoryClaimRelationEntity> relations);

    @Query("DELETE FROM memory_claim_relations WHERE l1Key = :l1Key AND l2Key = :l2Key")
    void deleteClaimRelationsForTopic(String l1Key, String l2Key);

    @Query("DELETE FROM memory_claim_relations")
    void deleteAllClaimRelations();

    @Query("SELECT * FROM memory_claim_relations ORDER BY createdAt DESC, l1Key, l2Key, sourceClaimId")
    List<MemoryClaimRelationEntity> getClaimRelations();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertGraphState(MemoryGraphStateEntity state);

    @Query("SELECT * FROM memory_graph_states")
    List<MemoryGraphStateEntity> getGraphStates();

    @Query("DELETE FROM memory_graph_states WHERE l1Key = :l1Key AND l2Key = :l2Key")
    void deleteGraphState(String l1Key, String l2Key);

    @Query("DELETE FROM memory_graph_states")
    void deleteAllGraphStates();

    @Query("DELETE FROM memory_topic_aliases")
    void deleteAllTopicAliases();

    @Query("SELECT * FROM memory_topic_assignments WHERE l1Key = :l1Key AND l2Key = :l2Key")
    List<MemoryTopicAssignmentEntity> getTopicAssignmentsForTopic(String l1Key, String l2Key);

    @Query("SELECT * FROM atomic_claims WHERE id IN (:ids)")
    List<AtomicClaimEntity> getAtomicClaimsByIds(List<String> ids);

    @Query("SELECT c.id AS claimId, h.timestamp AS historyAt, m.createdAt AS messageAt, " +
            "c.createdAt AS generatedAt FROM atomic_claims c " +
            "LEFT JOIN history_records h ON h.id = c.historyId " +
            "LEFT JOIN chat_messages m ON m.id = c.sourceMessageId " +
            "WHERE c.id IN (:ids)")
    List<ClaimTimeRow> getClaimTimesByIds(List<String> ids);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertProfileEntries(List<ProfileEntryEntity> entries);

    @Query("DELETE FROM profile_entries WHERE l1Key = :l1Key AND l2Key = :l2Key")
    void deleteProfileEntriesForTopic(String l1Key, String l2Key);

    @Query("SELECT * FROM profile_entries ORDER BY type, l1Label, l2Label, subject")
    List<ProfileEntryEntity> getProfileEntries();

    @Query("DELETE FROM profile_entries")
    void deleteAllProfileEntries();

    @Query("SELECT * FROM atomic_claims WHERE id NOT IN (SELECT DISTINCT claimId FROM memory_topic_assignments) ORDER BY createdAt ASC LIMIT :limit")
    List<AtomicClaimEntity> getUnclassifiedAtomicClaims(int limit);

    @Query("SELECT COUNT(*) FROM atomic_claims WHERE id NOT IN (SELECT DISTINCT claimId FROM memory_topic_assignments)")
    int countUnclassifiedAtomicClaims();

    @Query("SELECT * FROM atomic_claims ORDER BY createdAt DESC")
    List<AtomicClaimEntity> getAllAtomicClaims();

    @Query("UPDATE atomic_claims SET profile_type = :profileType WHERE id = :id AND expression = :expression AND reason = :reason AND profile_type = :expectedProfileType")
    int updateAtomicClaimProfileType(String id, String expression, String reason, String expectedProfileType, String profileType);

    @Query("UPDATE atomic_claims SET historyId = :historyId, historyFields = :historyFields WHERE id = :id AND (historyId IS NULL OR historyId = :historyId)")
    int attachAtomicClaimWeather(String id, String historyId, String historyFields);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertEpisodeSummary(EpisodeSummaryEntity summary);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertPendingExtraction(PendingExtractionEntity pending);

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    List<ChatMessageEntity> getMessages(String conversationId);

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    @Nullable
    ChatMessageEntity getMessage(String id);

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId AND role = 'assistant' AND createdAt < :before ORDER BY createdAt DESC LIMIT 1")
    @Nullable
    ChatMessageEntity getPreviousAssistantMessage(String conversationId, long before);

    @Query("SELECT COUNT(*) FROM atomic_claims WHERE sourceMessageId = :messageId")
    int countAtomicClaimsForMessage(String messageId);

    @Query("SELECT COUNT(DISTINCT id) FROM conversation_field_records WHERE sourceMessageId = :messageId AND field = 'MEDIA'")
    int countMediaRecordsForMessage(String messageId);

    @Query("SELECT createdAt FROM chat_messages WHERE id = :id LIMIT 1")
    @Nullable
    Long getMessageCreatedAt(String id);

    @Query("SELECT * FROM atomic_claims WHERE historyId = :historyId ORDER BY createdAt ASC")
    List<AtomicClaimEntity> getAtomicClaimsForHistory(String historyId);

    @Query("SELECT * FROM atomic_claims WHERE mediaId = :mediaId ORDER BY createdAt ASC")
    List<AtomicClaimEntity> getAtomicClaimsForMedia(String mediaId);

    @Query("SELECT * FROM atomic_claims ORDER BY createdAt DESC LIMIT :limit")
    List<AtomicClaimEntity> getRecentAtomicClaims(int limit);

    @Query("SELECT * FROM episode_summaries ORDER BY updatedAt DESC LIMIT :limit")
    List<EpisodeSummaryEntity> getRecentEpisodeSummaries(int limit);

    @Query("SELECT * FROM episode_summaries WHERE historyId = :historyId LIMIT 1")
    EpisodeSummaryEntity getEpisodeSummaryForHistory(String historyId);

    @Query("SELECT * FROM message_context_links ORDER BY createdAt DESC LIMIT :limit")
    List<MessageContextLinkEntity> getRecentContextLinks(int limit);

    @Query("SELECT * FROM message_context_links WHERE messageId = :messageId ORDER BY confidence DESC")
    List<MessageContextLinkEntity> getContextLinksForMessage(String messageId);

    @Query("SELECT * FROM message_context_links WHERE messageId IN (:messageIds) AND linkType = 'recommendation_route' ORDER BY createdAt DESC")
    List<MessageContextLinkEntity> getRecommendationRouteLinks(List<String> messageIds);

    @Query("SELECT * FROM conversations ORDER BY startedAt DESC")
    List<ConversationEntity> getConversations();

    @Query("UPDATE conversations SET activeHistoryId = :activeHistoryId WHERE id = :conversationId")
    void updateConversationActiveHistory(String conversationId, @Nullable String activeHistoryId);

    @Query("SELECT * FROM conversations WHERE id IN (SELECT DISTINCT conversationId FROM chat_messages) ORDER BY startedAt DESC LIMIT 1")
    @Nullable
    ConversationEntity getLatestConversationWithMessages();

    @Query("SELECT * FROM pending_extractions WHERE id = :id LIMIT 1")
    @Nullable
    PendingExtractionEntity getExtraction(String id);

    @Query("SELECT * FROM pending_extractions WHERE status = 'pending' ORDER BY createdAt ASC LIMIT :limit")
    List<PendingExtractionEntity> getPendingExtractions(int limit);

    @Query("SELECT * FROM pending_extractions WHERE status = 'pending' AND triggerReason != 'conversation_summary' ORDER BY createdAt ASC LIMIT :limit")
    List<PendingExtractionEntity> getPendingAtomicExtractions(int limit);

    @Query("SELECT * FROM pending_extractions WHERE status = 'pending' AND triggerReason = 'conversation_summary' ORDER BY createdAt ASC LIMIT :limit")
    List<PendingExtractionEntity> getPendingConversationSummaries(int limit);

    @Query("SELECT * FROM pending_extractions WHERE sourceMessageId = :sourceMessageId AND triggerReason = 'conversation_summary' AND status = 'pending' LIMIT 1")
    @Nullable
    PendingExtractionEntity getPendingConversationSummary(String sourceMessageId);

    @Query("UPDATE pending_extractions SET status = 'pending', updatedAt = :updatedAt, lastError = :lastError WHERE status = 'processing' AND updatedAt < :staleBefore")
    int recoverStaleProcessing(long staleBefore, long updatedAt, String lastError);

    @Query("SELECT * FROM pending_extractions ORDER BY createdAt DESC LIMIT :limit")
    List<PendingExtractionEntity> getRecentExtractions(int limit);

    @Query("SELECT * FROM pending_extractions WHERE status = 'done' AND triggerReason = 'user_message' ORDER BY createdAt DESC LIMIT :limit")
    List<PendingExtractionEntity> getRecentDoneUserExtractions(int limit);

    @Query("SELECT COUNT(*) FROM pending_extractions WHERE status = 'pending'")
    int countPendingExtractions();

    @Query("SELECT COUNT(*) FROM pending_extractions WHERE status = 'processing'")
    int countProcessingExtractions();

    @Query("SELECT COUNT(*) FROM pending_extractions WHERE status = 'done'")
    int countDoneExtractions();

    @Query("SELECT COUNT(*) FROM pending_extractions WHERE status = 'failed'")
    int countFailedExtractions();

    @Query("SELECT COUNT(*) FROM pending_extractions WHERE status = 'failed' AND triggerReason = 'conversation_summary'")
    int countFailedConversationSummaries();

    @Query("UPDATE pending_extractions SET status = 'pending', updatedAt = :updatedAt, lastError = NULL WHERE status = 'failed'")
    int retryFailedExtractions(long updatedAt);

    @Query("DELETE FROM pending_extractions WHERE status = 'failed' AND triggerReason = 'user_message' " +
            "AND NOT EXISTS (SELECT 1 FROM chat_messages WHERE chat_messages.id = pending_extractions.sourceMessageId)")
    int deleteFailedExtractionsWithoutSource();

    @Query("SELECT COUNT(*) FROM pending_extractions WHERE status = 'pending' AND triggerReason = 'conversation_summary'")
    int countPendingConversationSummaries();

    @Query("UPDATE pending_extractions SET status = 'processing', attemptCount = attemptCount + 1, updatedAt = :updatedAt WHERE id = :id AND status = 'pending'")
    int markExtractionProcessing(String id, long updatedAt);

    @Query("UPDATE pending_extractions SET status = 'pending', updatedAt = :updatedAt, lastError = :lastError WHERE id = :id AND status = 'processing'")
    int requeueExtraction(String id, long updatedAt, String lastError);

    @Query("UPDATE pending_extractions SET status = 'done', updatedAt = :updatedAt, lastError = NULL WHERE id = :id")
    void markExtractionDone(String id, long updatedAt);

    @Query("UPDATE pending_extractions SET status = 'failed', updatedAt = :updatedAt, lastError = :lastError WHERE id = :id")
    void markExtractionFailed(String id, long updatedAt, String lastError);

    @Query("DELETE FROM message_context_links")
    void deleteAllContextLinks();

    @Query("DELETE FROM pending_extractions")
    void deleteAllPendingExtractions();

    @Query("DELETE FROM chat_messages")
    void deleteAllMessages();

    @Query("DELETE FROM conversations")
    void deleteAllConversations();

    @Query("DELETE FROM atomic_claims")
    void deleteAllAtomicClaims();

    @Query("DELETE FROM episode_summaries")
    void deleteAllEpisodeSummaries();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertPendingHistorySelection(PendingHistorySelectionEntity selection);

    @Query("SELECT * FROM pending_history_selections WHERE conversationId = :conversationId LIMIT 1")
    PendingHistorySelectionEntity getPendingHistorySelection(String conversationId);

    @Query("DELETE FROM pending_history_selections WHERE conversationId = :conversationId")
    void deletePendingHistorySelection(String conversationId);

    @Query("UPDATE pending_extractions SET historyId = :historyId, updatedAt = :updatedAt WHERE sourceMessageId = :sourceMessageId AND status = 'pending'")
    int attachPendingExtractionHistory(String sourceMessageId, String historyId, long updatedAt);

    @Query("DELETE FROM pending_history_selections")
    void deleteAllPendingHistorySelections();
}
