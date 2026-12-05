package com.example.chatagent.capability.music.analysis

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatagent.capability.music.analysis.AnalysisTrigger
import com.example.chatagent.capability.music.analysis.MoodAnalysisWindow
import com.example.chatagent.capability.music.analysis.BeatThisTempoEstimator
import com.example.chatagent.capability.music.analysis.TempoAnalysisStatus
import com.example.chatagent.capability.music.analysis.TempoSessionMemoryCache
import com.example.chatagent.capability.music.analysis.YamnetAnalysisResult
import com.example.chatagent.capability.music.analysis.YamnetAnalysisStatus
import com.example.chatagent.capability.music.analysis.YamnetAudioClassifier
import com.example.chatagent.capability.music.analysis.YamnetModelStatus
import com.example.chatagent.capability.music.data.YamnetAnalysisHistoryRepository
import com.example.chatagent.capability.music.data.YamnetTrackSession
import com.example.chatagent.capability.music.capture.CaptureStatus
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.CurrentMediaRepository
import com.example.chatagent.capability.music.capture.MediaTrackIdentity
import com.example.chatagent.capability.music.capture.PlaybackCaptureManager
import com.example.chatagent.capability.music.capture.PlaybackCaptureState
import com.example.chatagent.capability.music.capture.MoodCaptureBuffer
import com.example.chatagent.capability.music.capture.TempoCaptureBuffer
import com.example.chatagent.capability.music.metadata.ItunesMetadataState
import com.example.chatagent.capability.music.metadata.ItunesSearchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

data class MediaAnalysisState(
    val notificationAccessGranted: Boolean = false,
    val currentMedia: CurrentMediaInfo = CurrentMediaInfo(),
    val itunesMetadataState: ItunesMetadataState = ItunesMetadataState.Idle,
    val capture: PlaybackCaptureState = PlaybackCaptureState(),
    val modelStatus: YamnetModelStatus = YamnetModelStatus.NOT_READY,
    val analysisStatus: YamnetAnalysisStatus = YamnetAnalysisStatus.INPUT_INSUFFICIENT,
    val result: YamnetAnalysisResult? = null,
    val lastAnalysisTrigger: AnalysisTrigger? = null,
    val automaticAnalysisCount: Int = 0,
    val moodSchedule: String = "Waiting for track duration",
    val moodActiveWindow: MoodAnalysisWindow? = null,
    val moodCollectedSeconds: Float = 0f,
    val moodTargetSeconds: Int = 0,
    val savedTrackSessionCount: Int = 0,
    val savedAnalysisCount: Int = 0,
    val savedSessions: List<YamnetTrackSession> = emptyList(),
    val storageMessage: String? = null,
    val tempoStatus: TempoAnalysisStatus = TempoAnalysisStatus.IDLE,
    val tempoCollectedSeconds: Float = 0f,
    val tempoTargetSeconds: Int = 60,
    val tempoBpm: Float? = null,
    val tempoRawBpm: Float? = null,
    val tempoAnalyzedSeconds: Float? = null,
    val tempoConfidence: Float? = null,
    val tempoIsConfident: Boolean? = null,
    val tempoMessage: String? = null,
    val errorMessage: String? = null
) {
    val canAnalyze: Boolean
        get() = modelStatus == YamnetModelStatus.READY &&
            capture.hasAnalysisWindow &&
            analysisStatus != YamnetAnalysisStatus.RUNNING
}

