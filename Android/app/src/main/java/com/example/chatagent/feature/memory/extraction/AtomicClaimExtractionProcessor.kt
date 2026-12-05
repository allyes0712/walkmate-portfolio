package com.example.chatagent.feature.memory.extraction

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.chatagent.capability.ai.performance.PipelinePerformance
import com.example.chatagent.capability.ai.performance.PerformanceInferenceEngine
import com.example.chatagent.capability.music.MediaCanonicalizer
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.classification.MemoryProfileReclassification
import com.example.chatagent.feature.memory.classification.MemoryTopicClassifier
import com.example.chatagent.feature.memory.classification.MemoryTopicReclassification
import com.example.chatagent.feature.memory.classification.MemoryL2Cleaner
import com.example.chatagent.feature.memory.classification.MemoryL3Cleaner
import com.example.chatagent.feature.memory.classification.ConversationDayWeatherLinker
import com.example.chatagent.feature.memory.classification.MemoryTopicPair
import com.example.chatagent.feature.memory.profile.GraphProfileProjector
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.PendingExtractionEntity
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.ai.model.ModelStorageManager
import com.example.chatagent.platform.ai.runtime.InferenceEngine
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

sealed interface MemoryProcessorStatus {
    data object Idle : MemoryProcessorStatus
    data class Switching(val modelName: String) : MemoryProcessorStatus
    data class Processing(
        val completed: Int,
        val total: Int,
        val sourceMessageId: String
    ) : MemoryProcessorStatus
    data class Classifying(val completed: Int, val total: Int, val claimId: String) : MemoryProcessorStatus
    data class Profiling(val completed: Int, val total: Int, val claimId: String) : MemoryProcessorStatus
    data class ReclassifyingTopics(val completed: Int, val total: Int, val claimId: String) : MemoryProcessorStatus
    data class CleaningProfiles(val completed: Int, val total: Int, val l2Label: String) : MemoryProcessorStatus
    data class CleaningGraph(val level: String, val completed: Int, val total: Int, val label: String) : MemoryProcessorStatus
    data class Restoring(val modelName: String) : MemoryProcessorStatus
}

data class MemoryProcessingReport(
    val attempted: Int,
    val succeeded: Int,
    val failed: Int,
    val message: String,
    val qwenLoadMs: Long = 0L,
    val extractionMs: Long = 0L,
    val gemmaRestoreMs: Long = 0L,
    val totalMs: Long = 0L,
    val classified: Int = 0,
    val classificationFailed: Int = 0,
    val affectedTopics: Set<Pair<String, String>> = emptySet(),
    val classifiedL1Keys: Set<String> = emptySet(),
    val classificationTrace: String? = null
)

