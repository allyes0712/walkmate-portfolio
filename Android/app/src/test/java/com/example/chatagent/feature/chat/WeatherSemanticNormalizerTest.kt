package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.condition.WeatherSemanticNormalizer
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherSemanticNormalizerTest {
    @Test fun `weather evidence top1 becomes canonical value while evidence stays original`() = runBlocking {
        val model = FakeWeatherModel("accepted") { text ->
            when {
                text.endsWith("화창했던 날") || "날씨 상태는 맑음" in text -> vector(1f, 0f, 0f)
                "날씨 상태는 구름많음" in text -> vector(.2f, .8f, 0f)
                "날씨 상태는 흐림" in text -> vector(0f, 1f, 0f)
                "날씨 상태는 비" in text -> vector(0f, .2f, .8f)
                "날씨 상태는 눈" in text -> vector(0f, 0f, 1f)
                else -> error("Unexpected input: $text")
            }
        }
        val input = QueryCondition("WEATHER", "화창했던 날", "화창했던 날")

        val result = WeatherSemanticNormalizer().normalize(listOf(input), model)

        assertEquals("맑음", result.conditions.single().value)
        assertEquals("화창했던 날", result.conditions.single().evidence)
        assertEquals("맑음", result.decisions.single().canonical)
        assertEquals(
            "task: classification | query: 화창했던 날",
            model.inputs.first()
        )
    }

    @Test fun `ambiguous top1 is rejected by margin`() = runBlocking {
        val model = FakeWeatherModel("ambiguous") { text ->
            when {
                text.endsWith("애매한 날") -> vector(1f, 1f, 0f)
                "날씨 상태는 맑음" in text -> vector(1f, 0f, 0f)
                "날씨 상태는 구름많음" in text -> vector(0f, 1f, 0f)
                "날씨 상태는 흐림" in text -> vector(0f, 0f, 1f)
                "날씨 상태는 비" in text -> vector(-1f, 0f, 0f)
                "날씨 상태는 눈" in text -> vector(0f, -1f, 0f)
                else -> error("Unexpected input: $text")
            }
        }
        val input = QueryCondition("WEATHER", "애매한 날", "애매한 날")

        val result = WeatherSemanticNormalizer().normalize(listOf(input), model)

        assertEquals(input, result.conditions.single())
        assertNull(result.decisions.single().canonical)
    }

    @Test fun `canonical extractor output skips embedding`() = runBlocking {
        val input = QueryCondition("WEATHER", "흐림", "흐림")
        val throwing = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = error("must not embed")
        }

        val result = WeatherSemanticNormalizer().normalize(listOf(input), throwing)

        assertEquals("흐림", result.conditions.single().value)
        assertEquals("흐림", result.decisions.single().canonical)
    }

    private class FakeWeatherModel(
        override val cacheKey: String,
        private val vectorFor: (String) -> FloatArray
    ) : TextEmbeddingModel {
        val inputs = mutableListOf<String>()
        override suspend fun embed(text: String): FloatArray {
            inputs += text
            return vectorFor(text)
        }
    }

    private fun vector(vararg values: Float) = values
}