class MediaAnalysisViewModel(application: Application) : AndroidViewModel(application) {
    private val currentMediaRepository = CurrentMediaRepository(application)
    private val classifier = YamnetAudioClassifier(application)
    private val historyRepository = YamnetAnalysisHistoryRepository(application)
    private val walkTracker = com.example.chatagent.feature.walking.data.WalkTracker.getInstance(application)
    private fun recordingAllowed(): Boolean = walkTracker.state.value.let {
        it.isTrackingActive && !it.isPaused && !it.needsResumeConfirmation && !it.isFinishing
    }
    private val trackSessions = MediaTrackSessionCoordinator(historyRepository, recordingAllowed = ::recordingAllowed)
    private val storage = MediaAnalysisStorageCoordinator(historyRepository)
    private val mood = MoodAnalysisCoordinator()
    private val tempoEstimator = BeatThisTempoEstimator(application)
    private val tempo = TempoAnalysisCoordinator(
        scope = viewModelScope,
        estimator = tempoEstimator,
        activeSessionId = { trackSessions.activeSessionId },
        ensureSession = { media -> ensureWalkSession(media, currentCaptureSessionId) },
        saveTempo = { sessionId, status, bpm, confidence, seconds, message, measurementId ->
            historyRepository.saveTempo(sessionId, status, bpm, confidence, seconds, message, measurementId)
        },
        onStorageMessage = ::updateStorageSummary,
        analysisAllowed = ::recordingAllowed
    )
    private val itunesRepository = ItunesSearchRepository()
    private val metadata = MediaMetadataCoordinator(itunesRepository::findSupplement)

    private val _uiState = MutableStateFlow(
        MediaAnalysisState(
            modelStatus = if (classifier.assetsAvailable()) {
                YamnetModelStatus.READY
            } else {
                YamnetModelStatus.NOT_READY
            }
        )
    )
    val uiState: StateFlow<MediaAnalysisState> = _uiState.asStateFlow()

    private val yamnet = YamnetAnalysisCoordinator(
        scope = viewModelScope,
        classifier = classifier,
        ensureSession = ::ensureWalkSession,
        appendAnalysis = historyRepository::appendAnalysis,
        onStorageMessage = ::updateStorageSummary,
        onScheduledCompleted = ::completeScheduledMoodWindow,
        analysisAllowed = ::recordingAllowed
    )
    private var observedPlaying = false
    private var captureWasRunning = false
    private var currentCaptureSessionId = 0L
    private var metadataJob: Job? = null
    private val mediaLifecycleMutex = Mutex()
    private var mediaRefreshJob: Job? = null
    private var pendingMediaRefresh: CurrentMediaInfo? = null

    private val activeSessionId get() = trackSessions.activeSessionId
    private val activeTrackKey get() = trackSessions.activeTrackKey
    private val activeTrackMedia get() = trackSessions.activeTrackMedia
    private val activeTrackStartedAtElapsedMs get() = trackSessions.activeTrackStartedAtElapsedMs

    private suspend fun ensureWalkSession(media: CurrentMediaInfo, captureSessionId: Long): String? =
        mediaLifecycleMutex.withLock { trackSessions.ensureSession(media, captureSessionId) }

    init {
        viewModelScope.launch {
            walkTracker.state.collect {
                mediaLifecycleMutex.withLock {
                    if (!recordingAllowed()) {
                        tempo.onRecordingEnded()
                        trackSessions.finishOutsideWalk()
                        observedPlaying = false
                    }
                }
            }
        }
        viewModelScope.launch { updateStorageSummary("Saved history loaded") }
        // The foreground service publishes only in-memory PCM buffer metadata here.
        viewModelScope.launch {
            PlaybackCaptureManager.state.collect { captureState ->
                val captureIsRunning = captureState.status == CaptureStatus.RUNNING
                val wasCaptureRunning = captureWasRunning
                val captureStarted = !wasCaptureRunning && captureIsRunning
                captureWasRunning = captureIsRunning
                currentCaptureSessionId = captureState.captureSessionId

                if (captureStarted && observedPlaying) {
                    resetAnalysisCycle(resetAutomaticCount = false)
                }

                when {
                    captureStarted -> {
                        val media = _uiState.value.currentMedia
                        tempo.onCaptureStarted(media, currentCaptureSessionId, tempoIdentity(media), tempoMayCollect())
                    }
                    !captureIsRunning && wasCaptureRunning -> tempo.onCaptureEnded()
                }

                _uiState.update { current ->
                    current.copy(capture = captureState)
                }
                yamnet.updateCaptureAvailability(captureState.hasAnalysisWindow)
            }
        }
        viewModelScope.launch {
            MoodCaptureBuffer.state.collect { moodBuffer ->
                _uiState.update {
                    it.copy(
                        moodCollectedSeconds = moodBuffer.collectedSeconds,
                        moodTargetSeconds = moodBuffer.targetSeconds
                    )
                }
                mood.readyAnalysis(yamnet.isBusy)?.let(::launchScheduledMoodAnalysis)
            }
        }
        viewModelScope.launch {
            TempoCaptureBuffer.state.collect { tempoBuffer ->
                tempo.onBufferProgress(tempoBuffer.collectedSeconds)
            }
        }
        viewModelScope.launch { tempo.state.collect(::applyTempoUi) }
        viewModelScope.launch { yamnet.state.collect(::applyYamnetUi) }
        viewModelScope.launch {
            while (isActive) {
                refreshCurrentMedia()
                delay(MEDIA_REFRESH_INTERVAL_MS)
            }
        }
    }

