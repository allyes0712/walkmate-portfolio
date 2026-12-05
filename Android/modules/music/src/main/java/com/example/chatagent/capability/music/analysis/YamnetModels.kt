package com.example.chatagent.capability.music.analysis

data class AudioClassScore(
    val index: Int,
    val label: String,
    val score: Float
)

data class YamnetAnalysisResult(
    val topClasses: List<AudioClassScore>,
    val musicMoodScores: List<AudioClassScore>,
    val analyzedSeconds: Float,
    val analysisTimeMs: Long,
    val segmentCount: Int
)

enum class AnalysisTrigger {
    MANUAL,
    AUTOMATIC
}

enum class MoodAnalysisWindow {
    FIXED_20_TO_40,
    PERCENT_20,
    PERCENT_40,
    PERCENT_60
}

enum class YamnetModelStatus {
    READY,
    NOT_READY,
    FAILED
}

enum class YamnetAnalysisStatus {
    INPUT_INSUFFICIENT,
    READY,
    RUNNING,
    COMPLETE,
    FAILED
}

interface PlaybackAudioClassifier : AutoCloseable {
    suspend fun classify(pcm: ShortArray, sampleRate: Int): YamnetAnalysisResult
    override fun close()
}
