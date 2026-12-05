package com.example.chatagent.feature.history.presentation.map.model

import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng

/**
 * 마커가 화면 하단의 히스토리 카드(약 300dp) 바로 위,
 * 남은 화면 영역의 정중앙에 위치하도록 카메라 중심 LatLng 좌표를 계산합니다.
 */
data class HistoryCluster(
    val id: String,
    val position: LatLng,
    val address: String,
    val records: List<HistoryItem>
)