    fun refreshCurrentMedia() {
        val media = currentMediaRepository.getCurrentMedia()
        _uiState.update {
            it.copy(
                notificationAccessGranted = currentMediaRepository.hasNotificationAccess(),
                currentMedia = media
            )
        }

        pendingMediaRefresh = media
        if (mediaRefreshJob?.isActive == true) return
        mediaRefreshJob = viewModelScope.launch {
            mediaLifecycleMutex.withLock {
                while (true) {
                    val latest = pendingMediaRefresh ?: break
                    pendingMediaRefresh = null
                    processCurrentMedia(latest)
                }
            }
        }
    }

    private suspend fun processCurrentMedia(media: CurrentMediaInfo) {
        if (!recordingAllowed()) {
            trackSessions.finishOutsideWalk()
            observedPlaying = false
            return
        }
        val isPlaying = media.hasMedia && media.playbackState == PLAYING_STATE
        val trackKey = MediaTrackIdentity.keyOrNull(media)
        val wasPlaying = observedPlaying
        observedPlaying = isPlaying
        val lifecycle = trackSessions.update(media, isPlaying, wasPlaying, currentCaptureSessionId)
        lifecycle.tempoCacheKeyToRemove?.let(TempoSessionMemoryCache::remove)
        lifecycle.opened?.let { opened ->
            val matched = (_uiState.value.itunesMetadataState as? ItunesMetadataState.Matched)
                ?.supplement?.takeIf { metadata.activeTrackKey == trackKey }
            if (matched != null) historyRepository.saveItunesSupplement(opened.sessionId, matched)
        }
        lifecycle.storageMessage?.let { message ->
            if (lifecycle.error == null) updateStorageSummary(message)
            else _uiState.update { it.copy(storageMessage = message) }
        }
        if (lifecycle.resetAnalysisCycle) resetAnalysisCycle(lifecycle.resetAutomaticCount)
        trackSessions.saveCurrentMetadata(media)
        refreshItunesMetadata(media, trackKey)
        handleMoodLifecycle(media, isPlaying)
        tempo.onMedia(media, tempoIdentity(media), "capture:$currentCaptureSessionId", captureWasRunning, isPlaying, wasPlaying)
    }

