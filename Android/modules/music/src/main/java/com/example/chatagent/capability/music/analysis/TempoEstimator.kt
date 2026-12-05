package com.example.chatagent.capability.music.analysis

data class TempoEstimate(
    val bpm: Float?,
    val confidence: Float,
    val analyzedSeconds: Float,
    val isConfident: Boolean,
    val uncertaintyMessage: String?,
    val rawBpm: Float? = bpm
)

interface TempoEstimator {
    suspend fun estimate(pcm: ShortArray, sampleRate: Int): TempoEstimate
}

enum class TempoAnalysisStatus {
    IDLE,
    COLLECTING,
    ANALYZING,
    COMPLETED,
    UNAVAILABLE,
    CAPTURE_ENDED,
    FAILED
}

data class CachedTempoResult(
    val status: TempoAnalysisStatus,
    val bpm: Float?,
    val analyzedSeconds: Float,
    val confidence: Float,
    val message: String?,
    val isConfident: Boolean = false,
    val measurementId: String
)

/** Process-memory cache scoped by MediaProjection capture session + track identity. */
object TempoSessionMemoryCache {
    private val results = mutableMapOf<String, CachedTempoResult>()

    @Synchronized fun get(key: String): CachedTempoResult? = results[key]
    @Synchronized fun put(key: String, value: CachedTempoResult) { results[key] = value }
    @Synchronized fun remove(key: String) { results.remove(key) }
}
