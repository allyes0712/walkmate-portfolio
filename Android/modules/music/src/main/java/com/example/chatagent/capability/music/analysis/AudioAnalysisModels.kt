package com.example.chatagent.capability.music.analysis

data class AudioMoodResult(
    val energy: Float?,
    val valence: Float?,
    val calmness: Float?,
    val noisiness: Float?,
    val tempoBpm: Float?,
    val mood: String?,
    val confidence: Float?
)

data class AudioSignalFeatures(
    val rms: Float,
    val loudnessDb: Float,
    val peak: Float,
    val zeroCrossingRate: Float,
    val spectralCentroidHz: Float,
    val estimatedTempoBpm: Float?
)

data class LocalAudioAnalysis(
    val signalFeatures: AudioSignalFeatures,
    val moodResult: AudioMoodResult
)

interface AudioMoodAnalyzer {
    suspend fun analyze(
        pcm: ShortArray,
        sampleRate: Int
    ): AudioMoodResult
}
