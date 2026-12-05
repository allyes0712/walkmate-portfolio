package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.completeRecommendation
import com.example.chatagent.feature.chat.application.sendMessage

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.recommendation.MusicObservation
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.RecommendationDomain
import com.example.chatagent.feature.chat.recommendation.RecommendationService
import com.example.chatagent.feature.chat.recommendation.RecommendationSnapshot
import com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RecommendationDomainsTest {
    @Test fun alternativeRequestUsesAlternativeEmptyMessagesForEachMissingDomain() {
        val result = RecommendationService.build(
            setOf(RecommendationDomain.ROUTE, RecommendationDomain.MUSIC),
            emptyList(), emptyList(), RecommendationContext(2), alternative = true
        )
        assertEquals(
            com.example.chatagent.capability.character.domain.CharacterMessages.DEFAULT.recommendation.noAlternativeRoute + "\n\n" +
                com.example.chatagent.capability.character.domain.CharacterMessages.DEFAULT.recommendation.noAlternativeSongs,
            result.text
        )
        val musicAvailable = RecommendationService.build(
            setOf(RecommendationDomain.ROUTE, RecommendationDomain.MUSIC),
            listOf(HistoryItem(id = "walk", timestamp = 1, isWalkRecord = true)),
            listOf(MusicObservation("walk", "track", "기록된 노래", "가수", 1)),
            RecommendationContext(2), alternative = true
        )
        assertTrue(musicAvailable.text.contains("기록된 노래"))
        assertTrue(musicAvailable.text.contains(com.example.chatagent.capability.character.domain.CharacterMessages.DEFAULT.recommendation.noAlternativeRoute))
        assertFalse(musicAvailable.text.contains(com.example.chatagent.capability.character.domain.CharacterMessages.DEFAULT.recommendation.noAlternativeSongs))
    }

    @Test fun parserRetainsMultipleDomainsAndLegacyOutput() {
        val parsed = QueryExtractor.parse("""{"request":{"type":"recommend"},"recommend":{"domains":["route","music","route"],"evidence":"산책길과 노래 추천"}}""")!!
        assertEquals(listOf("ROUTE", "MUSIC"), parsed.recommend.domains)
        assertEquals("산책길과 노래 추천", parsed.recommend.evidence)
        assertTrue(QueryExtractor.parse("""{"request":{"type":"retrieve"}}""")!!.recommend.domains.isEmpty())
    }

    @Test fun unsupportedAndUnspecifiedDomainsAskInsteadOfChoosingWalk() {
        assertNotNull(RecommendationService.clarification(emptyList()))
        assertNotNull(RecommendationService.clarification(listOf("CAFE")))
        assertNull(RecommendationService.clarification(listOf("MUSIC", "OUTFIT")))
    }

    @Test fun musicWorksWithoutGpsRouteAndDoesNotIncludeOutfit() {
        val answer = RecommendationService.build(setOf(RecommendationDomain.MUSIC),
            listOf(HistoryItem(id = "walk", timestamp = 1, isWalkRecord = true)),
            listOf(MusicObservation("walk", "track", "실제 곡", "가수", 2)), RecommendationContext(2))
        assertTrue(answer.text.contains("실제 곡"))
        assertFalse(answer.text.contains("겉옷"))
        assertFalse(answer.text.contains("추천할 산책 경로"))
        assertNull(answer.historyId)
    }

    @Test fun outfitDoesNotRequireHistoryAndMissingWeatherIsNotInvented() {
        val answer = RecommendationService.build(setOf(RecommendationDomain.OUTFIT), emptyList(), emptyList(),
            RecommendationContext(2, weather = "맑음", temperature = 12f))
        assertTrue(answer.text.contains("겉옷"))
        assertFalse(answer.text.contains("노래"))
        val missing = RecommendationService.build(setOf(RecommendationDomain.OUTFIT), emptyList(), emptyList(), RecommendationContext(2))
        assertTrue(missing.text.contains("기온을 확인하지 못해"))
    }

    @Test fun missingRouteDoesNotPreventMusicInCombinedRequest() {
        val result = RecommendationService.build(setOf(RecommendationDomain.ROUTE, RecommendationDomain.MUSIC),
            listOf(HistoryItem(id = "walk", timestamp = 1, isWalkRecord = true)),
            listOf(MusicObservation("walk", "track", "기록된 노래", "가수", 1)), RecommendationContext(2))
        assertTrue(result.text.contains("산책 경로가 아직 없어"))
        assertTrue(result.text.contains("기록된 노래"))
    }

    @Test fun explicitUnknownLocationNeverFallsBackToAllMusic() = runTest {
        var musicLoaded = false
        val memory = FakeMemory()
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "elsewhere", timestamp = 1, isWalkRecord = true)) }
        val chat = ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L },
            recommendationContext = { RecommendationContext(2) },
            recommendationMusic = { musicLoaded = true; emptyList() }), backgroundScope)
        runCurrent()
        val query = QueryExtractor.parse("""{"request":{"type":"recommend"},"recommend":{"domains":["MUSIC"]},"location":{"evidence":["없는 장소"]}}""")!!
        chat.completeRecommendation(listOf("MUSIC"), "없는 장소에서 노래 추천", "u", "a", chat.currentConversationId, query)
        assertFalse(musicLoaded)
        assertTrue(memory.messages.last().text.contains("요청한 장소와 연결된 기록이 없어"))
        chat.close()
    }

    @Test fun naturalMusicRequestBypassesHistorySearchAndPersistsOnceWithoutChangingFocus() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "walk", timestamp = 1, isWalkRecord = true)) }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L },
            recommendationContext = { RecommendationContext(2, weather = "맑음", temperature = 22f) },
            recommendationMusic = { listOf(MusicObservation("walk", "track", "추천할 곡", "가수", 2)) }
        ), backgroundScope)
        runCurrent()
        chat.conversationContext = ConversationContext(activeHistoryIds = listOf("walk"))
        chat.sendMessage("오늘 들을 노래 추천해줘")
        runCurrent()
        engine.done!!("""{"type":"recommend"}""", 1, 1)
        runCurrent()
        engine.done!!("""{"domains":["MEDIA"],"action":"NEW","sentiment":"NONE","evidence":"노래 추천해줘","date":{"evidence":["오늘"]}}""", 1, 1)
        chat.uiState.first { !it.isGenerating }
        assertEquals(2, engine.prompts.size)
        assertEquals(2, memory.messages.size)
        assertTrue(memory.messages.last().text.contains("추천할 곡"))
        assertFalse(memory.messages.last().text.contains("옷차림"))
        assertEquals(listOf("walk"), chat.conversationContext.activeHistoryIds)
        assertEquals(listOf("MUSIC"), chat.uiState.value.memoryInspector.lastExtractedSearchQuery?.recommend?.domains)
        assertEquals(0, memory.queued)
        chat.close()
    }

    @Test fun recommendationAnswerIncludesCurrentAndMusicPreferenceFromMemoryStore() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        memory.profileEntries += ProfileEntryEntity("current", "HEALTH", "건강", "감기", "감기",
            "current", "감기", "감기가 오래간다", "active", "[]", 1000L, 1000L)
        memory.profileEntries += ProfileEntryEntity("music", "MEDIA", "미디어", "jazz", "재즈",
            "preference", "재즈", "재즈를 좋아한다", "active", "[]", 1000L, 1000L)
        memory.profileEntries += ProfileEntryEntity("food", "FOOD", "음식", "cheese", "치즈",
            "preference", "치즈", "치즈를 좋아한다", "active", "[]", 1000L, 1000L)
        val models = FakeModels().apply { conversationFile = File("chat") }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), memory,
            FakeProcessor(), AiTaskGate(), models, FakeTelemetry, elapsedMillis = { 1L },
            epochMillis = { 1000L }, recommendationContext = { RecommendationContext(1000L) }), backgroundScope)
        runCurrent()
        val recommendation = launch {
            chat.completeRecommendation(listOf("MUSIC"), "노래 추천해줘", "u", "a", chat.currentConversationId)
        }
        runCurrent()
        for (attempt in 0 until 100) {
            if (engine.prompts.isNotEmpty()) break
            Thread.sleep(10)
            runCurrent()
        }
        assertTrue(engine.prompts.last().contains("감기가 오래간다"))
        assertTrue(engine.prompts.last().contains("재즈를 좋아한다"))
        assertFalse(engine.prompts.last().contains("치즈를 좋아한다"))
        assertTrue(engine.prompts.last().contains("selected_songs"))
        assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("감기가 오래간다"))
        assertTrue(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("재즈를 좋아한다"))
        assertFalse(chat.uiState.value.memoryInspector.lastInjectedProfile.contains("치즈를 좋아한다"))
        assertEquals("추천 응답", chat.uiState.value.memoryInspector.lastInjectedProfileSource)
        val generated = "감기가 오래간다니 무리하지 마세요. 지금은 추천할 노래 기록이 없어요."
        engine.done!!(generated, 12, 100)
        recommendation.join()
        val answer = memory.messages.last().text
        assertEquals(generated, answer)
        assertFalse(answer.contains("치즈를 좋아한다"))
        chat.close()
    }

    @Test fun selectedSongGetsFreelyGeneratedResponseWithoutProfile() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "walk", timestamp = 1L, isWalkRecord = true)) }
        val models = FakeModels().apply { conversationFile = File("chat") }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory,
            FakeProcessor(), AiTaskGate(), models, FakeTelemetry, elapsedMillis = { 1L },
            recommendationContext = { RecommendationContext(2L) },
            recommendationMusic = { listOf(MusicObservation("walk", "track", "기록된 노래", "가수", 2)) }
        ), backgroundScope)
        runCurrent()
        val recommendation = launch {
            chat.completeRecommendation(listOf("MUSIC"), "노래 추천", "u", "a", chat.currentConversationId)
        }
        runCurrent()
        for (attempt in 0 until 100) {
            if (engine.prompts.isNotEmpty()) break
            Thread.sleep(10)
            runCurrent()
        }
        assertTrue(engine.prompts.last().contains("기록된 노래"))
        val generated = "산책할 때 들었던 가수의 ‘기록된 노래’를 오늘 다시 들어보세요."
        engine.done!!(generated, 20, 100)
        recommendation.join()
        assertEquals(generated, memory.messages.last().text)
        assertEquals(listOf(RecommendationSnapshot.songKey("기록된 노래", "가수")),
            RecommendationSnapshot.decode(memory.recommendationEvents.getValue("a"))?.songKeys)
        chat.close()
    }

    @Test fun outfitPromptReceivesLinkedSubjectiveWeatherAtSimilarTemperature() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        memory.weatherFieldRecords += ConversationFieldRecordSnapshot(
            "weather", "WEATHER", "source", 100L, "walk", null, null,
            "그날 춥다고 느꼈다", "추위", "그날 추웠어", "추위", "negative", 110L)
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "walk", timestamp = 50L, temperature = 10.7f)) }
        val models = FakeModels().apply { conversationFile = File("chat") }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory,
            FakeProcessor(), AiTaskGate(), models, FakeTelemetry, elapsedMillis = { 1L },
            recommendationContext = { RecommendationContext(200L, weather = "맑음", temperature = 12f) }
        ), backgroundScope)
        runCurrent()
        val recommendation = launch {
            chat.completeRecommendation(listOf("OUTFIT"), "뭘 입을까?", "u", "a", chat.currentConversationId)
        }
        runCurrent()
        for (attempt in 0 until 100) {
            if (engine.prompts.isNotEmpty()) break
            Thread.sleep(10)
            runCurrent()
        }
        assertTrue(engine.prompts.last().contains("10.7"))
        assertTrue(engine.prompts.last().contains("그날 춥다고 느꼈다"))
        engine.done!!("예전에 비슷한 기온에서 춥다고 느끼셨으니 오늘은 겉옷을 챙겨보세요.", 20, 100)
        recommendation.join()
        assertTrue(memory.messages.last().text.contains("겉옷을 챙겨보세요"))
        chat.close()
    }
}
