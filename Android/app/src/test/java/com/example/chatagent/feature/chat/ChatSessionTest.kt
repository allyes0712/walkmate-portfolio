package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.clearConversationModel
import com.example.chatagent.feature.chat.application.clearEmbeddingModel
import com.example.chatagent.feature.chat.application.clearExtractionModel
import com.example.chatagent.feature.chat.application.clearMessages
import com.example.chatagent.feature.chat.application.clearQueryExtractorModel
import com.example.chatagent.feature.chat.application.confirmHistoryCandidate
import com.example.chatagent.feature.chat.application.deleteModel
import com.example.chatagent.feature.chat.application.loadModel
import com.example.chatagent.feature.chat.application.prepareForWalk
import com.example.chatagent.feature.chat.application.queueConversationSummaryOnExit
import com.example.chatagent.feature.chat.application.rebuildAllHistoryEmbeddings
import com.example.chatagent.feature.chat.application.refreshMemoryInspector
import com.example.chatagent.feature.chat.application.selectEmbeddingModel
import com.example.chatagent.feature.chat.application.selectExtractionModel
import com.example.chatagent.feature.chat.application.selectHistory
import com.example.chatagent.feature.chat.application.selectQueryExtractorModel
import com.example.chatagent.feature.chat.application.sendMessage
import com.example.chatagent.feature.chat.application.setHistoryEnabled
import com.example.chatagent.feature.chat.application.stopGeneration
import com.example.chatagent.feature.chat.application.summarizeConversationToMemo

import com.example.chatagent.feature.memory.application.cleanMemoryGraph
import com.example.chatagent.feature.memory.application.processPendingMemoryUpdates
import com.example.chatagent.feature.memory.application.rebuildMemoryGraphFromAtomic
import com.example.chatagent.feature.memory.application.reclassifyMemoryProfiles
import com.example.chatagent.feature.memory.application.reclassifyMemoryTopics
import com.example.chatagent.feature.memory.application.refreshMemoryInspector
import com.example.chatagent.feature.memory.application.refreshMemoryProfiles
import com.example.chatagent.feature.memory.application.retryFailedMemoryUpdates
import android.net.Uri
import com.example.chatagent.capability.ai.application.AiTaskGate

import com.example.chatagent.feature.chat.data.db.*
import com.example.chatagent.feature.memory.data.db.*
import com.example.chatagent.platform.database.conversation.*
import com.example.chatagent.feature.memory.extraction.MemoryBatchProcessor
import com.example.chatagent.feature.memory.extraction.MemoryProcessingReport
import com.example.chatagent.feature.memory.extraction.MemoryProcessorStatus
import com.example.chatagent.capability.ai.model.AiModelStore
import com.example.chatagent.feature.chat.retrieval.ChatHistoryStore
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HistorySearchResult
import com.example.chatagent.feature.chat.retrieval.HybridHistorySearchResult
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.history.domain.HistoryItem
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

internal class FakeModels : AiModelStore {
    private var projector: File? = null
    override fun getProjectorFile() = projector
    override fun setProjectorFile(file: File?) { projector = file }
    val available = mutableListOf<File>()
    val deleted = mutableListOf<File>()
    var conversationClearCalls = 0
    var conversationFile: File? = null
    var extractionFile: File? = null
    var queryExtractorFile: File? = null
    var toolCallingFile: File? = null
    var embeddingFile: File? = null
    var copyCalls = 0
    override fun getAvailableModels() = available.toList()
    override fun getConversationModelFile(): File? = conversationFile
    override fun getExtractionModelFile(): File? = extractionFile
    override fun getQueryExtractorModelFile(): File? = queryExtractorFile
    override fun getToolCallingModelFile(): File? = toolCallingFile
    override fun getEmbeddingModelFile(): File? = embeddingFile
    override fun setConversationModelFile(file: File) { conversationFile = file }
    override fun setExtractionModelFile(file: File) { extractionFile = file }
    override fun setQueryExtractorModelFile(file: File) { queryExtractorFile = file }
    override fun setToolCallingModelFile(file: File) { toolCallingFile = file }
    override fun setEmbeddingModelFile(file: File) { embeddingFile = file }
    override fun clearConversationModel() { conversationClearCalls++ }
    override fun clearExtractionModel() { extractionFile = null }
    override fun clearQueryExtractorModel() { queryExtractorFile = null }
    override fun clearToolCallingModel() { toolCallingFile = null }
    override fun clearEmbeddingModel() { embeddingFile = null }
    override fun getDisplayName(uri: Uri) = "model"
    override suspend fun copyModelFromUri(sourceUri: Uri, targetFileName: String, onProgress: (Float) -> Unit): Result<File> {
        copyCalls++
        return Result.success(File(targetFileName))
    }
    override suspend fun deleteModel(file: File): Result<Unit> {
        deleted += file
        available.removeAll { it.absolutePath == file.absolutePath }
        return Result.success(Unit)
    }
}

internal class FakeHistory : ChatHistoryStore {
    override val records = MutableStateFlow<List<HistoryItem>>(emptyList())
    override fun getAllRecords() = records.value
    override suspend fun linkPhoto(historyId: String, uri: String) {
            val record = getAllRecords().single { it.id == historyId }
            updateRecord(record.copy(linkedPhotoUris = (record.linkedPhotoUris + uri).distinct()))
        }
        override suspend fun updateRecord(item: HistoryItem) { records.value = records.value.map { if (it.id == item.id) item else it } }
    override suspend fun searchTimestampCandidateIds(temporal: TemporalQuery) = records.value.filter { temporal.matchesTimestamp(it.timestamp) }.map { it.id }
    override suspend fun searchFieldConditionMatches(candidateIds: List<String>, conditions: List<com.example.chatagent.feature.chat.retrieval.query.QueryCondition>) =
        conditions.associateWith { condition ->
            if (condition.field == "ACTIVITY" && condition.value.contains("산책"))
                records.value.filter { it.id in candidateIds && it.isWalkRecord }.map { it.id }.toSet()
            else emptySet()
        }
    override suspend fun searchHistorySemantically(query: String, model: TextEmbeddingModel, topK: Int) = emptyList<HybridHistorySearchResult>()
    override suspend fun searchHistory(query: String, mode: HistorySearchMode, model: TextEmbeddingModel?, temporalEvidence: TemporalEvidence?, topK: Int) = emptyList<HistorySearchResult>()
    override suspend fun rebuildAllHistoryEmbeddings(model: TextEmbeddingModel) {}
    override suspend fun rebuildHistoryEmbedding(historyId: String, model: TextEmbeddingModel) {}
    override suspend fun getStoredHistoryEmbeddings() = emptyList<StoredHistoryEmbedding>()
}

