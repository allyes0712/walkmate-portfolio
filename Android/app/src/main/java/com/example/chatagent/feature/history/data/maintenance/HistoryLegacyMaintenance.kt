package com.example.chatagent.feature.history.data.maintenance

import android.content.Context
import com.example.chatagent.feature.history.data.storage.JsonHistoryRecordStore
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.location.LocationCaptureHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Startup-only legacy normalization; background address patches compare their input snapshot. */
class HistoryLegacyMaintenance(private val appContext: Context, private val store: JsonHistoryRecordStore, private val scope: CoroutineScope) {
    /**
     * 과거에 '산책 중 남긴 사진 📸'과 산책 완주 기록이 각각 별개의 포인트로 분리 저장된 경우,
     * 해당 사진 정보를 산책 기록에 통합하고 대표 포인트를 사진 촬영 위치로 승격합니다.
     */
    fun mergeLegacySplitPhotoWalkRecords() {
        val current = store.records.value
        val photoRecords = current.filter { !it.isWalkRecord && it.photoPath != null && it.note.contains("산책 중 남긴 사진") }
        if (photoRecords.isEmpty()) return

        val walkRecords = current.filter { it.isWalkRecord && it.photoPath == null && it.routePoints.isNotEmpty() }
        if (walkRecords.isEmpty()) return

        val mergedWalkMap = mutableMapOf<String, HistoryItem>()
        val consumedPhotoIds = mutableSetOf<String>()

        for (walk in walkRecords) {
            val walkDurationMs = if (walk.walkDurationSeconds > 0L) walk.walkDurationSeconds * 1000L else 10 * 60 * 1000L
            val walkStartTime = walk.timestamp - walkDurationMs - 60_000L
            val walkEndTime = walk.timestamp + 60_000L

            val matchedPhoto = photoRecords.firstOrNull { photo ->
                photo.id !in consumedPhotoIds && photo.timestamp in walkStartTime..walkEndTime
            } ?: photoRecords.firstOrNull { photo ->
                photo.id !in consumedPhotoIds && Math.abs(photo.timestamp - walk.timestamp) <= 15 * 60 * 1000L
            }

            if (matchedPhoto != null && matchedPhoto.latitude != null && matchedPhoto.longitude != null) {
                consumedPhotoIds.add(matchedPhoto.id)
                mergedWalkMap[walk.id] = walk.copy(
                    latitude = matchedPhoto.latitude,
                    longitude = matchedPhoto.longitude,
                    locationAddress = if (matchedPhoto.locationAddress.isNotBlank() && !matchedPhoto.locationAddress.startsWith("위도")) {
                        matchedPhoto.locationAddress
                    } else walk.locationAddress,
                    photoPath = matchedPhoto.photoPath,
                    themeMapJson = matchedPhoto.themeMapJson,
                    accentColorHex = matchedPhoto.accentColorHex,
                    colorFindTargetHex = matchedPhoto.colorFindTargetHex,
                    colorFindMatched = matchedPhoto.colorFindMatched
                )
            }
        }

        if (consumedPhotoIds.isNotEmpty()) {
            val updated = current
                .filterNot { it.id in consumedPhotoIds }
                .map { item -> mergedWalkMap[item.id] ?: item }
            store.mutate { updated }
        }
    }

    /**
     * 기존 산책 기록 중 사진(photoPath)이 없는 기록에 한해, routePoints가 2개 이상 존재하고
     * 현재 저장된 좌표가 산책로의 실제 50% 물리적 중간 지점과 3m 이상 차이나는 기록들을 감지하여
     * 중간 지점 좌표(latitude, longitude) 및 주소(locationAddress)로 소급 갱신합니다.
     * (사진이 등록된 산책 기록은 사진 촬영 위치가 루트 대표 포인트이므로 그대로 유지합니다)
     */
    fun migrateExistingRecordsToMidpoint() {
        val current = store.records.value
        var changed = false
        val updated = current.map { item ->
            val isWalk = item.isWalkRecord || item.routePoints.isNotEmpty()
            if (isWalk && item.routePoints.isNotEmpty()) {
                val mid = LocationCaptureHelper.calculateRouteMidpoint(item.routePoints)
                    ?: item.routePoints.firstOrNull()
                if (mid != null) {
                    val lat = item.latitude
                    val lng = item.longitude
                    val needUpdate = if (item.photoPath == null) {
                        lat == null || lng == null ||
                            (item.routePoints.size >= 2 && LocationCaptureHelper.computeDistanceMeters(lat, lng, mid.latitude, mid.longitude) > 3.0)
                    } else {
                        lat == null || lng == null
                    }
                    if (needUpdate) {
                        changed = true
                        item.copy(latitude = mid.latitude, longitude = mid.longitude)
                    } else {
                        item
                    }
                } else {
                    item
                }
            } else {
                item
            }
        }

        if (changed) {
            store.mutate { updated }
            // 비동기로 중간 지점 주소(Geocoder) 역지오코딩 갱신
            scope.launch {
                updateAddressesForMidpoint()
            }
        }
    }

    private suspend fun updateAddressesForMidpoint() {
        val snapshot = store.records.value
        val newAddressMap = mutableMapOf<String, String>()

        for (item in snapshot) {
            val lat = item.latitude
            val lng = item.longitude
            if (item.isWalkRecord && item.photoPath == null && lat != null && lng != null && item.routePoints.size >= 2) {
                val newAddr = LocationCaptureHelper.getAddress(appContext, lat, lng)
                if (newAddr.isNotBlank() && !newAddr.startsWith("위도") && newAddr != item.locationAddress) {
                    newAddressMap[item.id] = newAddr
                }
            }
        }

        if (newAddressMap.isNotEmpty()) {
            store.mutate { current -> current.map { item ->
                val updatedAddr = newAddressMap[item.id]
                val before = snapshot.firstOrNull { it.id == item.id }
                if (updatedAddr != null && before != null && item.latitude == before.latitude &&
                    item.longitude == before.longitude && item.photoPath == before.photoPath &&
                    item.locationAddress == before.locationAddress) item.copy(locationAddress = updatedAddr) else item
            } }
        }
    }

}
