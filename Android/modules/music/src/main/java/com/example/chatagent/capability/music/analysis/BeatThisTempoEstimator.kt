package com.example.chatagent.capability.music.analysis

import android.content.Context
import android.os.SystemClock
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/** On-device Beat This! small0 inference over the existing playback-capture PCM. */
class BeatThisTempoEstimator(context: Context) : TempoEstimator, AutoCloseable {
    private val appContext = context.applicationContext
    @Volatile private var session: OrtSession? = null
    private val sessionLock = Any()
    private val runtime = SerializedModelRuntime("BeatThisInference", ::releaseSession)

    override suspend fun estimate(pcm: ShortArray, sampleRate: Int): TempoEstimate =
        runtime.run { checkCancelled ->
            try {
                estimateBlocking(pcm, sampleRate, checkCancelled)
            } finally {
                // ONNX keeps native session memory after inference unless explicitly closed.
                releaseSession()
            }
        }

    private fun releaseSession() = synchronized(sessionLock) {
        val current = session
        session = null
        current?.close()
    }

    internal fun estimateBlocking(
        pcm: ShortArray,
        sampleRate: Int,
        checkCancelled: () -> Unit = {}
    ): TempoEstimate {
        require(sampleRate > 0)
        checkCancelled()
        val analyzedSeconds = pcm.size.toFloat() / sampleRate
        val preprocessingStartedAt = SystemClock.elapsedRealtime()
        val spectrogram = BeatThisLogMelExtractor.extract(pcm, sampleRate)
        checkCancelled()
        val preprocessingMs = SystemClock.elapsedRealtime() - preprocessingStartedAt
        if (spectrogram.frameCount < MIN_REQUIRED_FRAMES) {
            return unavailable(analyzedSeconds, "Beat This! input is shorter than 30 seconds")
        }

        val inferenceStartedAt = SystemClock.elapsedRealtime()
        val result = BeatThisTempoPostprocessor.estimate(
            runChunked(spectrogram, checkCancelled),
            analyzedSeconds
        )
        val inferenceMs = SystemClock.elapsedRealtime() - inferenceStartedAt
        Log.d(
            LOG_TAG,
            "seconds=$analyzedSeconds frames=${spectrogram.frameCount} " +
                "preprocessingMs=$preprocessingMs inferenceMs=$inferenceMs bpm=${result.bpm}"
        )
        return result
    }

    private fun runChunked(
        spectrogram: BeatThisLogMelExtractor.Spectrogram,
        checkCancelled: () -> Unit
    ): FloatArray {
        val fullLogits = FloatArray(spectrogram.frameCount) { MASKED_LOGIT }
        val starts = chunkStarts(spectrogram.frameCount)
        // Upstream keep_first aggregation writes later chunks first, then lets earlier
        // chunks overwrite overlap. Each model call has the exported fixed shape.
        for (start in starts.asReversed()) {
            checkCancelled()
            val chunk = FloatArray(CHUNK_FRAMES * BeatThisLogMelExtractor.MEL_BINS)
            for (localFrame in 0 until CHUNK_FRAMES) {
                val sourceFrame = start + localFrame
                if (sourceFrame !in 0 until spectrogram.frameCount) continue
                spectrogram.values.copyInto(
                    destination = chunk,
                    destinationOffset = localFrame * BeatThisLogMelExtractor.MEL_BINS,
                    startIndex = sourceFrame * BeatThisLogMelExtractor.MEL_BINS,
                    endIndex = (sourceFrame + 1) * BeatThisLogMelExtractor.MEL_BINS
                )
            }
            val chunkLogits = runModel(chunk)
            for (localFrame in BORDER_FRAMES until CHUNK_FRAMES - BORDER_FRAMES) {
                val destinationFrame = start + localFrame
                if (destinationFrame in fullLogits.indices) {
                    fullLogits[destinationFrame] = chunkLogits[localFrame]
                }
            }
        }
        return fullLogits
    }

    private fun runModel(input: FloatArray): FloatArray {
        val activeSession = getOrCreateSession()
        OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(),
            FloatBuffer.wrap(input),
            longArrayOf(1, CHUNK_FRAMES.toLong(), BeatThisLogMelExtractor.MEL_BINS.toLong())
        ).use { tensor ->
            activeSession.run(mapOf(INPUT_NAME to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val output = result[0].value as Array<FloatArray>
                require(output.size == 1 && output[0].size == CHUNK_FRAMES) {
                    "Unexpected Beat This! beat output shape"
                }
                return output[0].copyOf()
            }
        }
    }

    private fun getOrCreateSession(): OrtSession {
        session?.let { return it }
        return synchronized(sessionLock) {
            session ?: run {
                val model = appContext.assets.open(MODEL_ASSET).use { it.readBytes() }
                val options = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(2)
                    setInterOpNumThreads(1)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                try {
                    OrtEnvironment.getEnvironment().createSession(model, options)
                } finally {
                    options.close()
                }.also { created ->
                    require(created.inputNames == setOf(INPUT_NAME)) {
                        "Unexpected Beat This! ONNX input: ${created.inputNames}"
                    }
                    session = created
                }
            }
        }
    }

    private fun chunkStarts(frameCount: Int): List<Int> {
        val stride = CHUNK_FRAMES - 2 * BORDER_FRAMES
        val starts = mutableListOf<Int>()
        var start = -BORDER_FRAMES
        while (start < frameCount - BORDER_FRAMES) {
            starts += start
            start += stride
        }
        if (frameCount > stride && starts.isNotEmpty()) {
            starts[starts.lastIndex] = frameCount - (CHUNK_FRAMES - BORDER_FRAMES)
        }
        return starts.distinct()
    }

    private fun unavailable(seconds: Float, message: String, rawBpm: Float? = null) = TempoEstimate(
        bpm = null,
        rawBpm = rawBpm,
        confidence = 0f,
        analyzedSeconds = seconds,
        isConfident = false,
        uncertaintyMessage = message
    )

    override fun close() = runtime.close()

    companion object {
        private const val MODEL_ASSET = "beat_this/beat_this_small0.onnx"
        private const val LOG_TAG = "BeatThisTempo"
        private const val INPUT_NAME = "input_spectrogram"
        private const val CHUNK_FRAMES = 1_500
        private const val BORDER_FRAMES = 6
        private const val MASKED_LOGIT = -1_000f
        private const val MIN_REQUIRED_FRAMES = 1_490
    }
}
