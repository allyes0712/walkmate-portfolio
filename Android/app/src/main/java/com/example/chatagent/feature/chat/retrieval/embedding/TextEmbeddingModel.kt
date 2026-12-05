package com.example.chatagent.feature.chat.retrieval.embedding

/** 검색 로직이 특정 GGUF 구현 세부사항에 의존하지 않도록 하는 최소 계약. */
interface TextEmbeddingModel {
    val cacheKey: String get() = javaClass.name
    suspend fun embed(text: String): FloatArray
    suspend fun embedQuery(text: String): FloatArray = embed(text)
    suspend fun embedDocument(text: String): FloatArray = embed(text)
}
