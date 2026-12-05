package com.example.chatagent.feature.chat.retrieval.embedding

import kotlin.math.sqrt

object CosineSimilarity {
    fun score(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            if (!av.isFinite() || !bv.isFinite()) return 0f
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        if (normA <= 0.0 || normB <= 0.0) return 0f
        val result = dot / (sqrt(normA) * sqrt(normB))
        return result.toFloat().takeIf { it.isFinite() } ?: 0f
    }
}
