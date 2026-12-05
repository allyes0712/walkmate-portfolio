package com.example.chatagent.capability.music.capture.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.example.chatagent.capability.music.capture.PlaybackCaptureManager
import com.example.chatagent.capability.music.capture.MoodCaptureBuffer
import com.example.chatagent.capability.music.capture.TempoCaptureBuffer
import kotlin.math.sqrt

class AudioCaptureService : Service() {

    private var audioRecord: AudioRecord? = null
    private var mediaProjection: MediaProjection? = null
    private var captureThread: Thread? = null

    @Volatile
    private var isCapturing = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.d(LOG_TAG, "MediaProjection stopped")
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startAsForegroundService()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.e(LOG_TAG, "Playback capture requires Android 10+")
            PlaybackCaptureManager.markError("Playback capture requires Android 10+")
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData = intent?.resultDataExtra()

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            Log.e(LOG_TAG, "Missing MediaProjection approval result")
            PlaybackCaptureManager.markError("MediaProjection approval result is missing")
            stopSelf()
            return START_NOT_STICKY
        }

        stopAudioCapture()

        try {
            val projectionManager = getSystemService(MediaProjectionManager::class.java)
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("MediaProjection creation failed")
            mediaProjection = projection
            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            startAudioCapture(projection)
        } catch (error: Exception) {
            Log.e(LOG_TAG, "Unable to start playback capture", error)
            PlaybackCaptureManager.markError(
                error.message ?: "Unable to start playback capture"
            )
            stopSelf()
        }

        return START_NOT_STICKY
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission") // RECORD_AUDIO is granted by PlaybackCaptureActivityCoordinator.
    private fun startAudioCapture(projection: MediaProjection) {
        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .build()

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufferSize <= 0) {
            throw IllegalStateException("Invalid AudioRecord buffer size: $minBufferSize")
        }

        val record = AudioRecord.Builder()
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(maxOf(minBufferSize * 2, READ_SIZE * 2))
            .setAudioPlaybackCaptureConfig(captureConfig)
            .build()

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("AudioRecord initialization failed")
        }

        audioRecord = record
        record.startRecording()
        isCapturing = true
        PlaybackCaptureManager.markRunning()

        captureThread = Thread({ captureLoop(record) }, "PlaybackRmsCapture").apply {
            start()
        }
        Log.d(LOG_TAG, "Playback capture started")
    }

    private fun captureLoop(record: AudioRecord) {
        val buffer = ShortArray(READ_SIZE)

        try {
            while (isCapturing && !Thread.currentThread().isInterrupted) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    PlaybackCaptureManager.append(buffer, read)
                    MoodCaptureBuffer.append(buffer, read)
                    TempoCaptureBuffer.append(buffer, read)
                    var sum = 0.0
                    for (index in 0 until read) {
                        val sample = buffer[index].toDouble()
                        sum += sample * sample
                    }
                    val rms = sqrt(sum / read)
                    Log.d(LOG_TAG, "samples=$read rms=$rms")
                } else if (read < 0) {
                    Log.e(LOG_TAG, "AudioRecord read failed: $read")
                    PlaybackCaptureManager.markError("AudioRecord read failed: $read")
                    stopSelf()
                    break
                }
            }
        } catch (error: RuntimeException) {
            if (isCapturing) {
                Log.e(LOG_TAG, "Playback capture failed", error)
                PlaybackCaptureManager.markError(error.message ?: "Playback capture failed")
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        stopAudioCapture()
        PlaybackCaptureManager.markStopped()
        MoodCaptureBuffer.setCollecting(false)
        TempoCaptureBuffer.setCollecting(false)
        super.onDestroy()
    }

    private fun stopAudioCapture() {
        isCapturing = false
        val thread = captureThread
        captureThread = null
        val record = audioRecord
        audioRecord = null

        record?.let {
            try {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
            } catch (error: IllegalStateException) {
                Log.w(LOG_TAG, "AudioRecord stop failed", error)
            }
        }
        thread?.interrupt()
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(CAPTURE_THREAD_JOIN_TIMEOUT_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        try {
            record?.release()
        } catch (error: RuntimeException) {
            Log.w(LOG_TAG, "AudioRecord release failed", error)
        }

        mediaProjection?.let { projection ->
            try {
                projection.unregisterCallback(projectionCallback)
            } catch (error: RuntimeException) {
                Log.w(LOG_TAG, "MediaProjection callback removal failed", error)
            }
            try {
                projection.stop()
            } catch (error: RuntimeException) {
                Log.w(LOG_TAG, "MediaProjection stop failed", error)
            }
        }
        mediaProjection = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForegroundService() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Audio context test")
            .setContentText("Analyzing playback audio")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Audio Context",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun Intent.resultDataExtra(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(EXTRA_RESULT_DATA)
        }

    companion object {
        const val LOG_TAG = "AudioCapture"

        private const val CHANNEL_ID = "audio_capture"
        private const val NOTIFICATION_ID = 1001
        private const val SAMPLE_RATE = 48_000
        private const val READ_SIZE = 4096
        private const val CAPTURE_THREAD_JOIN_TIMEOUT_MS = 1_000L
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_RESULT_DATA = "resultData"

        fun startIntent(
            context: Context,
            resultCode: Int,
            resultData: Intent
        ): Intent = Intent(context, AudioCaptureService::class.java).apply {
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, resultData)
        }
    }
}
