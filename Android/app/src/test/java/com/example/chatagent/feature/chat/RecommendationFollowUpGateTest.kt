package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.query.RecommendationFollowUpGate
import com.example.chatagent.feature.chat.retrieval.query.QueryInterpretationCoordinator
import com.example.chatagent.feature.chat.model.ModelSwitchCoordinator
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationFollowUpGateTest {
    @Test fun ordinaryUpdatesAfterRecommendationStayConversation() {
        listOf("감기가 아직 안 나았어", "오늘 너무 더워", "요즘 바빠서 산책을 못 했어",
            "오늘 산책하기 힘들더라", "내일 친구 만나기로 했어",
            "추천해준 길 어제 걸어봤어").forEach {
            assertFalse(it, RecommendationFollowUpGate.isRecommendationFollowUp(it))
        }
    }

    @Test fun directFeedbackAndChangesRemainRecommendation() {
        listOf("마음에 들어", "별로야", "너무 멀어;;", "딱 내 마음을 읽었네",
            "그 경로는 너무 길어", "좋긴 한데 다른 경로도 보여줘", "다른 곡 추천해줘").forEach {
            assertTrue(it, RecommendationFollowUpGate.isRecommendationFollowUp(it))
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun mistakenFollowUpClassificationGetsIndependentInterpretation() = runTest {
        val engine = FakeEngine()
        val coordinator = QueryInterpretationCoordinator(FakeModels(), engine,
            ModelSwitchCoordinator(engine, FakeEmbedding()))
        var result: String? = null
        val job = launch {
            result = coordinator.extract("감기가 아직 안 나았어", true, false,
                "{\"domains\":[\"ROUTE\"],\"hasRoute\":true}").query?.request?.type
        }
        runCurrent()
        assertTrue(engine.prompts.single().contains("직전 추천 문맥"))
        engine.done!!("""{"type":"recommend"}""", 1, 1)
        runCurrent()
        assertTrue(engine.prompts.last().contains("주된 목적을 하나로 분류"))
        assertFalse(engine.prompts.last().contains("직전 추천 문맥(반응 판단에만 사용)"))
        engine.done!!("""{"request":{"type":"conversation"}}""", 1, 1)
        runCurrent()
        engine.done!!("{}", 1, 1)
        job.join()
        assertTrue(result == "conversation")
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun ordinaryConversationDecisionDoesNotRunAnotherRecommendationPrompt() = runTest {
        val engine = FakeEngine()
        val coordinator = QueryInterpretationCoordinator(FakeModels(), engine,
            ModelSwitchCoordinator(engine, FakeEmbedding()))
        var result: String? = null
        val job = launch {
            result = coordinator.extract("오늘 너무 더워", true, false,
                "{\"domains\":[\"ROUTE\"],\"hasRoute\":true}").query?.request?.type
        }
        runCurrent()
        engine.done!!("""{"request":{"type":"conversation"}}""", 1, 1)
        runCurrent()
        engine.done!!("{}", 1, 1)
        job.join()
        assertTrue(result == "conversation")
        assertTrue(engine.prompts.size == 2)
    }
}
