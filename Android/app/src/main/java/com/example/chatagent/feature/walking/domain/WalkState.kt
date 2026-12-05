package com.example.chatagent.feature.walking.domain

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.google.android.gms.maps.model.LatLng

data class ActiveWalkPhoto(
    val imagePath: String,
    val position: LatLng,
    val address: String,
    val themeMapJson: String? = null,
    val accentColorHex: String? = null,
    val colorFindTargetHex: String? = null,
    val colorFindMatched: Boolean? = null
)

/** 실제 산책 중 수신한 GPS 좌표와 측정 시각을 한 쌍으로 보관한다. */
data class LiveWalkFix(val position: LatLng, val recordedAtMillis: Long)

data class WalkState(
    val currentPosition: LatLng = LatLng(37.4979, 127.0276), // 초기 기본 좌표 (위치 수신 전)
    val hasAccurateLocation: Boolean = false,
    val routePoints: List<LatLng> = emptyList(),
    val routePointTimings: List<RoutePointTiming?> = emptyList(),
    val playlist: List<CapturedMedia> = emptyList(), // 산책 중 감지된 재생 곡 누적 목록
    val currentMedia: CapturedMedia? = null, // 공유 요청 판단용 현재 재생 곡
    val totalDistanceMeters: Float = 0f,
    val durationSeconds: Long = 0L,
    val startedAtMillis: Long? = null,
    val lastCheckpointAtMillis: Long? = null,
    val recordId: String? = null,
    val liveStepCount: Long? = null,
    val isMoving: Boolean = false,
    val bearingDegrees: Float = 0f,
    val currentSpeedMps: Float = 0f, // 실시간 속도 (m/s)
    val isTrackingActive: Boolean = false,
    val isPaused: Boolean = false,
    val needsResumeConfirmation: Boolean = false,
    val wasRecovered: Boolean = false,
    val isFinishing: Boolean = false,
    val isSimulating: Boolean = false,
    val activePhoto: ActiveWalkPhoto? = null,
    val memo: String = "",
    val liveFix: LiveWalkFix? = null
)
