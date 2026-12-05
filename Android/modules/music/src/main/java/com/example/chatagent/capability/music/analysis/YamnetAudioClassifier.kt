package com.example.chatagent.capability.music.analysis

import android.content.Context
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class YamnetAudioClassifier(private val context: Context) : PlaybackAudioClassifier {
    private val lock = Any()
    private var interpreter: Interpreter? = null
    private var labels: List<String>? = null
    private val runtime = SerializedModelRuntime("YamnetInference", ::releaseInterpreter)

    private fun releaseInterpreter() {
        synchronized(lock) {
            val current = interpreter
            interpreter = null
            labels = null
            current?.close()
        }
    }

    fun assetsAvailable(): Boolean = runCatching {
        context.assets.open(MODEL_ASSET).use { check(it.available() > 0) }
        loadLabels().also { check(it.size == CLASS_COUNT) }
    }.isSuccess

    override suspend fun classify(
        pcm: ShortArray,
        sampleRate: Int
    ): YamnetAnalysisResult = runtime.run { checkCancelled ->
        try {
            synchronized(lock) {
                checkCancelled()
                val analysisStartedNs = System.nanoTime()
                val model = interpreter ?: createInterpreter().also { interpreter = it }
                val classLabels = labels ?: loadLabels().also { labels = it }

                // Convert PCM16 to normalized waveform while doing a real anti-alias resample.
                val waveform = WindowedSincResampler.pcm16ToFloat(
                    pcm = pcm,
                    inputSampleRate = sampleRate,
                    outputSampleRate = MODEL_SAMPLE_RATE
                )
                checkCancelled()
                val segmentCount = waveform.size / MODEL_INPUT_SAMPLES
                require(segmentCount > 0) { "YAMNet requires at least 0.975 seconds of audio" }

                val averagedScores = FloatArray(CLASS_COUNT)
                val input = FloatArray(MODEL_INPUT_SAMPLES)
                val output = Array(1) { FloatArray(CLASS_COUNT) }
                for (segment in 0 until segmentCount) {
                    checkCancelled()
                    waveform.copyInto(
                        destination = input,
                        startIndex = segment * MODEL_INPUT_SAMPLES,
                        endIndex = (segment + 1) * MODEL_INPUT_SAMPLES
                    )
                    model.run(input, output)
                    for (classIndex in 0 until CLASS_COUNT) {
                        averagedScores[classIndex] += output[0][classIndex]
                    }
                }
                for (index in averagedScores.indices) averagedScores[index] /= segmentCount

                val allScores = averagedScores.mapIndexed { index, score ->
                    AudioClassScore(index = index, label = classLabels[index], score = score)
                }
                YamnetAnalysisResult(
                    topClasses = allScores.sortedByDescending { it.score }.take(TOP_CLASS_COUNT),
                    musicMoodScores = MUSIC_MOOD_LABELS.map { moodLabel ->
                        allScores.first { it.label == moodLabel }
                    },
                    analyzedSeconds = segmentCount * MODEL_INPUT_SAMPLES.toFloat() / MODEL_SAMPLE_RATE,
                    analysisTimeMs = (System.nanoTime() - analysisStartedNs) / 1_000_000L,
                    segmentCount = segmentCount
                )
            }
        } finally {
            // Keep the model only for this analysis window, not for the Activity lifetime.
            releaseInterpreter()
        }
    }

    private fun createInterpreter(): Interpreter {
        val modelBytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
        val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size)
            .order(ByteOrder.nativeOrder())
            .apply {
                put(modelBytes)
                rewind()
            }
        val created = Interpreter(modelBuffer, Interpreter.Options().apply { setNumThreads(2) })

        // Fail explicitly if a different YAMNet variant is accidentally substituted.
        val input = created.getInputTensor(0)
        val output = created.getOutputTensor(0)
        check(created.inputTensorCount == 1)
        check(created.outputTensorCount == 1)
        check(input.dataType() == DataType.FLOAT32)
        check(input.shape().contentEquals(intArrayOf(MODEL_INPUT_SAMPLES)))
        check(output.dataType() == DataType.FLOAT32)
        check(output.shape().contentEquals(intArrayOf(1, CLASS_COUNT)))
        return created
    }

    private fun loadLabels(): List<String> = context.assets.open(LABEL_ASSET)
        .bufferedReader()
        .useLines { lines ->
            lines.drop(1).map { line ->
                line.substringAfter(',')
                    .substringAfter(',')
                    .trim()
                    .removeSurrounding("\"")
                    .replace("\"\"", "\"")
            }.toList()
        }

    override fun close() = runtime.close()

    companion object {
        private const val MODEL_ASSET = "yamnet/yamnet_classification_v1.tflite"
        private const val LABEL_ASSET = "yamnet/yamnet_class_map.csv"
        private const val MODEL_SAMPLE_RATE = 16_000
        private const val MODEL_INPUT_SAMPLES = 15_600
        private const val CLASS_COUNT = 521
        private const val TOP_CLASS_COUNT = TrackAnalysisAggregator.SOUND_CLASS_LIMIT

        val MUSIC_MOOD_LABELS = listOf(
            "Happy music",
            "Sad music",
            "Tender music",
            "Exciting music",
            "Angry music",
            "Scary music"
        )
    }
}
