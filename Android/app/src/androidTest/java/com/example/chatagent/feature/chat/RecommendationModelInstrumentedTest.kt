package com.example.chatagent.feature.chat

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.ai.model.AndroidAiModelStore
import com.example.chatagent.feature.chat.model.ModelSwitchCoordinator
import com.example.chatagent.feature.chat.retrieval.query.QueryInterpretationCoordinator
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import com.example.chatagent.platform.ai.runtime.EmbeddingEngineManager
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RecommendationModelInstrumentedTest {
    @Test(timeout = 600_000) fun implicitRouteRequestUsesActualModel() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        check(context.packageName.endsWith(".refactor"))
        val model = File(context.getExternalFilesDir(null), "models/google_gemma-4-E2B-it-Q4_K_M.gguf")
        org.junit.Assume.assumeTrue("Selected model must be copied to isolated app", model.isFile)
        check(model.isFile) { "Copy the selected model into the isolated test app first" }
        val models = AndroidAiModelStore(context)
        models.setConversationModelFile(model); models.setQueryExtractorModelFile(model)
        val engine = LlamaEngineManager.getInstance(context)
        val report = File(context.filesDir, "recommendation-model-report.txt")
        report.writeText("")
        try {
            engine.loadModelAwait(model).getOrThrow()
            val interpreter = QueryInterpretationCoordinator(models, engine,
                ModelSwitchCoordinator(engine, EmbeddingEngineManager.getInstance(context)))
            val cases = listOf(
                "지금 산책할건데 어디로 갈까?" to "recommend",
                "바람 쐬러 나가려는데 걸을 만한 데 있을까?" to "recommend",
                "어제 산책할 때 어디로 갔더라?" to "retrieve"
            )
            for ((text, expected) in cases) {
                val result = withTimeout(180_000) { interpreter.extract(text, true, false) }
                report.appendText("INPUT: $text\nPROMPT_CHARS: ${result.prompt.length}\nRAW: ${result.rawResult}\nPARSED: ${result.query}\n")
                assertEquals(result.rawResult, expected, result.query?.request?.type)
                if (expected == "recommend") {
                    assertEquals(listOf("ROUTE"), result.query?.recommend?.domains)
                    assertTrue(result.query!!.conditions.all { it.field in setOf("LOCATION", "ACTIVITY") })
                }
            }
        } catch (e: Throwable) {
            report.appendText("ERROR: $e\n")
            throw e
        } finally { engine.releaseLoadedModelAwait() }
    }
    @Test(timeout = 600_000) fun feedbackChangesActualSelectedRoute() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        check(context.packageName.endsWith(".refactor"))
        val model = File(context.getExternalFilesDir(null), "models/google_gemma-4-E2B-it-Q4_K_M.gguf")
        org.junit.Assume.assumeTrue(model.isFile)
        val models = AndroidAiModelStore(context)
        models.setConversationModelFile(model); models.setQueryExtractorModelFile(model)
        val engine = LlamaEngineManager.getInstance(context)
        val report = File(context.filesDir, "recommendation-feedback-report.txt")
        report.writeText("")
        try {
            engine.loadModelAwait(model).getOrThrow()
            val interpreter = QueryInterpretationCoordinator(models, engine,
                ModelSwitchCoordinator(engine, EmbeddingEngineManager.getInstance(context)))
            fun walk(id: String, latitude: Double) = com.example.chatagent.feature.history.domain.HistoryItem(
                id = id, timestamp = 1, isWalkRecord = true, walkDistanceMeters = 900f,
                routePoints = listOf(com.google.android.gms.maps.model.LatLng(latitude,127.0),
                    com.google.android.gms.maps.model.LatLng(latitude + .005,127.0)))
            val records = listOf(walk("route-a",37.5),walk("route-b",37.52))
            val current = com.example.chatagent.feature.chat.recommendation.RecommendationContext(100,37.5,127.0)
            val first = com.example.chatagent.feature.chat.recommendation.WalkRecommendationPlanner.recommend(records, emptyList(), current)!!
            val snapshot = com.example.chatagent.feature.chat.recommendation.RecommendationSnapshot(
                listOf("ROUTE"), first.relatedHistoryIds)
            for ((text, action) in listOf("다른 경로 추천해줘" to "ALTERNATIVE", "너무 멀어;;" to "CLOSER", "좋아" to "FEEDBACK")) {
                val result = withTimeout(180_000) { interpreter.extract(text, true, true, snapshot.interpretationContext()) }
                report.appendText("INPUT: $text\nRAW: ${result.rawResult}\nPARSED: ${result.query}\n")
                assertEquals(result.rawResult, "recommend", result.query?.request?.type)
                assertEquals(result.rawResult, action, result.query?.recommend?.action)
                assertTrue(text.contains(result.query!!.recommend.evidence))
                if (action == "ALTERNATIVE") {
                    val replacement = com.example.chatagent.feature.chat.recommendation.WalkRecommendationPlanner.recommend(
                        records, emptyList(), current, first.relatedHistoryIds.toSet())!!
                    report.appendText("ROUTE_CHANGE: ${first.history.id} -> ${replacement.history.id}\n")
                    assertNotEquals(first.history.id, replacement.history.id)
                }
                if (action == "FEEDBACK") assertEquals("POSITIVE", result.query!!.recommend.sentiment)
            }
        } catch (e: Throwable) { report.appendText("ERROR: $e\n"); throw e }
        finally { engine.releaseLoadedModelAwait() }
    }

}
