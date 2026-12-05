package com.example.chatagent.capability.music.analysis

/**
 * Signal-only baseline. No mood/valence inference is fabricated without an ML model.
 */
class SignalAudioMoodAnalyzer(
    private val featureExtractor: AudioFeatureExtractor = AudioFeatureExtractor()
) : AudioMoodAnalyzer {

    override suspend fun analyze(pcm: ShortArray, sampleRate: Int): AudioMoodResult =
        analyzeWithFeatures(pcm, sampleRate).moodResult

    suspend fun analyzeWithFeatures(pcm: ShortArray, sampleRate: Int): LocalAudioAnalysis {
        val features = featureExtractor.extract(pcm, sampleRate)
        val signalEnergy = ((features.loudnessDb + 60f) / 60f).coerceIn(0f, 1f)
        return LocalAudioAnalysis(
            signalFeatures = features,
            moodResult = AudioMoodResult(
                energy = signalEnergy,
                valence = null,
                calmness = null,
                noisiness = null,
                tempoBpm = features.estimatedTempoBpm,
                mood = null,
                confidence = null
            )
        )
    }
}
