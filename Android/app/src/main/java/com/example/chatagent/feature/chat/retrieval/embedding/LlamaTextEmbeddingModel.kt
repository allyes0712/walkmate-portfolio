package com.example.chatagent.feature.chat.retrieval.embedding

import com.example.chatagent.platform.ai.runtime.EmbeddingEngine

/** 검색 계층이 EmbeddingEngine의 Result/기기 lifecycle을 알지 않게 하는 adapter. */
class LlamaTextEmbeddingModel(
    private val engine: EmbeddingEngine
) : TextEmbeddingModel {
    override val cacheKey get() = engine.modelIdentity
    override suspend fun embed(text: String): FloatArray =
        engine.embed(text).getOrThrow()
    override suspend fun embedQuery(text: String) = engine.embedQuery(text).getOrThrow()
    override suspend fun embedDocument(text: String) = engine.embedDocument(text).getOrThrow()
}