    fun analyzeWindow() {
        val current = _uiState.value
        if (current.modelStatus != YamnetModelStatus.READY) {
            _uiState.update {
                it.copy(
                    analysisStatus = YamnetAnalysisStatus.FAILED,
                    errorMessage = "YAMNet model is not ready"
                )
            }
            return
        }
        if (!current.capture.hasAnalysisWindow) {
            _uiState.update {
                it.copy(
                    analysisStatus = YamnetAnalysisStatus.INPUT_INSUFFICIENT,
                    errorMessage = "10 seconds of playback PCM has not been collected yet"
                )
            }
            return
        }
        val songElapsedMs = activeTrackStartedAtElapsedMs
            ?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0L) }
            ?: 0L
        yamnet.analyze(
            YamnetAnalysisRequest(
                media = current.currentMedia,
                captureSessionId = currentCaptureSessionId,
                trigger = AnalysisTrigger.MANUAL,
                moodWindow = null,
                songElapsedMs = songElapsedMs,
                pcmProvider = { PlaybackCaptureManager.copyAnalysisWindow() }
            )
        )
    }

    /** Clears volatile PCM/result state only; previously saved analysis history is retained. */
    fun clear() {
        yamnet.clear()
        PlaybackCaptureManager.clear()
        _uiState.update {
            it.copy(
                storageMessage = "PCM and current result cleared; saved history retained"
            )
        }
    }

    fun refreshSavedHistory() {
        viewModelScope.launch {
            updateStorageSummary(_uiState.value.storageMessage ?: "Saved history refreshed")
        }
    }

    fun deleteSavedAnalysis(sessionId: String, analysisId: String, analyzedAtEpochMs: Long) {
        viewModelScope.launch {
            applyStorage(storage.deleteAnalysis(sessionId, analysisId, analyzedAtEpochMs))
        }
    }

    fun onRecapturedTracksDeleted(trackIds: Set<String>) {
        if (trackSessions.clearDeletedSessions(trackIds)) {
            tempo.clearForDeletedTrack()
            mood.clear()
            metadataJob?.cancel()
            metadata.cancel()
            resetAnalysisCycle(resetAutomaticCount = true)
        }
        viewModelScope.launch { updateStorageSummary("Recaptured History music cleared from database") }
    }

    fun deleteSavedTrackSession(sessionId: String) {
        val deletingActiveSession = trackSessions.containsSession(sessionId)
        val deletingTrackKey = if (deletingActiveSession) activeTrackKey else null
        if (deletingActiveSession) {
            // Prevent an in-flight analysis from writing back into a session the user removed.
            yamnet.reset(resetAutomaticCount = false)
        }
        viewModelScope.launch {
            val snapshot = storage.deleteTrack(sessionId)
            if (snapshot.changed) trackSessions.markDeleted(sessionId, deletingTrackKey)
            applyStorage(snapshot)
        }
    }

    private fun handleMoodLifecycle(media: CurrentMediaInfo, isPlaying: Boolean) {
        val update = mood.update(media, tempoIdentity(media), captureWasRunning, isPlaying, yamnet.isBusy)
        if (update.resetAnalysis) {
            yamnet.reset(resetAutomaticCount = true)
        }
        update.ui?.let(::applyMoodUi)
        update.analysis?.let(::launchScheduledMoodAnalysis)
    }

    private fun launchScheduledMoodAnalysis(request: ScheduledMoodAnalysis) {
        yamnet.analyze(
            YamnetAnalysisRequest(
                media = _uiState.value.currentMedia,
                captureSessionId = currentCaptureSessionId,
                trigger = AnalysisTrigger.AUTOMATIC,
                moodWindow = request.window,
                songElapsedMs = request.songElapsedMs,
                pcmProvider = { MoodCaptureBuffer.copyCompleted() }
            )
        )
    }

    private fun completeScheduledMoodWindow() {
        applyMoodUi(mood.complete())
    }

    private fun applyMoodUi(moodUi: MoodUiSnapshot) {
        _uiState.update {
            it.copy(
                analysisStatus = if (moodUi.insufficient) YamnetAnalysisStatus.INPUT_INSUFFICIENT else it.analysisStatus,
                result = if (moodUi.insufficient) null else it.result,
                automaticAnalysisCount = if (moodUi.insufficient) 0 else it.automaticAnalysisCount,
                lastAnalysisTrigger = if (moodUi.insufficient) null else it.lastAnalysisTrigger,
                moodSchedule = moodUi.schedule,
                moodActiveWindow = moodUi.activeWindow,
                moodCollectedSeconds = 0f,
                moodTargetSeconds = moodUi.targetSeconds
            )
        }
    }

    /** Restarts only BPM collection; YAMNet buffers/results and MediaProjection stay untouched. */
    fun reanalyzeTempo() {
        val media = _uiState.value.currentMedia
        tempo.reanalyze(tempoIdentity(media), "capture:$currentCaptureSessionId", tempoMayCollect())
    }

    private fun tempoMayCollect(): Boolean {
        val media = _uiState.value.currentMedia
        return media.playbackState == PLAYING_STATE || !media.hasMedia
    }

    private fun tempoIdentity(media: CurrentMediaInfo): String? {
        if (!media.hasMedia) return null
        val stableKey = activeTrackKey ?: trackSessions.candidateTrackKey ?: MediaTrackIdentity.keyOrNull(media)
        return stableKey?.let { "$currentCaptureSessionId|$it" }
    }

    private fun refreshItunesMetadata(media: CurrentMediaInfo, trackKey: String?) {
        when (metadata.begin(media, trackKey)) {
            MetadataRequestDecision.Idle -> {
                metadataJob?.cancel()
                _uiState.update { it.copy(itunesMetadataState = ItunesMetadataState.Idle) }
                return
            }
            MetadataRequestDecision.Unchanged -> return
            MetadataRequestDecision.Lookup -> metadataJob?.cancel()
        }
        val requestedKey = checkNotNull(trackKey)
        _uiState.update { it.copy(itunesMetadataState = ItunesMetadataState.Loading) }
        metadataJob = viewModelScope.launch {
            val result = metadata.resolve(media, requestedKey) ?: return@launch
            _uiState.update { it.copy(itunesMetadataState = result) }
            val match = (result as? ItunesMetadataState.Matched)?.supplement
            val sessionId = activeSessionId
            if (match != null && activeTrackKey == requestedKey && sessionId != null) {
                withContext(Dispatchers.IO) {
                    historyRepository.saveItunesSupplement(sessionId, match)
                }
                updateStorageSummary("iTunes genre/release date/preview URL supplemented")
            }
        }
    }

    private suspend fun updateStorageSummary(message: String) {
        applyStorage(storage.refresh(message))
    }

    private fun applyStorage(snapshot: MediaStorageSnapshot) {
        _uiState.update {
            it.copy(
                savedTrackSessionCount = snapshot.trackCount,
                savedAnalysisCount = snapshot.analysisCount,
                savedSessions = snapshot.sessions,
                storageMessage = snapshot.message
            )
        }
    }

    private fun applyTempoUi(tempoUi: TempoUiSnapshot) {
        _uiState.update {
            it.copy(
                tempoStatus = tempoUi.status,
                tempoCollectedSeconds = tempoUi.collectedSeconds,
                tempoTargetSeconds = tempoUi.targetSeconds,
                tempoBpm = tempoUi.bpm,
                tempoRawBpm = tempoUi.rawBpm,
                tempoAnalyzedSeconds = tempoUi.analyzedSeconds,
                tempoConfidence = tempoUi.confidence,
                tempoIsConfident = tempoUi.isConfident,
                tempoMessage = tempoUi.message
            )
        }
    }

    private fun applyYamnetUi(yamnetUi: YamnetUiSnapshot) {
        _uiState.update {
            it.copy(
                modelStatus = if (yamnetUi.modelFailed) YamnetModelStatus.FAILED else it.modelStatus,
                analysisStatus = yamnetUi.status,
                result = yamnetUi.result,
                lastAnalysisTrigger = yamnetUi.lastTrigger,
                automaticAnalysisCount = yamnetUi.automaticCount,
                errorMessage = yamnetUi.errorMessage
            )
        }
    }

    private fun resetAnalysisCycle(resetAutomaticCount: Boolean) {
        yamnet.reset(resetAutomaticCount)
        PlaybackCaptureManager.clear()
    }

    override fun onCleared() {
        tempo.close()
        yamnet.close()
        metadataJob?.cancel()
        activeSessionId?.let {
            FINALIZATION_SCOPE.launch {
                runCatching { trackSessions.finishForShutdown() }
            }
        }
        classifier.close()
        tempoEstimator.close()
        super.onCleared()
    }

    companion object {
        // Finishing the last playback must outlive an Activity-owned ViewModel teardown.
        private val FINALIZATION_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private const val PLAYING_STATE = "PLAYING"
        private const val MEDIA_REFRESH_INTERVAL_MS = 1_000L
    }

}
