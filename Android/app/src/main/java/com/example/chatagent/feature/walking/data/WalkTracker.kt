package com.example.chatagent.feature.walking.data

import android.content.Context
import android.location.Location
import android.os.SystemClock
import android.util.Log
import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.MediaCaptureHelper
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.walking.domain.ActiveWalkPhoto
import com.example.chatagent.feature.walking.domain.WalkLocationRecorder
import com.example.chatagent.feature.walking.domain.WalkSessionLifecycle
import com.example.chatagent.feature.walking.domain.WalkState
import com.example.chatagent.feature.walking.service.WalkTrackingService
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class WalkTracker(private val context: Context) {
    private val _state = MutableStateFlow(WalkState())
    val state: StateFlow<WalkState> = _state.asStateFlow()

    private val locationRecorder = WalkLocationRecorder(FusedWalkLocationSource.Companion::bearingBetween)
    private val locationSource = FusedWalkLocationSource(context) { sample ->
        _state.value = locationRecorder.apply(_state.value, sample, SystemClock.elapsedRealtime())
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var timerJob: Job? = null
    private var checkpointJob: Job? = null
    private val stepSensor = WalkStepSensor(context) { count ->
        val current = _state.value
        if (current.isTrackingActive && !current.isPaused && !current.isSimulating && !current.isFinishing) {
            _state.value = current.copy(liveStepCount = count)
        }
    }
    private val checkpointStore = WalkCheckpointStore(context.applicationContext)
    private var simulationJob: Job? = null
    private val mediaAccumulator = WalkMediaAccumulator()
    private val sessionLifecycle = WalkSessionLifecycle()

    fun hasLocationPermission(): Boolean = locationSource.hasPermission()

    fun hasStepSensor(): Boolean = stepSensor.isAvailable()

    fun startListeningLocation() = locationSource.start()

    /** 앱 시작 시 캐시 좌표 대신 실제 현재 위치를 한 번 요청한다. */
    fun refreshCurrentLocation() = locationSource.refresh()

    fun checkAndRecordCurrentMedia() {
        try {
            val media = MediaCaptureHelper.captureCurrentMedia(context)
            _state.value = _state.value.copy(
                currentMedia = media.takeIf { it.isActivelyPlayingTrack() }
            )
            val confirmed = mediaAccumulator.observe(media)
            if (confirmed != null) appendConfirmedMedia(confirmed)
        } catch (e: Exception) {
            android.util.Log.e("WalkTracker", "Failed to capture current media", e)
        }
    }

    private fun appendConfirmedMedia(media: CapturedMedia) {
        val current = _state.value.playlist
        val updated = mergeMediaPlayCount(current, media)
        _state.value = _state.value.copy(playlist = updated)
        val playCount = updated.firstOrNull {
            it.title.equals(media.title, ignoreCase = true) &&
                it.artist.equals(media.artist, ignoreCase = true)
        }?.playCount ?: 1
        android.util.Log.d(
            "WalkTracker",
            "Media confirmed: ${media.appName} / ${media.title} / ${media.artist} / playCount=$playCount"
        )
    }

    fun startTracking() {
        if (sessionLifecycle.tryStart() == null) return

        // 기록 전 수신한 좌표는 출발점으로 쓰지 않는다. 시작 이후 들어온 첫 위치가 기준점이다.
        val freshDisplayLocation = locationRecorder.startSegment(SystemClock.elapsedRealtime())
        startListeningLocation()
        mediaAccumulator.reset()
        val startedAtMillis = System.currentTimeMillis()

        _state.value = _state.value.copy(
            isTrackingActive = true,
            hasAccurateLocation = _state.value.hasAccurateLocation && freshDisplayLocation,
            isPaused = false,
            durationSeconds = 0L,
            startedAtMillis = startedAtMillis,
            lastCheckpointAtMillis = null,
            recordId = UUID.randomUUID().toString(),
            liveStepCount = 0L,
            needsResumeConfirmation = false,
            wasRecovered = false,
            totalDistanceMeters = 0f,
            currentSpeedMps = 0f,
            routePoints = emptyList(),
            routePointTimings = emptyList(),
            playlist = emptyList(),
            currentMedia = null,
            activePhoto = null,
            memo = ""
        )

        if (!stepSensor.start()) _state.value = _state.value.copy(liveStepCount = null)

        // 포그라운드 서비스 시작하여 화면 꺼짐 및 백그라운드에서도 GPS 수신 보장
        WalkTrackingService.start(context)

        // 산책 시작 즉시 현재 재생 중인 음악 관찰 시작
        checkAndRecordCurrentMedia()

        startSessionJobs()
    }

    /** Restores a checkpoint paused; location and foreground work restart only on confirmation. */
    suspend fun recoverCheckpoint(repository: HistoryRepository): Boolean {
        if (_state.value.isTrackingActive) return false
        val recovered = checkpointStore.recoverIfNeeded(repository) ?: return false
        if (sessionLifecycle.tryStart() == null) return false
        mediaAccumulator.reset()
        locationRecorder.reset()
        _state.value = recovered
        return true
    }

    fun resumeRecoveredWalk(): Boolean {
        val recovered = _state.value
        if (!recovered.needsResumeConfirmation || !hasLocationPermission()) return false
        _state.value = recovered.copy(
            isPaused = false,
            needsResumeConfirmation = false,
            lastCheckpointAtMillis = null,
            isMoving = false,
            currentSpeedMps = 0f
        )
        val recoveredSteps = recovered.liveStepCount ?: 0L
        _state.value = _state.value.copy(
            liveStepCount = if (stepSensor.start(recoveredSteps)) recoveredSteps else null
        )
        locationRecorder.startSegment(SystemClock.elapsedRealtime())
        startListeningLocation()
        WalkTrackingService.start(context)
        checkAndRecordCurrentMedia()
        startSessionJobs()
        scope.launch { checkpointNow() }
        return true
    }

    private fun startSessionJobs() {

        // 1초마다 시간 증가 및 2초마다 미디어 재생 상태 체크
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                if (_state.value.isPaused) continue
                val newSec = _state.value.durationSeconds + 1
                val isStale = locationRecorder.isMotionStale(System.currentTimeMillis()) && !_state.value.isSimulating

                _state.value = _state.value.copy(
                    durationSeconds = newSec,
                    currentSpeedMps = if (isStale) 0f else _state.value.currentSpeedMps,
                    isMoving = if (isStale) false else _state.value.isMoving
                )
                if (newSec % 2L == 0L) {
                    checkAndRecordCurrentMedia()
                }
            }
        }
        checkpointJob?.cancel()
        checkpointJob = scope.launch {
            checkpointNow()
            while (isActive) {
                delay(30_000L)
                checkpointNow()
            }
        }
    }

    fun setActivePhoto(photo: ActiveWalkPhoto?) {
        if (_state.value.isFinishing) return
        _state.value = _state.value.copy(activePhoto = photo)
        scope.launch { checkpointNow() }
    }

    fun setMemo(memo: String) {
        if (!_state.value.isTrackingActive || _state.value.isFinishing) return
        _state.value = _state.value.copy(memo = memo.trim())
        scope.launch { checkpointNow() }
    }

    fun togglePauseTracking() {
        if (!_state.value.isTrackingActive || _state.value.isFinishing ||
            _state.value.needsResumeConfirmation) return
        val pause = !_state.value.isPaused
        if (pause) stepSensor.pause() else stepSensor.resume()
        _state.value = _state.value.copy(
            isPaused = pause,
            isMoving = false,
            currentSpeedMps = 0f
        )
        scope.launch { checkpointNow() }
        // 재개 직후 일시정지 구간의 거리가 한 번에 더해지지 않도록 기준 위치를 초기화한다.
        if (!pause) {
            locationRecorder.startSegment(SystemClock.elapsedRealtime())
        }
    }

    /**
     * Claims and stops the active session exactly once.
     *
     * Dashboard and the global overlay can both issue a finish action. Returning
     * null for every call after the first prevents a cleared, empty state from
     * being persisted as a second walk record.
     */
    fun activeSessionId(): Long? = sessionLifecycle.currentSessionId()

    suspend fun checkpointNow() {
        val snapshot = _state.value
        if (snapshot.isTrackingActive && snapshot.recordId != null) {
            try {
                checkpointStore.save(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("WalkTracker", "Could not save walk checkpoint", error)
            }
        }
    }

    suspend fun clearCheckpoint(recordId: String?) {
        try {
            checkpointStore.clear(recordId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("WalkTracker", "Could not clear walk checkpoint", error)
        }
    }

    /** Freeze the session while its final snapshot is durably saved. Failure leaves it retryable. */
    suspend fun finishDurably(expectedSessionId: Long, persist: suspend (WalkState) -> Unit): WalkState? {
        if (activeSessionId() != expectedSessionId) return null
        if (!_state.value.needsResumeConfirmation) {
            try {
                mediaAccumulator.finish(MediaCaptureHelper.captureCurrentMedia(context)).forEach(::appendConfirmedMedia)
            } catch (error: Exception) { Log.w("WalkTracker", "Could not finalize music", error) }
        }
        val snapshot = _state.value
        _state.value = snapshot.copy(isPaused = true, isFinishing = true, isMoving = false, currentSpeedMps = 0f)
        return try {
            com.example.chatagent.feature.walking.domain.commitWalkFinish(
                snapshot,
                checkpointStore::save,
                persist,
                stop = { stopTracking(expectedSessionId) },
                clearCheckpoint = { clearCheckpoint(snapshot.recordId) }
            )
        } catch (failure: Exception) {
            if (activeSessionId() == expectedSessionId) _state.value = snapshot
            throw failure
        }
    }

    private fun stopTracking(expectedSessionId: Long) {
        if (!sessionLifecycle.tryClaimFinish(expectedSessionId)) return

        timerJob?.cancel()
        timerJob = null
        stepSensor.stop()
        checkpointJob?.cancel()
        checkpointJob = null
        simulationJob?.cancel()
        simulationJob = null
        locationSource.stop()

        // 포그라운드 서비스 종료
        WalkTrackingService.stop(context)

        // 종료 시점의 곡은 finishDurably가 저장 직전에 확정한다. 여기서는 수집만 정리한다.
        _state.value = _state.value.copy(
            isTrackingActive = false,
            isFinishing = false,
            isPaused = false,
            isMoving = false,
            currentSpeedMps = 0f,
            isSimulating = false,
            routePoints = emptyList(),
            routePointTimings = emptyList(),
            totalDistanceMeters = 0f,
            durationSeconds = 0L,
            startedAtMillis = null,
            lastCheckpointAtMillis = null,
            recordId = null,
            liveStepCount = null,
            needsResumeConfirmation = false,
            wasRecovered = false,
            playlist = emptyList(),
            currentMedia = null,
            activePhoto = null,
            memo = ""
        )
        locationRecorder.reset()
        mediaAccumulator.reset()
    }

    /**
     * 실내나 에뮬레이터에서 고양이가 길을 걷는 모습을 바로 볼 수 있는 가상 산책 시뮬레이터
     */
    fun toggleSimulation() {
        if (_state.value.isSimulating) {
            simulationJob?.cancel()
            _state.value = _state.value.copy(
                isSimulating = false,
                isMoving = false,
                currentSpeedMps = 0f
            )
            val initialCount = _state.value.liveStepCount ?: 0L
            _state.value = _state.value.copy(
                liveStepCount = if (stepSensor.start(initialCount)) initialCount else null
            )
        } else {
            startTracking()
            stepSensor.stop()
            _state.value = _state.value.copy(
                isSimulating = true, isMoving = true, currentSpeedMps = 1.3f,
                liveStepCount = null
            )

            simulationJob = scope.launch {
                val startLat = _state.value.currentPosition.latitude
                val startLng = _state.value.currentPosition.longitude

                // 사각형 산책 코스 웨이포인트 (동네 한 바퀴)
                val offsets = listOf(
                    Pair(0.0003, 0.0),    // 북쪽으로 이동
                    Pair(0.0003, 0.0004), // 동쪽으로 이동
                    Pair(0.0, 0.0004),    // 남쪽으로 이동
                    Pair(0.0, 0.0)        // 서쪽(원점)으로 이동
                )

                var step = 0
                var currentLat = startLat
                var currentLng = startLng

                while (isActive) {
                    val targetOffset = offsets[step % offsets.size]
                    val targetLat = startLat + targetOffset.first
                    val targetLng = startLng + targetOffset.second

                    // 10스텝에 걸쳐 목표 지점으로 부드럽게 이동
                    for (i in 1..15) {
                        if (!isActive) break
                        while (_state.value.isPaused && isActive) {
                            delay(200L)
                        }
                        delay(600L)

                        val dLat = (targetLat - currentLat) / (16 - i)
                        val dLng = (targetLng - currentLng) / (16 - i)

                        val prevLoc = Location("sim").apply {
                            latitude = currentLat
                            longitude = currentLng
                        }
                        currentLat += dLat
                        currentLng += dLng

                        val newLoc = Location("sim").apply {
                            latitude = currentLat
                            longitude = currentLng
                        }

                        val dist = prevLoc.distanceTo(newLoc)
                        val bearing = prevLoc.bearingTo(newLoc)
                        val pos = LatLng(currentLat, currentLng)
                        val simSpeed = dist / 0.6f
                        val timing = RoutePointTiming(
                            recordedAtEpochMs = System.currentTimeMillis(),
                            elapsedRealtimeMs = android.os.SystemClock.elapsedRealtime(),
                            speedMps = simSpeed
                        )

                        _state.value = _state.value.copy(
                            currentPosition = pos,
                            routePoints = _state.value.routePoints + pos,
                            routePointTimings = _state.value.routePointTimings + timing,
                            totalDistanceMeters = _state.value.totalDistanceMeters + dist,
                            bearingDegrees = bearing,
                            currentSpeedMps = simSpeed,
                            isMoving = true
                        )
                    }
                    step++
                }
            }
        }
    }

    /**
     * 산책 중이 아닐 때 일반 지도 탐색 위치 수신을 정지합니다.
     * (산책 중인 경우에는 백그라운드에서도 수신이 유지되도록 정지하지 않습니다.)
     */
    fun stopListeningLocation() {
        if (_state.value.isTrackingActive) return
        locationSource.stop()
    }

    fun release() {
        if (!_state.value.isTrackingActive) {
            stopListeningLocation()
            scope.cancel()
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: WalkTracker? = null

        fun getInstance(context: Context): WalkTracker {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: WalkTracker(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