class AtomicClaimExtractionProcessor private constructor(
    context: Context,
    engine: InferenceEngine,
    private val resolveRecoveredEntities: (String, List<HistoryItem>, String?) -> List<com.example.chatagent.feature.memory.domain.ContextEntityRef>
) : MemoryBatchProcessor {

    private val engineManager = PerformanceInferenceEngine(engine, "graph")
    private val appContext = context.applicationContext
    private val memoryRepository = AiMemoryRepository.getInstance(context)
    private val historyRepository = HistoryRepository.getInstance(context)
    private val processingMutex = Mutex()
    private val _status = MutableStateFlow<MemoryProcessorStatus>(MemoryProcessorStatus.Idle)
    override val status: StateFlow<MemoryProcessorStatus> = _status.asStateFlow()
    // Record at the producer: StateFlow collectors can conflate short model/DB stages.
    private var measuredStatus: MemoryProcessorStatus
        get() = _status.value
        set(value) {
            val name = when (value) {
                MemoryProcessorStatus.Idle -> "저장 / 정리 완료"
                is MemoryProcessorStatus.Switching -> "모델 로드: ${value.modelName}"
                is MemoryProcessorStatus.Processing -> "AtomicClaimExtractor · 추출 ${value.completed + 1}/${value.total}"
                is MemoryProcessorStatus.Classifying -> "MemoryTopicClassifier · L1·L2 분류 ${value.completed + 1}/${value.total}"
                is MemoryProcessorStatus.Profiling -> "프로필 ${value.completed + 1}/${value.total}"
                is MemoryProcessorStatus.ReclassifyingTopics -> "Topic 재분류 ${value.completed + 1}/${value.total}"
                is MemoryProcessorStatus.CleaningProfiles -> "프로필 정리 ${value.completed + 1}/${value.total}"
                is MemoryProcessorStatus.CleaningGraph -> "${value.level} 그래프 정리 ${value.completed + 1}/${value.total}"
                is MemoryProcessorStatus.Restoring -> "모델 복원: ${value.modelName}"
            }
            val performance = PipelinePerformance.shared
            performance.phase(performance.active("graph"), name)
            _status.value = value
        }

    override suspend fun processNextIfReady(): Boolean {
        val report = processPendingBatch(maxItems = 1)
        return report.succeeded > 0 || report.classified > 0
    }

    override suspend fun cleanGraph(onlyL1Keys: Set<String>?): MemoryProcessingReport {
        if (!processingMutex.tryLock()) return MemoryProcessingReport(0, 0, 0, "메모리 정리가 이미 실행 중입니다.")
        var attempted = 0
        var succeeded = 0
        var failed = 0
        val errors = mutableListOf<String>()
        val cleaningTrace = StringBuilder()
        val mergedTopics = mutableSetOf<Pair<String, String>>()
        try {
            var assignments = memoryRepository.getTopicAssignments()
            val claimsById = memoryRepository.getAllAtomicClaims().associateBy { it.id }
            val l1Groups = MemoryL2Cleaner.candidates(assignments)
                .groupBy { it.l1Key }.filterKeys { onlyL1Keys == null || it in onlyL1Keys }
            if (l1Groups.isEmpty()) return MemoryProcessingReport(0, 0, 0, "정리할 L2 Topic이 없습니다.")
            val model = ModelStorageManager.getConversationModelFile(appContext)
                ?: error("그래프 정리에 사용할 대화 모델을 선택해주세요.")
            measuredStatus = MemoryProcessorStatus.Switching(model.name)
            engineManager.loadModelAwait(model).getOrThrow()

            l1Groups.values.forEachIndexed { index, topics ->
                if (topics.size < 2) return@forEachIndexed
                attempted++
                measuredStatus = MemoryProcessorStatus.CleaningGraph("L2", index, l1Groups.size, topics.first().l1Label)
                var raw = ""
                var retryRaw: String? = null
                try {
                    require(topics.size <= 20) { "${topics.first().l1Label}의 L2가 20개를 넘어 범위를 나눠야 합니다." }
                    val examples = assignments.groupBy { it.l1Key to it.l2Key }.mapValues { (_, links) ->
                        links.mapNotNull { claimsById[it.claimId]?.expression }.distinct().take(2)
                    }
                    raw = predict(MemoryL2Cleaner.prompt(topics, model.absolutePath, examples))
                    val firstResult = runCatching { MemoryL2Cleaner.parse(raw, topics) }
                    val groups = firstResult.getOrElse {
                        retryRaw = predict(MemoryL2Cleaner.retryPrompt(topics, model.absolutePath))
                        MemoryL2Cleaner.parse(retryRaw.orEmpty(), topics)
                    }
                    if (retryRaw != null) cleaningTrace.append("L2 ${topics.first().l1Label}: 재시도 성공\n")
                    groups.filter { it.members.size > 1 }.forEach { group ->
                        memoryRepository.mergeL2Topics(group.canonical.l1Key, group.canonical.l2Key,
                            group.canonical.l2Label, group.members.map { it.l2Key to it.l2Label })
                        mergedTopics += group.members.map { it.l1Key to it.l2Key }
                        mergedTopics += group.canonical.l1Key to group.canonical.l2Key
                    }
                    succeeded++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failed++
                    errors += "L2 ${topics.first().l1Label}: ${error.message}".take(240)
                    cleaningTrace.append("L2 ${topics.first().l1Label}\n")
                        .append("raw=${raw.take(1200)}\n")
                    retryRaw?.let { cleaningTrace.append("retry_raw=${it.take(1200)}\n") }
                    cleaningTrace.append("error=${error.message}\n\n")
                }
            }

            assignments = memoryRepository.getTopicAssignments()
            val candidates = MemoryL2Cleaner.candidates(assignments)
                .filter { onlyL1Keys == null || it.l1Key in onlyL1Keys }
            val allTimes = memoryRepository.getEffectiveClaimTimes(claimsById.keys.toList())
            candidates.forEachIndexed { index, topic ->
                val claims = assignments.filter { it.l1Key == topic.l1Key && it.l2Key == topic.l2Key }
                    .mapNotNull { claimsById[it.claimId] }.distinctBy { it.id }
                    .sortedWith(compareBy({ allTimes[it.id] ?: it.createdAt }, { it.id }))
                if (claims.size < 2) {
                    memoryRepository.replaceClaimRelationsForTopic(topic.l1Key, topic.l2Key, emptyList(),
                        GraphProfileProjector.fingerprint(claims, allTimes))
                    mergedTopics += topic.l1Key to topic.l2Key
                    return@forEachIndexed
                }
                attempted++
                measuredStatus = MemoryProcessorStatus.CleaningGraph("L3", index, candidates.size, topic.l2Label)
                var raw = ""
                try {
                    raw = predict(MemoryL3Cleaner.prompt(topic, claims, allTimes, model.absolutePath))
                    val proposals = MemoryL3Cleaner.parse(raw, claims)
                    val relations = MemoryL3Cleaner.resolve(topic, proposals, allTimes, System.currentTimeMillis())
                    memoryRepository.replaceClaimRelationsForTopic(topic.l1Key, topic.l2Key, relations,
                        GraphProfileProjector.fingerprint(claims, allTimes))
                    mergedTopics += topic.l1Key to topic.l2Key
                    succeeded++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failed++
                    errors += "L3 ${topic.l1Label}/${topic.l2Label}: ${error.message}".take(240)
                    cleaningTrace.append("L3 ${topic.l1Label}/${topic.l2Label}\n")
                        .append("raw=${raw.take(1200)}\nerror=${error.message}\n\n")
                }
            }
            return MemoryProcessingReport(attempted, succeeded, failed,
                "그래프 정리 ${attempted}개 그룹: 성공 ${succeeded}개 · 실패 ${failed}개" +
                    errors.joinToString(separator = "\n", prefix = if (errors.isEmpty()) "" else "\n"),
                affectedTopics = mergedTopics, classificationTrace = cleaningTrace.toString().takeIf { it.isNotBlank() })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return MemoryProcessingReport(attempted, succeeded, failed + 1,
                "그래프 정리 중단: ${error.message ?: "알 수 없는 오류"}")
        } finally {
            try { withContext(NonCancellable) { releaseModelMeasured() } }
            finally { measuredStatus = MemoryProcessorStatus.Idle; processingMutex.unlock() }
        }
    }

    override suspend fun reclassifyProfiles(): MemoryProcessingReport {
        if (!processingMutex.tryLock()) return MemoryProcessingReport(0, 0, 0, "메모리 정리가 이미 실행 중입니다.")
        try {
            val claims = memoryRepository.getAllAtomicClaims()
            if (claims.isEmpty()) return MemoryProcessingReport(0, 0, 0, "재분류할 atomic memory가 없습니다.")
            val model = ModelStorageManager.getConversationModelFile(appContext)
                ?: error("profile_type 재분류에 사용할 대화 모델을 설정에서 선택해주세요.")
            measuredStatus = MemoryProcessorStatus.Switching(model.name)
            engineManager.loadModelAwait(model).getOrThrow()
            val claimTimes = memoryRepository.getEffectiveClaimTimes(claims.map { it.id })
            return MemoryProfileReclassification.run(
                claims = claims,
                modelPath = model.absolutePath,
                predict = ::predict,
                update = memoryRepository::updateAtomicClaimProfileType,
                onProgress = { completed, total, id -> measuredStatus = MemoryProcessorStatus.Profiling(completed, total, id) },
                claimTime = { claim -> claimTimes[claim.id] }
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return MemoryProcessingReport(0, 0, 0, "profile_type 재분류 중단: ${error.message}")
        } finally {
            try {
                withContext(NonCancellable) { releaseModelMeasured() }
            } finally {
                measuredStatus = MemoryProcessorStatus.Idle
                processingMutex.unlock()
            }
        }
    }

    override suspend fun reclassifyTopics(): MemoryProcessingReport {
        if (!processingMutex.tryLock()) return MemoryProcessingReport(0, 0, 0, "메모리 정리가 이미 실행 중입니다.")
        try {
            while (memoryRepository.backfillFieldStatements(limit = 100) > 0) Unit
            val claims = memoryRepository.getAllAtomicClaims()
            if (claims.isEmpty()) return MemoryProcessingReport(0, 0, 0, "재분류할 atomic memory가 없습니다.")
            val model = ModelStorageManager.getConversationModelFile(appContext)
                ?: error("Topic 재분류에 사용할 대화 모델을 선택해주세요.")
            measuredStatus = MemoryProcessorStatus.Switching(model.name)
            engineManager.loadModelAwait(model).getOrThrow()
            val weatherHistories = historyRepository.getAllRecords()
            val claimsById = claims.associateBy { it.id }
            return MemoryTopicReclassification.run(
                claims = claims,
                modelPath = model.absolutePath,
                predict = ::predict,
                existing = memoryRepository::getTopicAssignments,
                replace = { id, pairs ->
                    memoryRepository.replaceTopicAssignments(id, pairs)
                    claimsById[id]?.let { attachConversationDayWeather(it, pairs, weatherHistories) }
                },
                onProgress = { completed, total, id ->
                    measuredStatus = MemoryProcessorStatus.ReclassifyingTopics(completed, total, id)
                }
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return MemoryProcessingReport(0, 0, 0, "Topic 재분류 중단: ${error.message}")
        } finally {
            try {
                withContext(NonCancellable) { releaseModelMeasured() }
            } finally {
                measuredStatus = MemoryProcessorStatus.Idle
                processingMutex.unlock()
            }
        }
    }

    override suspend fun rebuildTopicAssignmentsFromAtomic(): MemoryProcessingReport {
        if (!processingMutex.tryLock()) return MemoryProcessingReport(0, 0, 0, "메모리 정리가 이미 실행 중입니다.")
        try {
            // Field-only facts are stored as statements. Mirror any that predate the atomic
            // pipeline before taking the graph snapshot, including when no pending queue exists.
            var backfilled = 0
            while (true) {
                val count = memoryRepository.backfillFieldStatements(limit = 100)
                backfilled += count
                if (count < 100) break
            }
            val claims = memoryRepository.getAllAtomicClaims()
            if (claims.isEmpty()) return MemoryProcessingReport(0, 0, 0, "재구축할 atomic memory가 없습니다.")
            val model = ModelStorageManager.getConversationModelFile(appContext)
                ?: error("그래프 재구축에 사용할 대화 모델을 선택해주세요.")
            measuredStatus = MemoryProcessorStatus.Switching(model.name)
            engineManager.loadModelAwait(model).getOrThrow()
            val staged = linkedMapOf<String, List<MemoryTopicPair>>()
            val stagedAssignments = mutableListOf<MemoryTopicAssignmentEntity>()
            val trace = StringBuilder()
            claims.forEachIndexed { index, claim ->
                measuredStatus = MemoryProcessorStatus.ReclassifyingTopics(index, claims.size, claim.id)
                try {
                    trace.append("${index + 1}. ${claim.expression} {${claim.id}}\n")
                    // Reuse only names produced earlier in this rebuild, never the old graph.
                    val pairs = MemoryTopicClassifier.classify(claim, stagedAssignments, model.absolutePath,
                        ::predict) { trace.append(it).append('\n') }
                    staged[claim.id] = pairs
                    stagedAssignments += pairs.map { pair ->
                        MemoryTopicAssignmentEntity(claim.id, pair.l1Key, pair.l1Label,
                            pair.l2Key, pair.l2Label, 0L)
                    }
                    trace.append("parsed=${pairs.joinToString { "${it.l1Key}/${it.l2Label}" }}\n\n")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    trace.append("error=${error.message}\n")
                    return MemoryProcessingReport(claims.size, 0, 1,
                        "${index + 1}/${claims.size}번째 기억 분류 실패: ${error.message}. 기존 그래프를 유지했습니다.",
                        classificationTrace = trace.toString())
                }
            }
            memoryRepository.replaceGraphTopicAssignments(staged)
            return MemoryProcessingReport(claims.size, claims.size, 0,
                "atomic memory ${claims.size}개(필드 사실에서 추가한 ${backfilled}개 포함)를 새 프롬프트로 분류하고 그래프 연결을 교체했습니다.",
                classificationTrace = trace.toString())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return MemoryProcessingReport(0, 0, 1,
                "그래프 재구축 중단: ${error.message ?: "알 수 없는 오류"}")
        } finally {
            try { withContext(NonCancellable) { releaseModelMeasured() } }
            finally { measuredStatus = MemoryProcessorStatus.Idle; processingMutex.unlock() }
        }
    }

    override suspend fun refreshProfiles(onlyTopics: Set<Pair<String, String>>?): MemoryProcessingReport {
        if (!processingMutex.tryLock()) return MemoryProcessingReport(0, 0, 0, "메모리 정리가 이미 실행 중입니다.")
        try {
            // Relations can connect facts across topics, so replace the complete projection atomically.
            val claims = memoryRepository.getAllAtomicClaims()
            val assignments = memoryRepository.getTopicAssignments()
            val claimTimes = memoryRepository.getEffectiveClaimTimes(claims.map { it.id })
            val linkedHistories = historyRepository.getAllRecords().associateBy { it.id }
            measuredStatus = MemoryProcessorStatus.CleaningProfiles(0, 1, "사실 기반 프로필")
            val entries = GraphProfileProjector.project(assignments, claims,
                memoryRepository.getClaimRelations(), claimTimes,
                { claim -> linkedHistories[claim.historyId] })
            memoryRepository.replaceProfileEntries(entries)
            return MemoryProcessingReport(claims.size, entries.size, 0,
                "사실 기반 프로필 ${entries.size}개 갱신")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return MemoryProcessingReport(0, 0, 0, "프로필 정리 중단: ${error.message}")
        } finally {
            measuredStatus = MemoryProcessorStatus.Idle
            processingMutex.unlock()
        }
    }

    override suspend fun processPendingBatch(maxItems: Int): MemoryProcessingReport {
        if (!processingMutex.tryLock()) {
            return MemoryProcessingReport(0, 0, 0, "메모리 정리가 이미 실행 중입니다.")
        }

        var pendingItems = emptyList<PendingExtractionEntity>()
        var succeeded = 0
        var failed = 0
        var classified = 0
        var classificationFailed = 0
        val affectedTopics = mutableSetOf<Pair<String, String>>()
        val classifiedL1Keys = mutableSetOf<String>()
        var repairedMedia = 0
        var processingError: String? = null
        var qwenLoadMs = 0L
        var extractionMs = 0L
        val batchStartedAt = SystemClock.elapsedRealtime()
        val limit = maxItems.coerceIn(1, 20)

        try {
            memoryRepository.recoverStaleProcessing()
            memoryRepository.backfillFieldStatements(limit = limit * 4)
            pendingItems = memoryRepository.getPendingAtomicExtractions(limit = limit)
            val backlog = memoryRepository.getUnclassifiedAtomicClaims(limit = 1)
            val missedMedia = memoryRepository.missedMediaFeedback(limit = 100)
            if (pendingItems.isEmpty() && backlog.isEmpty() && missedMedia.isEmpty()) {
                return MemoryProcessingReport(0, 0, 0, "처리할 pending 메모리나 분류할 Topic이 없습니다.")
            }

            if (missedMedia.isNotEmpty()) {
                val histories = historyRepository.getAllRecords()
                missedMedia.forEach { pending ->
                    val source = memoryRepository.getMessage(pending.sourceMessageId) ?: return@forEach
                    val assistant = memoryRepository.getPreviousAssistantMessage(source.conversationId, source.createdAt)
                    if (memoryRepository.getMessageEntityLinks(source.id).isEmpty()) {
                        val linked = resolveRecoveredEntities(source.text, histories, assistant?.text)
                        memoryRepository.saveMessageEntityLinks(source.id, linked)
                    }
                    val claims = MediaFeedbackRecovery.recover(source.text, emptyList())
                    if (claims.isNotEmpty()) {
                        memoryRepository.saveExtractedFacts(source.id, pending.historyId, null, claims)
                        repairedMedia++
                    }
                }
            }

            if (pendingItems.isNotEmpty()) {
                val extractionModel = ModelStorageManager.getExtractionModelFile(appContext)
                    ?: error("메모리 추출 모델이 선택되지 않았습니다. 모델 관리에서 지정해주세요.")
                measuredStatus = MemoryProcessorStatus.Switching(extractionModel.name)
                val loadStartedAt = SystemClock.elapsedRealtime()
                engineManager.loadModelAwait(extractionModel).getOrThrow()
                qwenLoadMs = SystemClock.elapsedRealtime() - loadStartedAt
                val extractionStartedAt = SystemClock.elapsedRealtime()
                pendingItems.forEachIndexed { index, pending ->
                    measuredStatus = MemoryProcessorStatus.Processing(index, pendingItems.size, pending.sourceMessageId)
                    if (processClaimedPending(pending, extractionModel.absolutePath)) succeeded++ else failed++
                }
                extractionMs = SystemClock.elapsedRealtime() - extractionStartedAt
                releaseModelMeasured()
            }

            // The extraction transaction is already durable. A failed topic pass stays in this
            // backlog and can be retried from Status without extracting the original turn again.
            val unclassified = memoryRepository.getUnclassifiedAtomicClaims(limit = limit * 4)
            if (unclassified.isNotEmpty()) {
                val weatherHistories = historyRepository.getAllRecords()
                val topicModel = ModelStorageManager.getConversationModelFile(appContext)
                    ?: error("L1·L2 분류에 사용할 대화 모델이 선택되지 않았습니다.")
                measuredStatus = MemoryProcessorStatus.Switching(topicModel.name)
                engineManager.loadModelAwait(topicModel).getOrThrow()
                var existingTopics = memoryRepository.getTopicAssignments()
                unclassified.forEachIndexed { index, claim ->
                    measuredStatus = MemoryProcessorStatus.Classifying(index, unclassified.size, claim.id)
                    try {
                        val pairs = MemoryTopicClassifier.classify(claim, existingTopics,
                            topicModel.absolutePath, ::predict)
                        memoryRepository.replaceTopicAssignments(claim.id, pairs)
                        classifiedL1Keys += pairs.map { it.l1Key }
                        attachConversationDayWeather(claim, pairs, weatherHistories)
                        if (claim.profileType == "current" || claim.profileType == "preference") {
                            affectedTopics += pairs.map { it.l1Key to it.l2Key }
                        }
                        existingTopics = memoryRepository.getTopicAssignments()
                        classified++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        classificationFailed++
                        Log.w(TAG, "Topic classification failed for ${claim.id}", error)
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            processingError = error.message ?: "알 수 없는 메모리 처리 오류"
        } finally {
            try {
                withContext(NonCancellable) { releaseModelMeasured() }
            } finally {
                measuredStatus = MemoryProcessorStatus.Idle
                processingMutex.unlock()
            }
        }

        val totalMs = SystemClock.elapsedRealtime() - batchStartedAt
        val message = buildString {
            append("메모리 ${pendingItems.size}건 처리: 성공 ${succeeded}건, 실패 ${failed}건")
            append(" · Topic 분류 ${classified}건")
            if (repairedMedia > 0) append(" · 누락된 미디어 발화 복구 ${repairedMedia}건")
            if (classificationFailed > 0) append(" (실패 ${classificationFailed}건 · 다시 시도 가능)")
            append(" · 모델 로드 ${qwenLoadMs}ms / 추출 ${extractionMs}ms / 총 ${totalMs}ms")
            if (processingError != null) append(" · 처리 중단: $processingError")
        }
        Log.i(TAG, message)
        return MemoryProcessingReport(
            pendingItems.size + repairedMedia, succeeded + repairedMedia, failed, message,
            qwenLoadMs, extractionMs, 0L, totalMs, classified, classificationFailed, affectedTopics,
            classifiedL1Keys
        )
    }

    private suspend fun attachConversationDayWeather(
        claim: AtomicClaimEntity,
        topics: List<MemoryTopicPair>,
        histories: List<HistoryItem>
    ) {
        if (topics.none { it.l1Key == "WEATHER" }) return
        val message = memoryRepository.getMessage(claim.sourceMessageId) ?: return
        val weather = ConversationDayWeatherLinker.resolve(
            message.createdAt, histories, linkedHistoryId = claim.historyId
        ) ?: return
        if (memoryRepository.attachConversationDayWeather(claim, weather.id)) {
            Log.i(TAG, "Linked conversation-day weather ${weather.id} to claim ${claim.id}")
        }
    }

    private suspend fun processClaimedPending(pending: PendingExtractionEntity, modelPath: String): Boolean {
        if (!memoryRepository.markExtractionProcessing(pending.id)) return false

        return try {
            val sourceMessage = memoryRepository.getMessage(pending.sourceMessageId)
                ?: error("Source message not found: ${pending.sourceMessageId}")
            val linkedHistoryIds = (
                listOfNotNull(pending.historyId) +
                    memoryRepository.getContextLinksForMessage(pending.sourceMessageId).mapNotNull { it.historyId }
                ).distinct().take(4)
            val histories = historyRepository.getAllRecords().filter { it.id in linkedHistoryIds }
            val resolvedHistoryId = pending.historyId ?: linkedHistoryIds.singleOrNull()
            val history = resolvedHistoryId?.let { id -> histories.firstOrNull { it.id == id } }
            val entityLinks = memoryRepository.getMessageEntityLinks(pending.sourceMessageId)
            val entityContext = entityLinks.takeIf { it.isNotEmpty() }?.joinToString(
                prefix = "[대화에서 확인된 대상]\n", separator = "\n"
            ) { ref -> "${ref.type.name}: ${ref.label} (근거: ${ref.evidence})" }.orEmpty()
            val prompt = QwenAtomicClaimExtractor.buildPrompt(
                sourceMessage = sourceMessage,
                historyContext = listOf(entityContext, histories.toExtractionContext())
                    .filter(String::isNotBlank).joinToString("\n"),
                modelName = modelPath
            )
            val raw = predictAtomicJson(prompt)
            val result = QwenAtomicClaimExtractor.parse(
                rawText = raw,
                fallbackHistoryId = resolvedHistoryId
            )
            val claims = MediaFeedbackRecovery.recover(sourceMessage.text, result.claims)
            Log.i(
                TAG,
                "Extraction ${pending.sourceMessageId}: " +
                    claims.joinToString(prefix = "[", postfix = "]") { it.topic }
            )
            memoryRepository.saveExtractedFacts(
                sourceMessageId = pending.sourceMessageId,
                fallbackHistoryId = resolvedHistoryId,
                fallbackMediaId = history?.let(MediaCanonicalizer::firstMediaId),
                claims = claims
            )
            memoryRepository.markExtractionDone(pending.id)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            memoryRepository.markExtractionFailed(pending.id, error.message ?: "Unknown extraction error")
            false
        }
    }

    private suspend fun releaseModelMeasured() {
        val performance = PipelinePerformance.shared
        performance.phase(performance.active("graph"), "모델 해제 / 마무리")
        engineManager.releaseLoadedModelAwait()
    }

    private suspend fun predict(prompt: String): String = predictInternal(prompt, jsonOutput = false)

    private suspend fun predictAtomicJson(prompt: String): String = predictInternal(prompt, jsonOutput = true)

    private suspend fun predictInternal(prompt: String, jsonOutput: Boolean): String = suspendCancellableCoroutine { continuation ->
        val buffer = StringBuilder()
        val onToken: (String) -> Unit = { token -> buffer.append(token) }
        val onDone: (String, Int, Long) -> Unit = { fullText, _, _ ->
            if (continuation.isActive) continuation.resume(buffer.toString().ifBlank { fullText })
        }
        val onError: (String) -> Unit = { error ->
            if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException(error)))
        }
        if (jsonOutput) engineManager.predictJson(prompt, onToken, onDone, onError)
        else engineManager.predict(prompt, onToken, onDone, onError)
        continuation.invokeOnCancellation {
            engineManager.stopPrediction()
        }
    }

    private fun List<com.example.chatagent.feature.history.domain.HistoryItem>.toExtractionContext(): String {
        if (isEmpty()) return "연결된 History 없음"
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)
        return joinToString("\n\n") { item ->
            buildString {
                append("historyId=").append(item.id).append('\n')
                append("시각=").append(dateFormat.format(Date(item.timestamp)))
                item.locationAddress.takeIf(String::isNotBlank)?.let { append("\n장소=").append(it.take(160)) }
                if (item.isWalkRecord) {
                    append("\n산책=").append(item.walkDistanceMeters.toInt()).append("m, ")
                        .append(item.walkDurationSeconds / 60).append("분")
                    item.walkStepCount?.let { append(", ").append(it).append("걸음") }
                }
                item.weatherSummary.takeIf(String::isNotBlank)?.let { append("\n날씨=").append(it) }
                val tracks = item.playlist.take(5)
                if (tracks.isNotEmpty()) {
                    append("\n음악=").append(tracks.joinToString(" | ") { track ->
                        listOf(track.title, track.artist).filter(String::isNotBlank).joinToString(" - ").take(120)
                    })
                }
                item.note.takeIf(String::isNotBlank)?.let { append("\n메모=").append(it.replace('\n', ' ').take(300)) }
                append("\n경로 지점 수=").append(item.routePoints.size)
            }
        }
    }

    companion object {
        private const val TAG = "AtomicClaimProcessor"
        @Volatile
        private var INSTANCE: AtomicClaimExtractionProcessor? = null

        fun getInstance(
            context: Context,
            engine: InferenceEngine = LlamaEngineManager.getInstance(context),
            resolveRecoveredEntities: (String, List<HistoryItem>, String?) -> List<com.example.chatagent.feature.memory.domain.ContextEntityRef>
        ): AtomicClaimExtractionProcessor {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AtomicClaimExtractionProcessor(context.applicationContext, engine, resolveRecoveredEntities).also { INSTANCE = it }
            }
        }
    }
}
