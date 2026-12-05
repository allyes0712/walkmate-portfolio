package com.example.chatagent.feature.sharing

import com.example.chatagent.feature.walking.domain.WalkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal val WalkState.shareableWalkId: String?
    get() = recordId.takeIf { isTrackingActive && !isPaused && !isFinishing && !isSimulating && !needsResumeConfirmation }

internal class LiveShareTarget(val friend: WalkFriend, val walkId: String, val consentAtMillis: Long)

/** 화면을 떠나도 포그라운드 산책의 위치를 보내고, 일시정지·종료 후에는 새 동의를 받는다. */
internal class LiveWalkSharing(
    private val api: LiveLocationPublisher,
    private val walk: StateFlow<WalkState>,
    private val refreshLocation: () -> Unit,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val _target = MutableStateFlow<LiveShareTarget?>(null)
    val target = _target.asStateFlow()
    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()

    init {
        scope.launch {
            walk.map { it.shareableWalkId }.distinctUntilChanged().collect { active ->
                if (_target.value?.walkId != active && _target.value != null) stop()
            }
        }
        scope.launch {
            // Finish closing the previous session before opening a new recipient's session.
            _target.collectLatest { target -> if (target != null) publishUntilStopped(target) }
        }
    }

    fun start(friend: WalkFriend) {
        val id = walk.value.shareableWalkId ?: return
        _message.value = "위치 공유 연결 중"
        _target.value = LiveShareTarget(friend, id, now())
    }

    fun stop() {
        _target.value = null
        _message.value = ""
    }

    private suspend fun publishUntilStopped(target: LiveShareTarget) {
        var session: String? = null
        var lastSent = Long.MIN_VALUE
        var lastRefresh = 0L
        try {
            while (_target.value === target && walk.value.shareableWalkId == target.walkId) {
                try {
                    // Even if the screen stops sharing during open, retain the returned ID for DELETE.
                    if (session == null) withContext(NonCancellable) { session = api.open(target.friend) }
                    currentCoroutineContext().ensureActive()
                    val state = walk.value
                    if (_target.value !== target || state.shareableWalkId != target.walkId) break
                    val time = now()
                    // 재개·친구 변경 후에는 이번 동의 이후에 실제로 측정된 좌표부터 보낸다.
                    val fix = state.liveFix?.takeIf {
                        it.recordedAtMillis >= target.consentAtMillis && time - it.recordedAtMillis in 0..FRESH_FIX_MS
                    }
                    if (fix == null) {
                        _message.value = "새 GPS 위치를 기다리는 중"
                        if (time - lastRefresh >= FRESH_FIX_MS) {
                            lastRefresh = time
                            refreshLocation()
                        }
                    } else if (fix.recordedAtMillis > lastSent) {
                        api.publish(requireNotNull(session), fix)
                        lastSent = fix.recordedAtMillis
                        _message.value = "내 위치 공유 중"
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: IOException) {
                    if (_target.value !== target) break
                    if (failure is SharingError && failure.status in setOf(401, 403, 404)) {
                        _message.value = failure.message.orEmpty()
                        _target.value = null
                        break
                    }
                    _message.value = if (failure is SharingError) failure.message.orEmpty() else "위치 공유 재연결 중"
                }
                delay(SEND_INTERVAL_MS)
            }
        } finally {
            withContext(NonCancellable) {
                session?.let {
                    try { api.close(it) } catch (_: IOException) {
                        // The server expires the last GPS sample even if the device goes offline.
                    }
                }
            }
        }
    }

    private companion object {
        const val SEND_INTERVAL_MS = 3_000L
        const val FRESH_FIX_MS = 15_000L
    }
}