internal class FakeProcessor : MemoryBatchProcessor {
    override val status = MutableStateFlow<MemoryProcessorStatus>(MemoryProcessorStatus.Idle)
    var batches = 0
    var profileRuns = 0
    var topicRuns = 0
    var rebuildRuns = 0
    var cleaningRuns = 0
    var graphRuns = 0
    var lastCleaningTopics: Set<Pair<String, String>>? = null
    var nextBatchReport = MemoryProcessingReport(0, 0, 0, "empty")
    override suspend fun processPendingBatch(maxItems: Int): MemoryProcessingReport {
        batches++
        return nextBatchReport
    }
    override suspend fun processNextIfReady() = false
    override suspend fun reclassifyProfiles(): MemoryProcessingReport {
        profileRuns++
        return MemoryProcessingReport(1, 1, 0, "profile test complete")
    }
    override suspend fun reclassifyTopics(): MemoryProcessingReport {
        topicRuns++
        return MemoryProcessingReport(1, 1, 0, "topic test complete")
    }
    override suspend fun rebuildTopicAssignmentsFromAtomic(): MemoryProcessingReport {
        rebuildRuns++
        return MemoryProcessingReport(1, 1, 0, "fresh graph topics complete",
            classificationTrace = "raw={\"topics\":[]}")
    }
    override suspend fun cleanGraph(onlyL1Keys: Set<String>?): MemoryProcessingReport {
        graphRuns++
        return MemoryProcessingReport(0, 0, 0, "graph test complete")
    }
    override suspend fun refreshProfiles(onlyTopics: Set<Pair<String, String>>?): MemoryProcessingReport {
        cleaningRuns++
        lastCleaningTopics = onlyTopics
        return MemoryProcessingReport(0, 0, 0, "profile cleaning test complete")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSessionTest {
    private fun session(scope: CoroutineScope, engine: FakeEngine, memory: FakeMemory, history: FakeHistory = FakeHistory(), processor: FakeProcessor = FakeProcessor(), models: FakeModels = FakeModels(), modelPath: String? = null, embedding: FakeEmbedding = FakeEmbedding()) =
        ChatSession(ChatDependencies(engine, embedding, history, memory.also { it.history = history }, processor,
            AiTaskGate(), models, FakeTelemetry, elapsedMillis = { 100L }, modelPath = modelPath,
            computationDispatcher = scope.coroutineContext[kotlin.coroutines.ContinuationInterceptor] as CoroutineDispatcher), scope)

    @Test fun photoFollowUpUsesSamePhotoAndPersistsBothTurns() = runTest {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val models = FakeModels().apply {
                available += File(dir, "google_gemma-4-E2B-it-Q4_K_M.gguf").apply { createNewFile() }
                available += File(dir, "mmproj-first.gguf").apply { createNewFile() }
                available += File(dir, "mmproj-selected.gguf").apply { createNewFile(); setProjectorFile(this) }
            }
            val prompts = mutableListOf<String>()
            val memory = FakeMemory()
            val history = FakeHistory()
            memory.history = history
            val chat = ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), history, memory,
                FakeProcessor(), AiTaskGate(), models, FakeTelemetry, elapsedMillis = { 1L },
                preparePhoto = { File(dir, "prepared.jpg").apply { createNewFile() } },
                visionTests = com.example.chatagent.feature.chat.application.VisionTestRunner { model, projector, image, prompt, _, _ ->
                    assertEquals("mmproj-selected.gguf", projector.name)
                    assertTrue(image.isFile)
                    prompts += prompt.format(model)
                    com.example.chatagent.feature.chat.application.VisionTestResult("사진 답변", 2, 10)
                }), backgroundScope)
            runCurrent()
            assertTrue(chat.sendMessage("", photoUri = "content://photos/a"))
            runCurrent()
            assertTrue(chat.sendMessage("오른쪽은?", photoUri = "content://photos/a"))
            runCurrent()
            assertTrue(prompts.last().contains("<|turn>model\n사진 답변<turn|>"))
            assertTrue(prompts.last().contains("<|turn>user\n<__media__>\n오른쪽은?"))
            assertEquals(4, memory.messages.count { it.photoUri == "content://photos/a" })
            assertTrue(chat.sendMessage("새 사진", photoUri = "content://photos/b"))
            runCurrent()
            assertFalse(prompts.last().contains("오른쪽은?"))
            assertFalse(File(dir, "prepared.jpg").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun deletingSelectedModelCompletesAndClearsAllAssignments() = runTest {
        val file = File("selected.gguf")
        val models = FakeModels().apply {
            available += file
            conversationFile = file
            extractionFile = file
            queryExtractorFile = file
            toolCallingFile = file
            embeddingFile = file
        }
        val engine = FakeEngine()
        val embedding = FakeEmbedding()
        val chat = session(backgroundScope, engine, FakeMemory(), models = models, embedding = embedding)
        runCurrent()

        chat.deleteModel(file)
        runCurrent()

        assertEquals(listOf(file), models.deleted)
        assertTrue(embedding.unloaded)
        assertTrue(models.getAvailableModels().isEmpty())
        assertEquals(1, models.conversationClearCalls)
        assertNull(models.extractionFile)
        assertNull(models.queryExtractorFile)
        assertNull(models.toolCallingFile)
        assertNull(chat.uiState.value.toolCallingModelFile)
        assertNull(models.embeddingFile)
        assertFalse(chat.uiState.value.isDeletingModel)
        assertTrue(chat.uiState.value.notice?.contains("모델을 삭제했습니다") == true)
        chat.close()
    }

    @Test fun routeConversationPreservesRawMessageAndResolvedHistoryForExtraction() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "walk", isWalkRecord = true, routePoints = listOf(
                com.google.android.gms.maps.model.LatLng(37.0, 127.0),
                com.google.android.gms.maps.model.LatLng(37.1, 127.1))))
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.selectHistory("walk")
        runCurrent()
        chat.sendMessage("그 길은 그냥 그랬어")
        runCurrent()
        val user = memory.messages.single { it.role == "user" }
        assertEquals("그 길은 그냥 그랬어", user.text)
        assertEquals(1, engine.prompts.size)
        assertTrue(engine.prompts.single().contains("[RESPONSE TASK: CONVERSATION]"))
        assertEquals(listOf("walk"), chat.conversationContext.activeHistoryIds)
        assertTrue(memory.contextLinks.any { it.messageId == user.id && it.historyId == "walk" })
        chat.close()
    }

    @Test fun manuallySelectedHistoryStaysLinkedDuringConversationAboutNewWeatherSubject() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "selected", note = "직접 선택한 산책 기록"))
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.selectHistory("selected")
        runCurrent()

        chat.sendMessage("비가 와서 좋았어")
        runCurrent()
        val user = memory.messages.single { it.role == "user" }
        assertEquals(1, engine.prompts.size)

        assertEquals(listOf("selected"), chat.conversationContext.activeHistoryIds)
        assertEquals("selected", chat.uiState.value.selectedHistoryId)
        assertTrue(memory.contextLinks.any { it.messageId == user.id && it.historyId == "selected" })
        engine.done!!("비가 왔구나", 1, 1)
        runCurrent()
        chat.queueConversationSummaryOnExit()
        runCurrent()
        assertEquals("selected", memory.pendingSummaries.single().historyId)
        chat.close()
    }

    @Test fun changingSelectedHistoryQueuesSummaryForPreviousConversation() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "first"), HistoryItem(id = "second"))
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.selectHistory("first")
        runCurrent()
        chat.sendMessage("첫 기록에 대해 이야기했어")
        runCurrent()
        assertEquals(1, engine.prompts.size)
        engine.done!!("그랬구나", 1, 1)
        runCurrent()

        chat.selectHistory("second")
        runCurrent()
        assertEquals("first", memory.pendingSummaries.single().historyId)
        assertEquals("second", chat.uiState.value.selectedHistoryId)
        chat.close()
    }

    @Test fun statusMemoryActionProcessesSummaryRequestedByChat() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "selected")) }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.selectHistory("selected")
        runCurrent()
        chat.sendMessage("그날 바람이 시원했어")
        runCurrent()
        assertEquals(1, engine.prompts.size)
        engine.done!!("시원했구나", 1, 1)
        runCurrent()
        assertTrue(memory.pendingSummaries.isEmpty())

        chat.queueConversationSummaryOnExit()
        runCurrent()
        chat.memoryRuntime.processPendingMemoryUpdates()
        runCurrent()
        assertEquals("selected", memory.pendingSummaries.single().historyId)
        chat.close()
    }

    @Test fun manuallySelectedHistoryWinsOverConversationalDateAndActivityLink() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "selected", timestamp = 1L, isWalkRecord = true),
                HistoryItem(id = "today", timestamp = System.currentTimeMillis(), isWalkRecord = true)
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.selectHistory("selected")
        runCurrent()

        chat.sendMessage("오늘 산책했는데 시원했어")
        runCurrent()
        assertEquals(1, engine.prompts.size)

        assertEquals(listOf("selected"), chat.conversationContext.activeHistoryIds)
        assertEquals("selected", chat.uiState.value.selectedHistoryId)
        assertTrue(memory.contextLinks.any { it.historyId == "selected" })
        assertFalse(memory.contextLinks.any { it.historyId == "today" })
        engine.done!!("선택한 기록에 대해 이야기할게", 1, 1)
        runCurrent()
        chat.close()
    }

    @Test fun conversationPersistsStandaloneEntityAndResolvesTypedFollowUp() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val chat = session(backgroundScope, engine, memory)
        runCurrent()
        chat.sendMessage("한강공원에서 비가 왔어")
        runCurrent()
        engine.done!!("""{"request":{"type":"conversation"}}""", 1, 1)
        runCurrent()
        engine.done!!("""{"request":{"outputs":[],"aggregations":[]}}""", 1, 1)
        runCurrent()
        assertEquals(2, memory.entityLinks.values.single().size)
        assertEquals(2, chat.conversationContext.activeEntities.size)
        engine.done!!("그랬구나", 1, 1)
        runCurrent()

        chat.sendMessage("그 장소는 다시 가고 싶어")
        runCurrent()
        engine.done!!("""{"request":{"type":"conversation"}}""", 1, 1)
        runCurrent()
        engine.done!!("""{"request":{"outputs":[],"aggregations":[]}}""", 1, 1)
        runCurrent()
        val latest = memory.messages.last { it.role == "user" }
        assertEquals(listOf("한강공원"), memory.entityLinks[latest.id]?.map { it.label })
        chat.close()
    }

    @Test fun newStandaloneMediaSubjectClearsStaleHistoryFocus() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, "old-history")
            messages += ChatMessageEntity("previous", "conversation", "user", "그날 기록", 1L)
        }
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "old-history", timestamp = 1L, note = "예전 산책"))
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.sendMessage("요즘 재즈를 좋아해")
        runCurrent()
        engine.done!!("""{"type":"conversation"}""", 1, 1)
        runCurrent()
        engine.done!!("""{"media":{"evidence":["재즈"]}}""", 1, 1)
        runCurrent()
        assertTrue(chat.conversationContext.activeHistoryIds.isEmpty())
        assertEquals(null, chat.uiState.value.selectedHistoryId)
        assertEquals(listOf("재즈"), chat.conversationContext.activeEntities.map { it.label })
        chat.close()
    }

    @Test fun retryFailedMemoryActionRequeuesAndProcessesWithoutReextractingDoneItems() = runTest {
        val processor = FakeProcessor()
        val memory = FakeMemory().apply { failedExtractions = 2 }
        val models = FakeModels().apply { extractionFile = File("extract.gguf") }
        val chat = session(backgroundScope, FakeEngine(), memory, processor = processor, models = models)
        runCurrent()
        chat.refreshMemoryInspector()
        runCurrent()
        chat.memoryRuntime.retryFailedMemoryUpdates()
        runCurrent()
        assertEquals(0, memory.failedExtractions)
        assertEquals(1, processor.batches)
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.lastProcessResult!!.contains("실패 2건 재시도"))
        assertFalse(chat.uiState.value.isMemoryProcessing)
        chat.close()
    }

    @Test fun retryFailedMemoryActionRequiresTheRelevantModel() = runTest {
        val processor = FakeProcessor()
        val memory = FakeMemory().apply { failedExtractions = 1 }
        val chat = session(backgroundScope, FakeEngine(), memory, processor = processor)
        runCurrent()
        chat.refreshMemoryInspector()
        runCurrent()
        chat.memoryRuntime.retryFailedMemoryUpdates()
        runCurrent()
        assertEquals(1, memory.failedExtractions)
        assertEquals(0, processor.batches)
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.lastProcessResult!!.contains("모델"))
        chat.close()
    }

    @Test fun topicDebugActionRerunsExistingAssignmentsAndPublishesResult() = runTest {
        val processor = FakeProcessor()
        val models = FakeModels().apply { conversationFile = File("gemma.gguf") }
        val chat = session(backgroundScope, FakeEngine(), FakeMemory(), processor = processor, models = models)
        runCurrent()
        chat.memoryRuntime.reclassifyMemoryTopics()
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.isTopicReclassifying)
        runCurrent()
        assertEquals(1, processor.topicRuns)
        assertEquals(1, processor.cleaningRuns)
        assertEquals(0, processor.batches)
        assertFalse(chat.memoryRuntime.uiState.value.memoryInspector.isTopicReclassifying)
        assertEquals("topic test complete\ngraph test complete\nprofile cleaning test complete",
            chat.memoryRuntime.uiState.value.memoryInspector.lastTopicReclassificationResult)
        chat.close()
    }

    @Test fun atomicGraphRebuildShowsBeforeAndAfterWithoutRefreshingProfiles() = runTest {
        val processor = FakeProcessor()
        val models = FakeModels().apply { conversationFile = File("gemma.gguf") }
        val chat = session(backgroundScope, FakeEngine(), FakeMemory(), processor = processor, models = models)
        runCurrent()
        chat.memoryRuntime.rebuildMemoryGraphFromAtomic()
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.isGraphRebuilding)
        runCurrent()
        assertEquals(1, processor.rebuildRuns)
        assertEquals(0, processor.profileRuns)
        assertEquals(0, processor.cleaningRuns)
        assertNotNull(chat.memoryRuntime.uiState.value.memoryInspector.graphBeforeRebuild)
        assertNotNull(chat.memoryRuntime.uiState.value.memoryInspector.graphAfterRebuild)
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.graphRebuildClassificationTrace.orEmpty().contains("raw="))
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.lastGraphRebuildResult.orEmpty()
            .contains("프로필은 변경하지 않았습니다"))
        assertFalse(chat.memoryRuntime.uiState.value.memoryInspector.isGraphRebuilding)
        chat.close()
    }

    @Test fun profileDebugActionUsesDedicatedProcessorAndPublishesResult() = runTest {
        val processor = FakeProcessor()
        val models = FakeModels().apply { conversationFile = File("gemma.gguf") }
        val chat = session(backgroundScope, FakeEngine(), FakeMemory(), processor = processor, models = models)
        runCurrent()
        chat.memoryRuntime.reclassifyMemoryProfiles()
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.isProfileReclassifying)
        runCurrent()
        assertEquals(1, processor.profileRuns)
        assertEquals(1, processor.cleaningRuns)
        assertEquals(0, processor.batches)
        assertFalse(chat.memoryRuntime.uiState.value.memoryInspector.isProfileReclassifying)
        assertFalse(chat.uiState.value.isMemoryProcessing)
        assertEquals("profile test complete\ngraph test complete\nprofile cleaning test complete",
            chat.memoryRuntime.uiState.value.memoryInspector.lastProfileReclassificationResult)
        chat.close()
    }

    @Test fun profileCleaningActionRunsFromStatusAndPublishesResult() = runTest {
        val processor = FakeProcessor()
        val models = FakeModels().apply { conversationFile = File("gemma.gguf") }
        val chat = session(backgroundScope, FakeEngine(), FakeMemory(), processor = processor, models = models)
        runCurrent()
        chat.memoryRuntime.refreshMemoryProfiles()
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.isProfileCleaning)
        runCurrent()
        assertEquals(1, processor.cleaningRuns)
        assertFalse(chat.memoryRuntime.uiState.value.memoryInspector.isProfileCleaning)
        assertEquals("profile cleaning test complete", chat.memoryRuntime.uiState.value.memoryInspector.lastProfileCleaningResult)
        chat.close()
    }

    @Test fun memoryStagesRunExtractionGraphAndProfileSeparately() = runTest {
        val processor = FakeProcessor().apply {
            nextBatchReport = MemoryProcessingReport(1, 1, 0, "classified",
                affectedTopics = setOf("HEALTH" to "cold"))
        }
        val models = FakeModels().apply { conversationFile = File("gemma.gguf") }
        val chat = session(backgroundScope, FakeEngine(), FakeMemory(), processor = processor, models = models)
        runCurrent()
        chat.memoryRuntime.processPendingMemoryUpdates()
        runCurrent()
        assertEquals(1, processor.batches)
        assertEquals(0, processor.graphRuns)
        assertEquals(0, processor.cleaningRuns)

        chat.memoryRuntime.cleanMemoryGraph()
        runCurrent()
        assertEquals(1, processor.graphRuns)
        assertEquals(0, processor.cleaningRuns)

        chat.memoryRuntime.refreshMemoryProfiles()
        runCurrent()
        assertEquals(1, processor.cleaningRuns)
        chat.close()
    }

    @Test fun profileDebugActionRequiresSelectedModel() = runTest {
        val processor = FakeProcessor()
        val chat = session(backgroundScope, FakeEngine(), FakeMemory(), processor = processor)
        runCurrent()
        chat.memoryRuntime.reclassifyMemoryProfiles()
        runCurrent()
        assertEquals(0, processor.profileRuns)
        assertFalse(chat.memoryRuntime.uiState.value.memoryInspector.isProfileReclassifying)
        assertTrue(chat.memoryRuntime.uiState.value.memoryInspector.lastProfileReclassificationResult!!.contains("모델"))
        chat.close()
    }

    @Test fun preparingForWalkReleasesConversationAndEmbeddingModels() = runTest {
        val engine = FakeEngine()
        val embedding = FakeEmbedding()
        val chat = session(backgroundScope, engine, FakeMemory(), embedding = embedding)
        runCurrent()

        chat.prepareForWalk()

        assertTrue(engine.status.value is com.example.chatagent.platform.ai.runtime.EngineStatus.Unloaded)
        assertTrue(embedding.unloaded)
        assertFalse(chat.uiState.value.isGenerating)
        chat.close()
    }

    @Test fun explicitPathIsSelectedWithoutLoadingUntilFirstMessage() = runTest {
        val file = java.nio.file.Files.createTempFile("chat-model-", ".gguf").toFile()
        try {
            file.writeText("GGUF")
            val engine = FakeEngine()
            val models = FakeModels()
            val chat = session(backgroundScope, engine, FakeMemory(), models = models, modelPath = file.absolutePath)
            runCurrent()
            assertTrue(engine.loads.isEmpty())
            assertEquals(file.absolutePath, models.conversationFile?.absolutePath)
            assertEquals(0, models.copyCalls)
            chat.close()
        } finally {
            file.delete()
        }
    }

    @Test fun invalidExplicitPathDoesNotFallBackToSavedSelection() = runTest {
        val engine = FakeEngine().apply { status.value = com.example.chatagent.platform.ai.runtime.EngineStatus.Unloaded }
        val models = FakeModels().apply { conversationFile = File("saved.gguf") }
        val missingPath = File(System.getProperty("java.io.tmpdir"), "missing-${java.util.UUID.randomUUID()}.gguf")
        val chat = session(backgroundScope, engine, FakeMemory(), models = models, modelPath = missingPath.absolutePath)
        runCurrent()
        assertTrue(engine.loads.isEmpty())
        assertTrue(chat.uiState.value.notice?.contains("읽을 수 없습니다") == true)
        chat.close()
    }

    @Test fun savedModelLoadsOnFirstMessage() = runTest {
        val engine = FakeEngine().apply { status.value = com.example.chatagent.platform.ai.runtime.EngineStatus.Unloaded }
        val models = FakeModels().apply { conversationFile = File("saved.gguf") }
        val chat = session(backgroundScope, engine, FakeMemory(), models = models)
        runCurrent()
        assertTrue(engine.loads.isEmpty())
        chat.setHistoryEnabled(false)
        chat.sendMessage("hello")
        runCurrent()
        assertEquals(listOf("saved.gguf"), engine.loads)
        chat.close()
    }

    @Test fun auxiliaryModelAssignmentsAreNotBlockedByConversationGeneration() = runTest {
        val engine = FakeEngine()
        val models = FakeModels()
        val chat = session(backgroundScope, engine, FakeMemory(), models = models)
        runCurrent()
        chat.setHistoryEnabled(false)
        chat.sendMessage("hello")
        runCurrent()
        assertTrue(chat.uiState.value.isGenerating)

        val extraction = File("extraction.gguf")
        val queryExtractor = File("query.gguf")
        val embedding = File.createTempFile("embedding-", ".gguf").apply { deleteOnExit() }
        chat.selectExtractionModel(extraction)
        chat.selectQueryExtractorModel(queryExtractor)
        chat.selectEmbeddingModel(embedding)

        assertEquals(extraction, models.extractionFile)
        assertEquals(queryExtractor, models.queryExtractorFile)
        assertEquals(embedding, models.embeddingFile)
        assertEquals(extraction, chat.uiState.value.extractionModelFile)
        assertEquals(queryExtractor, chat.uiState.value.queryExtractorModelFile)
        assertEquals(embedding, chat.uiState.value.embeddingModelFile)
        chat.close()
    }

    @Test fun busyEngineDeclinesMessageUntilTheDraftCanBeResent() = runTest {
        val engine = FakeEngine()
        val chat = session(backgroundScope, engine, FakeMemory())
        runCurrent()
        chat.setHistoryEnabled(false)
        val messagesBefore = chat.uiState.value.messages
        chat.dependencies.gate.run {
            assertFalse(chat.sendMessage("다시 보낼 질문"))
            assertEquals(messagesBefore, chat.uiState.value.messages)
            assertNotNull(chat.uiState.value.notice)
        }
        assertTrue(chat.sendMessage("다시 보낼 질문"))
        runCurrent()
        assertTrue(chat.uiState.value.messages.any { it.isUser && it.text == "다시 보낼 질문" })
        chat.close()
    }

    @Test fun cancellingAQueuedTurnLeavesTheCurrentEngineOwnerRunning() = runTest {
        val engine = FakeEngine()
        val chat = session(backgroundScope, engine, FakeMemory())
        runCurrent()
        val releaseEngine = CompletableDeferred<Unit>()
        // 다른 작업이 먼저 예약되고 채팅이 UI에서 접수된 직후, 다른 작업이 엔진을 획득한다.
        val owner = backgroundScope.launch {
            chat.dependencies.gate.run {
                engine.predict("공유 엔진 작업", {}, { _, _, _ -> }, {})
                releaseEngine.await()
            }
        }
        assertTrue(chat.sendMessage("대기 중인 질문"))
        runCurrent()
        assertTrue(chat.uiState.value.isGenerating)
        assertEquals(listOf("공유 엔진 작업"), engine.prompts)
        chat.stopGeneration()
        assertEquals(0, engine.stops)
        releaseEngine.complete(Unit)
        owner.join()
        runCurrent()
        assertFalse(chat.uiState.value.isGenerating)
        chat.close()
    }

    @Test fun cancellationDuringQueryExtractionDoesNotFallBackToAnswerGeneration() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val chat = session(backgroundScope, engine, memory)
        runCurrent()
        chat.sendMessage("어제 기록 알려줘")
        runCurrent()
        val extractionDone = engine.done!!
        chat.stopGeneration()
        runCurrent()
        extractionDone("{}", 1, 1)
        runCurrent()
        assertEquals("어제 기록 알려줘", memory.messages.single().text)
        assertEquals("user", memory.messages.single().role)
        assertFalse(chat.uiState.value.isGenerating)
        chat.close()
    }

    @Test fun stopPreventsLateReplyAndNewTurnUsesOwnCallbacks() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val chat = session(backgroundScope, engine, memory)
        runCurrent()
        chat.setHistoryEnabled(false)
        chat.sendMessage("hello")
        runCurrent()
        assertTrue(chat.uiState.value.isGenerating)
        val oldDone = engine.done!!
        engine.token!!("first")
        chat.stopGeneration()
        runCurrent()
        assertEquals(1, engine.stops)
        oldDone("late", 1, 1)
        runCurrent()
        assertFalse(memory.messages.any { it.text == "late" })
        chat.sendMessage("second")
        runCurrent()
        engine.done!!("answer", 1, 1)
        runCurrent()
        assertEquals("answer", chat.uiState.value.messages.last().text)
        assertTrue(memory.messages.any { it.role == "assistant" && it.text == "answer" })
        assertFalse(chat.uiState.value.isGenerating)
        chat.close()
    }

    @Test fun restoresCandidateAndConfirmsBeforeEnqueuingExtraction() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, null)
            messages.add(ChatMessageEntity("user", "conversation", "user", "그 날 이야기", 1L))
            messages.add(ChatMessageEntity("assistant", "conversation", "assistant", "기록 카드를 선택해주세요.", 2L))
            pending = PendingHistorySelectionEntity("conversation", "user", "assistant", "그 날 이야기", "one,two", 1L)
        }
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "one", locationAddress = "park"), HistoryItem(id = "two"))
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        assertEquals(listOf("one", "two"), chat.conversationContext.candidateHistoryIds)
        assertEquals(0, memory.queued)
        chat.confirmHistoryCandidate("one")
        runCurrent()
        assertNull(memory.pending)
        assertEquals(1, memory.queued)
        assertNotNull(chat.uiState.value.notice, engine.done)
        engine.done!!("confirmed answer", 1, 1)
        runCurrent()
        assertEquals("one", chat.uiState.value.selectedHistoryId)
        assertEquals("confirmed answer", chat.uiState.value.messages.last().text)
        chat.close()
    }

    @Test fun selectingCardReplacesAnAnswerMadeBeforeConfirmation() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, null)
            messages.add(ChatMessageEntity("user", "conversation", "user", "그날 어디였지?", 1L))
            messages.add(ChatMessageEntity("assistant", "conversation", "assistant", "여러 장소가 있어.", 2L))
            pending = PendingHistorySelectionEntity("conversation", "user", "assistant", "그날 어디였지?", "one,two", 1L)
        }
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "one", locationAddress = "첫 번째 장소"),
                HistoryItem(id = "two", locationAddress = "선택한 장소")
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()

        chat.confirmHistoryCandidate("two")
        runCurrent()

        assertEquals("two", chat.uiState.value.selectedHistoryId)
        assertTrue(engine.prompts.last().contains("선택한 장소"))
        assertTrue(engine.prompts.last().contains("[USER CONFIRMED HISTORY SELECTION]"))
        engine.done!!("선택한 장소 기록이야.", 1, 1)
        runCurrent()
        assertEquals("선택한 장소 기록이야.", chat.uiState.value.messages.last().text)
        chat.close()
    }

    @Test fun selectingCardAnswersRequestedFieldFromConfirmedRecord() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, null)
            messages.add(ChatMessageEntity("user", "conversation", "user", "그날 어디였지?", 1L))
            messages.add(ChatMessageEntity("assistant", "conversation", "assistant", "기록 카드를 선택해주세요.", 2L))
            pending = PendingHistorySelectionEntity("conversation", "user", "assistant", "그날 어디였지?", "one,two", 1L)
        }
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "one", timestamp = 1L, locationAddress = "첫 번째 장소"),
                HistoryItem(id = "two", timestamp = 2L, locationAddress = "선택한 장소")
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        val performance = com.example.chatagent.capability.ai.performance.PipelinePerformance.shared
        val performanceId = performance.begin("chat", "card selection test")
        performance.phase(performanceId, "카드 선택 대기", waiting = true)
        chat.pendingCandidateSelection = chat.pendingCandidateSelection?.copy(
            requestedOutputs = listOf("LOCATION"), performanceId = performanceId)

        chat.confirmHistoryCandidate("two")
        runCurrent()

        assertEquals("two", chat.uiState.value.selectedHistoryId)
        assertTrue(chat.uiState.value.messages.last().text.contains("장소: 선택한 장소"))
        val run = performance.runs.value.first { it.id == performanceId }
        assertNotNull(run.endedMs)
        assertEquals("완료", run.outcome)
        assertTrue(run.stages.any { it.waiting && it.endMs != null })
        assertTrue(run.stages.any { it.name == "카드 선택 후 연결 / 저장" })
        assertTrue(run.stages.any { it.name == "선택 기록 직접 답변 / 저장" })

        assertFalse(chat.uiState.value.messages.last().text.contains("첫 번째 장소"))
        assertTrue(engine.prompts.isEmpty())
        assertEquals(chat.uiState.value.messages.last().text, memory.messages.last().text)
        chat.close()
    }

    @Test fun catVisitDateQuestionAnswersFromSelectedCardWhenOutputTagIsMissing() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, null)
            messages.add(ChatMessageEntity("user", "conversation", "user", "고양이 보러간날 언제야", 1L))
            messages.add(ChatMessageEntity("assistant", "conversation", "assistant", "기록 카드를 선택해주세요.", 2L))
            pending = PendingHistorySelectionEntity("conversation", "user", "assistant",
                "고양이 보러간날 언제야", "other,cat", 1L)
        }
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "other", timestamp = 1L, note = "다른 날"),
                HistoryItem(id = "cat", timestamp = 2L, note = "고양이 보러 감")
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()

        chat.confirmHistoryCandidate("cat")
        runCurrent()

        assertEquals("cat", chat.uiState.value.selectedHistoryId)
        assertTrue(chat.uiState.value.messages.last().text.contains("날짜: 1970-01-01"))
        assertTrue(engine.prompts.isEmpty())
        chat.close()
    }

    @Test fun lateCompletionCannotModifyNewConversationAfterModelChange() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val chat = session(backgroundScope, engine, memory)
        runCurrent()
        chat.setHistoryEnabled(false)
        chat.sendMessage("old question")
        runCurrent()
        val oldDone = engine.done!!
        val oldConversation = chat.currentConversationId
        chat.stopGeneration()
        runCurrent()
        chat.clearMessages()
        runCurrent()
        chat.loadModel(File("replacement"))
        runCurrent()
        val newMessages = chat.uiState.value.messages
        oldDone("stale answer", 1, 1)
        runCurrent()
        assertNotEquals(oldConversation, chat.currentConversationId)
        assertEquals(newMessages, chat.uiState.value.messages)
        assertFalse(memory.messages.any { it.text == "stale answer" })
        assertTrue(engine.loads.contains("replacement"))
        chat.close()
    }

    @Test fun deletedHistoryIsRemovedFromSelectionAndCannotBeConfirmed() = runTest {
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "one")) }
        val engine = FakeEngine()
        val chat = session(backgroundScope, engine, FakeMemory(), history)
        runCurrent()
        assertTrue(chat.selectHistory("one"))
        runCurrent()
        history.records.value = emptyList()
        runCurrent()
        assertNull(chat.uiState.value.selectedHistoryId)
        chat.confirmHistoryCandidate("one")
        runCurrent()
        assertNull(engine.done)
        chat.close()
    }

    @Test fun memoryBatchWaitsForManualStatusUpdate() = runTest {
        val engine = FakeEngine()
        val processor = FakeProcessor()
        val chat = session(backgroundScope, engine, FakeMemory(), processor = processor)
        runCurrent()
        chat.setHistoryEnabled(false)
        chat.sendMessage("hello")
        runCurrent()
        engine.done!!("answer", 1, 1)
        runCurrent()

        advanceTimeBy(300_000L)
        runCurrent()
        assertEquals(0, processor.batches)

        chat.memoryRuntime.processPendingMemoryUpdates()
        runCurrent()
        assertEquals(1, processor.batches)
        chat.close()
    }

    @Test fun clearingConversationCancelsIdleMemoryBatchWithoutProcessing() = runTest {
        val engine = FakeEngine()
        val processor = FakeProcessor()
        val chat = session(backgroundScope, engine, FakeMemory(), processor = processor)
        runCurrent()
        chat.setHistoryEnabled(false)
        chat.sendMessage("hello")
        runCurrent()
        engine.done!!("answer", 1, 1)
        runCurrent()

        chat.clearMessages()
        runCurrent()
        advanceTimeBy(180_000L)
        runCurrent()

        assertEquals(0, processor.batches)
        chat.close()
    }

    @Test fun creatingNoteLeavesMemoryProcessingForManualStatusUpdate() = runTest {
        val engine = FakeEngine()
        val processor = FakeProcessor()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, "one")
            messages.add(ChatMessageEntity("user", "conversation", "user", "오늘 좋았어", 1L))
            messages.add(ChatMessageEntity("assistant", "conversation", "assistant", "나도 좋았어", 2L))
        }
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "one"))
        }
        val models = FakeModels().apply { conversationFile = File("summary.gguf") }
        val chat = session(backgroundScope, engine, memory, history, processor, models)
        runCurrent()

        chat.summarizeConversationToMemo()
        runCurrent()
        assertEquals(0, processor.batches)
        engine.done!!("좋았던 날의 대화", 1, 1)
        runCurrent()

        assertEquals(0, processor.batches)
        assertTrue(history.records.value.single().note.contains("좋았던 날의 대화"))

        chat.memoryRuntime.processPendingMemoryUpdates()
        runCurrent()
        assertEquals(1, processor.batches)
        chat.close()
    }

    @Test fun manualSummaryProcessesSelectedHistoryInsteadOfAnotherPendingSummary() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, "one")
            messages.add(ChatMessageEntity("user", "conversation", "user", "그날 좋았어", 1L))
            pendingSummaries += PendingExtractionEntity(
                "unrelated", "another-conversation", "summary:another-conversation",
                "other", "conversation_summary", "pending", 0, 0L, 0L, null
            )
        }
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(id = "one"), HistoryItem(id = "other"))
        }
        val models = FakeModels().apply { conversationFile = File("summary.gguf") }
        val chat = session(backgroundScope, engine, memory, history, models = models)
        runCurrent()

        chat.summarizeConversationToMemo()
        runCurrent()
        engine.done!!("선택한 기록의 대화", 1, 1)
        runCurrent()

        assertTrue(history.records.value.first { it.id == "one" }.note.contains("선택한 기록의 대화"))
        assertTrue(history.records.value.first { it.id == "other" }.note.isBlank())
        assertEquals(listOf("unrelated"), memory.pendingSummaries.map { it.id })
        chat.close()
    }

    @Test fun missingHistoryDoesNotMarkConversationSummarySaved() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, "one")
            messages.add(ChatMessageEntity("user", "conversation", "user", "그날 좋았어", 1L))
        }
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "one")) }
        val models = FakeModels().apply { conversationFile = File("summary.gguf") }
        val chat = session(backgroundScope, engine, memory, history, models = models)
        runCurrent()

        chat.summarizeConversationToMemo()
        runCurrent()
        history.records.value = emptyList()
        engine.done!!("요약 내용", 1, 1)
        runCurrent()

        assertTrue(chat.uiState.value.notice?.contains("저장하지 못했습니다") == true)
        assertTrue(memory.pendingSummaries.isEmpty())
        chat.close()
    }

    @Test fun conversationRequestBypassesTemporalSearchAndKeepsActiveHistory() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, "current")
            messages.add(ChatMessageEntity("previous-user", "conversation", "user", "그날 이야기", 1L))
            messages.add(ChatMessageEntity("previous-assistant", "conversation", "assistant", "응", 2L))
        }
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "current", note = "현재 이야기 중인 기록"),
                HistoryItem(id = "other-festival", note = "지역 축제에서 공연을 봤다")
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()

        chat.sendMessage("어제 축제에서 춤촌어")
        runCurrent()
        assertEquals(1, engine.prompts.size)

        engine.done!!(
            """{"type":"conversation"}""",
            1,
            1
        )
        runCurrent()
        engine.done!!("""{"date":{"evidence":["어제"],"scope":"point"},"activity":{"evidence":["축제에서 춤촌어"]}}""", 1, 1)
        runCurrent()

        assertEquals(3, engine.prompts.size)
        assertTrue(engine.prompts.last().contains("[RESPONSE TASK: CONVERSATION]"))
        assertEquals(listOf("current"), chat.conversationContext.activeHistoryIds)
        assertTrue(chat.conversationContext.candidateHistoryIds.isEmpty())
        assertEquals("current", chat.uiState.value.selectedHistoryId)

        engine.done!!("자연스러운 대화 응답", 1, 1)
        runCurrent()
        assertEquals(3, engine.prompts.size)
        chat.close()
    }

    @Test fun conversationAboutTodaysWalkLinksUniqueWalkHistory() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "today-walk", timestamp = System.currentTimeMillis(), isWalkRecord = true),
                HistoryItem(id = "old-walk", timestamp = System.currentTimeMillis() - 86_400_000L, isWalkRecord = true)
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.sendMessage("오늘 산책했는데 시원하더라")
        runCurrent()
        engine.done!!(
            """{"type":"conversation"}""",
            1, 1
        )
        runCurrent()
        engine.done!!("""{"date":{"evidence":["오늘"],"scope":"point"},"activity":{"evidence":["산책"]}}""", 1, 1)
        runCurrent()
        assertEquals(listOf("today-walk"), chat.conversationContext.activeHistoryIds)
        assertEquals("CONVERSATION", chat.uiState.value.memoryInspector.lastExtractedSearchQuery?.request?.type?.uppercase())
        assertTrue(memory.contextLinks.any { it.historyId == "today-walk" })
        chat.close()
    }

    @Test fun conversationDoesNotGuessBetweenTwoWalksOnTheSameDay() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val now = System.currentTimeMillis()
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "walk-one", timestamp = now, isWalkRecord = true),
                HistoryItem(id = "walk-two", timestamp = now - 60_000L, isWalkRecord = true)
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()
        chat.sendMessage("오늘 산책했는데 시원하더라")
        runCurrent()
        engine.done!!(
            """{"type":"conversation"}""",
            1, 1
        )
        runCurrent()
        engine.done!!("""{"date":{"evidence":["오늘"]},"activity":{"evidence":["산책"]}}""", 1, 1)
        runCurrent()
        assertTrue(chat.conversationContext.activeHistoryIds.isEmpty())
        assertTrue(memory.contextLinks.isEmpty())
        chat.close()
    }

    private fun graphFact(id: String, text: String, type: String = "none") =
        com.example.chatagent.feature.memory.data.db.AtomicClaimEntity(
            id, "message-$id", null, null, text, "", "", "[]", null, type, 1L)

    @Test fun conversationContinuesWithoutProfileWhenEmbeddingIsMissingOrFails() = runTest {
        for (hasModel in listOf(false, true)) {
            val engine = FakeEngine()
            val memory = FakeMemory().apply {
                atomicClaims += graphFact("fact", "치즈를 좋아한다")
            }
            val embedding = FakeEmbedding().apply { failLoad = true }
            val chat = session(backgroundScope, engine, memory,
                models = FakeModels().apply { if (hasModel) embeddingFile = File("broken.gguf") },
                embedding = embedding)
            runCurrent()
            chat.sendMessage("치즈 먹을까?")
            runCurrent()
            engine.done!!("""{"type":"conversation"}""", 1, 1)
            runCurrent()
            engine.done!!("{}", 1, 1)
            runCurrent()
            assertFalse(engine.prompts.last().contains("[관련 기억]"))
            assertTrue(chat.uiState.value.isGenerating)
            assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfileSource.contains(
                if (hasModel) "임베딩 검색 실패" else "임베딩 모델 미설정"))
            if (hasModel) assertTrue(embedding.unloaded)
            chat.close()
        }
    }

    @Test fun emptyGraphExplainedAndExpiredCurrentStillInjectedAsHistorical() = runTest {
        for (expired in listOf(false, true)) {
            val engine = FakeEngine()
            val memory = FakeMemory().apply {
                if (expired) atomicClaims += graphFact("expired", "카페를 지날 때마다 고양이를 보려고 한다", "current")
            }
            val chat = session(backgroundScope, engine, memory,
                models = FakeModels().apply { embeddingFile = File("graph.gguf") })
            runCurrent()
            chat.sendMessage("고양이 보러 갈까?")
            runCurrent()
            engine.done!!("""{"type":"conversation"}""", 1, 1)
            runCurrent()
            engine.done!!("{}", 1, 1)
            runCurrent()
            assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfileSource.contains(
                if (expired) "일반 대화" else "검색할 L3 사실 0개"))
            if (expired) assertTrue(engine.prompts.last().contains("현재 상태 확인 필요"))
            chat.close()
        }
    }

    @Test fun conversationPromptIncludesRelatedGraphFactsWithoutSavedProfiles() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            atomicClaims += graphFact("cheese", "치즈를 좋아한다")
            atomicClaims += graphFact("walk", "산책을 좋아한다")
        }
        val embedding = FakeEmbedding().apply {
            embeddingFor = { if (it.contains("산책")) floatArrayOf(0f, 1f) else floatArrayOf(1f, 0f) }
        }
        val chat = session(backgroundScope, engine, memory,
            models = FakeModels().apply { embeddingFile = File("profile-embedding.gguf") }, embedding = embedding)
        runCurrent()
        chat.sendMessage("치즈 먹을까?")
        runCurrent()
        engine.done!!("""{"request":{"type":"conversation"}}""", 1, 1)
        runCurrent()
        engine.done!!("""{"request":{"outputs":[],"aggregations":[]}}""", 1, 1)
        runCurrent()
        val responsePrompt = engine.prompts.last()
        assertTrue(responsePrompt.contains("[관련 기억]"))
        assertTrue(responsePrompt.contains("치즈를 좋아한다"))
        assertFalse(responsePrompt.contains("산책을 좋아한다"))
        assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("치즈를 좋아한다"))
        assertFalse(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("산책을 좋아한다"))
        assertEquals("일반 대화", chat.uiState.value.memoryInspector.lastInjectedProfileSource)
        val scores = chat.uiState.value.memoryInspector.lastMemorySearchDebug
        assertTrue(scores.contains("1.0000 · 주입됨"))
        assertTrue(scores.contains("0.0000 · 기준 미달"))
        assertTrue(scores.contains("치즈를 좋아한다"))
        assertTrue(scores.contains("산책을 좋아한다"))
        chat.close()
    }

    @Test fun graphEmbeddingUsesPreviousDialogueAndCurrentUtteranceTogether() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val embedded = mutableListOf<String>()
        val embedding = FakeEmbedding().apply {
            embeddingFor = { embedded += it; floatArrayOf(1f) }
        }
        val chat = session(backgroundScope, engine, memory,
            models = FakeModels().apply { embeddingFile = File("dialogue-embedding.gguf") }, embedding = embedding)
        runCurrent()
        chat.sendMessage("카페 근처 공원에 고양이가 있더라")
        runCurrent()
        engine.done!!("""{"type":"conversation"}""", 1, 1)
        runCurrent()
        engine.done!!("{}", 1, 1)
        runCurrent()
        engine.done!!("어떤 고양이였어?", 1, 1)
        runCurrent()
        memory.atomicClaims += graphFact("cat-color", "공원에서 본 고양이는 흰색이다")
        chat.sendMessage("걔 무슨 색이었지?")
        runCurrent()
        engine.done!!("""{"type":"conversation"}""", 1, 1)
        runCurrent()
        engine.done!!("{}", 1, 1)
        runCurrent()
        val expected = "사용자: 카페 근처 공원에 고양이가 있더라\nAI: 어떤 고양이였어?\n사용자(현재): 걔 무슨 색이었지?"
        assertTrue(embedded.contains(expected))
        assertTrue(chat.uiState.value.memoryInspector.lastMemorySearchDebug.contains(expected))
        assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("고양이는 흰색이다"))
        chat.close()
    }

    @Test fun newlyExtractedFactIsReadWithoutRefreshingProfiles() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val embedding = FakeEmbedding().apply {
            embeddingFor = { if (it.contains("산책")) floatArrayOf(0f, 1f) else floatArrayOf(1f, 0f) }
        }
        val chat = session(backgroundScope, engine, memory,
            models = FakeModels().apply { embeddingFile = File("profile-embedding.gguf") }, embedding = embedding)
        runCurrent()

        chat.sendMessage("안녕")
        runCurrent()
        engine.done!!("""{"type":"conversation"}""", 1, 1)
        runCurrent()
        engine.done!!("{}", 1, 1)
        runCurrent()
        assertFalse(engine.prompts.last().contains("새로 저장한 선호"))
        engine.done!!("안녕!", 1, 1)
        runCurrent()

        memory.atomicClaims += graphFact("new-cheese", "새로 저장한 선호: 치즈를 좋아한다")
        chat.sendMessage("치즈 먹을까?")
        runCurrent()
        engine.done!!("""{"type":"conversation"}""", 1, 1)
        runCurrent()
        engine.done!!("{}", 1, 1)
        runCurrent()

        assertTrue(engine.prompts.last().contains("새로 저장한 선호: 치즈를 좋아한다"))
        assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("새로 저장한 선호"))
        chat.close()
    }

    @Test fun conversationWithoutLinkedHistoryOmitsGlobalHistoryFallback() = runTest {
        val engine = FakeEngine()
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "latest", timestamp = 2L, note = "무관한 최신 기록"),
                HistoryItem(id = "older", timestamp = 1L, note = "무관한 이전 기록")
            )
        }
        val chat = session(backgroundScope, engine, FakeMemory(), history)
        runCurrent()

        chat.sendMessage("오늘은 그냥 피곤해")
        runCurrent()
        engine.done!!(
            """{"type":"conversation"}""",
            1,
            1
        )
        runCurrent()
        engine.done!!("""{"mood":{"evidence":["피곤해"]}}""", 1, 1)
        runCurrent()

        val responsePrompt = engine.prompts.last()
        assertTrue(responsePrompt.contains("[RESPONSE TASK: CONVERSATION]"))
        assertFalse(responsePrompt.contains("[HISTORY SUMMARY]"))
        assertFalse(responsePrompt.contains("[RELATED HISTORIES]"))
        assertFalse(responsePrompt.contains("무관한 최신 기록"))

        engine.done!!("오늘은 조금 쉬자", 1, 1)
        runCurrent()
        chat.close()
    }

    @Test fun declarativeRetrieveMisclassificationKeepsActiveHistory() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory().apply {
            latest = ConversationEntity("conversation", 1L, null, "active")
            messages.add(ChatMessageEntity("previous-user", "conversation", "user", "방금 기록 이야기", 1L))
            messages.add(ChatMessageEntity("previous-assistant", "conversation", "assistant", "응", 2L))
        }
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "active", timestamp = 2L, note = "현재 이야기 중인 기록"),
                HistoryItem(id = "coffee", timestamp = 1L, note = "카페에서 커피를 마신 기록")
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()

        chat.sendMessage("카페가서 라떼 테이크아웃해오고 금방 돌아왔다..")
        runCurrent()
        engine.done!!("""{"type":"retrieve"}""", 1, 1)
        runCurrent()
        engine.done!!(
            """{"request":{"outputs":["record"]},"location":{"evidence":["카페"]}}""",
            1,
            1
        )
        runCurrent()

        assertEquals(3, engine.prompts.size)
        assertTrue(engine.prompts.last().contains("[RESPONSE TASK: CONVERSATION]"))
        assertEquals(listOf("active"), chat.conversationContext.activeHistoryIds)
        assertTrue(chat.conversationContext.candidateHistoryIds.isEmpty())
        assertEquals("active", chat.uiState.value.selectedHistoryId)
        assertTrue(
            chat.uiState.value.memoryInspector.lastQueryStatus
                .contains("ACTIVE_CONTEXT_RETRIEVE_GUARD")
        )

        engine.done!!("라떼 잘 사왔네", 1, 1)
        runCurrent()
        chat.close()
    }

    @Test fun originalVeryRecentClueRecoversLatestHistoryWhenExtractorMissesIt() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(
                HistoryItem(id = "older", timestamp = 1L, note = "이전 기록"),
                HistoryItem(id = "latest", timestamp = 2L, note = "방금 저장한 기록")
            )
        }
        val chat = session(backgroundScope, engine, memory, history)
        runCurrent()

        chat.sendMessage("방금 기록도 했어!")
        runCurrent()
        engine.done!!("""{"type":"retrieve"}""", 1, 1)
        runCurrent()
        engine.done!!(
            """{"request":{"outputs":["record"]},"date":{"evidence":["최근"],"scope":"span"},"time":{"evidence":[]}}""",
            1,
            1
        )
        runCurrent()

        // "방금"은 deterministic resolver가 소비하므로 Temporal LLM 호출 없이
        // 바로 최신 History를 확정하고 대화 모델 생성으로 이동한다.
        assertEquals(3, engine.prompts.size)
        assertEquals(listOf("latest"), chat.conversationContext.activeHistoryIds)
        assertEquals("latest", chat.uiState.value.selectedHistoryId)
        assertTrue(chat.conversationContext.candidateHistoryIds.isEmpty())

        engine.done!!("최신 기록을 이어서 이야기할게", 1, 1)
        runCurrent()
        chat.close()
    }
}
