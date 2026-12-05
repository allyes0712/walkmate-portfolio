package com.example.chatagent.app

import android.app.Application
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.generation.AndroidInferenceTelemetry
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.chat.data.RepositoryChatMemoryStore
import com.example.chatagent.feature.memory.extraction.AtomicClaimExtractionProcessor
import com.example.chatagent.capability.ai.model.AndroidAiModelStore
import com.example.chatagent.feature.chat.retrieval.RepositoryChatHistoryStore
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.settings.data.AndroidSettingsBackupService
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.platform.ai.runtime.EmbeddingEngineManager
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import com.example.chatagent.platform.location.LocationCaptureHelper
import kotlinx.coroutines.CoroutineScope

/**
 * Application composition root. This is the only place that assembles feature dependencies.
 * Feature and UI code should receive these objects instead of locating them directly.
 */
class AppContainer private constructor(private val application: Application) {
    private val chatGate = AiTaskGate()
    private val inferenceEngine by lazy { LlamaEngineManager.getInstance(application) }

    val historyRepository by lazy { HistoryRepository.getInstance(application) }
    val historyTrackLookup by lazy { com.example.chatagent.feature.history.data.DatabaseHistoryTrackLookup(application) }
    val walkTracker by lazy { WalkTracker.getInstance(application) }
    internal val friendSharing by lazy {
        com.example.chatagent.feature.sharing.FriendSharingApi(application, com.walkmate.BuildConfig.WALK_SHARING_BASE_URL)
    }
    internal val liveWalkSharing by lazy {
        // 선택한 공유는 산책 화면이 닫혀도 기존 위치 서비스와 같은 프로세스에서 유지한다.
        com.example.chatagent.feature.sharing.LiveWalkSharing(friendSharing, walkTracker.state,
            walkTracker::refreshCurrentLocation, CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate))
    }
    val settingsBackupService by lazy { AndroidSettingsBackupService(application) }
    private val recommendationData by lazy {
        com.example.chatagent.feature.chat.recommendation.RecommendationDataSource(application)
    }
    val characterRepository by lazy {
        com.example.chatagent.capability.character.application.CharacterRepository(
            com.example.chatagent.capability.character.data.SharedPreferencesCharacterSelectionStore(application))
    }

    private val memoryScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private val memoryStore by lazy { RepositoryChatMemoryStore(AiMemoryRepository.getInstance(application)) }
    private val chatHistory by lazy { RepositoryChatHistoryStore(application, historyRepository) }
    private val modelStore by lazy { AndroidAiModelStore(application) }
    private val memoryProcessor by lazy {
        AtomicClaimExtractionProcessor.getInstance(application, inferenceEngine) { text, histories, assistant ->
            com.example.chatagent.feature.chat.context.EntityContextResolver.update(
                text, emptyList(), histories, previousAssistantText = assistant).linked
        }
    }
    val memoryRuntime by lazy {
        com.example.chatagent.feature.memory.application.MemoryRuntime(
            memoryStore, chatHistory::getAllRecords, modelStore, inferenceEngine,
            memoryProcessor, chatGate, memoryScope)
    }

    fun createChatSession(scope: CoroutineScope): ChatSession = createChatSession(scope, null)

    /** Hosts may provide an accessible absolute path instead of using the model picker. */
    fun createChatSession(scope: CoroutineScope, modelPath: String?): ChatSession = ChatSession(
        dependencies = ChatDependencies(
            engine = inferenceEngine,
            memoryRuntime = memoryRuntime,
            embedding = EmbeddingEngineManager.getInstance(application),
            history = chatHistory,
            memory = memoryStore,
            processor = memoryProcessor,
            gate = chatGate,
            models = modelStore,
            telemetry = AndroidInferenceTelemetry(application),
            currentLocation = {
                LocationCaptureHelper.getCurrentLocation(application)?.let { location ->
                    LocationCaptureHelper.getAddress(
                        application,
                        location.latitude,
                        location.longitude
                    )
                }
            },
            elapsedMillis = android.os.SystemClock::elapsedRealtime,
            modelPath = modelPath,
            preparePhoto = { uri -> com.example.chatagent.platform.ai.runtime.VisionTestImageCache
                .copyFromGallery(application, android.net.Uri.parse(uri)) },
            visionTests = com.example.chatagent.feature.chat.application.EngineVisionTestRunner(inferenceEngine),
            recommendationContext = recommendationData::currentContext,
            recommendationMusic = recommendationData::music,
            characterStylePrompt = { characterRepository.selectedCharacter.stylePrompt },
            characterMessages = { characterRepository.selectedCharacter.messages }
        ),
        scope = scope
    )

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(application: Application): AppContainer = instance ?: synchronized(this) {
            instance ?: AppContainer(application).also { instance = it }
        }
    }
}
