package com.example.chatagent.feature.walking.presentation

import com.example.chatagent.feature.walking.presentation.WalkingHistorySelectionState
import com.example.chatagent.feature.walking.presentation.rememberWalkingHistorySelectionState
import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.feature.history.presentation.map.util.distanceBetweenHistoryClusters

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.chatagent.feature.history.domain.HistoryItem

internal class WalkingHistorySelectionState {
    var selectedCluster by mutableStateOf<HistoryCluster?>(null)
    var distanceFromPreviousSelectionMeters by mutableStateOf<Double?>(null)
    var selectedRecordId by mutableStateOf<String?>(null)
    var recordToDelete by mutableStateOf<HistoryItem?>(null)
    var originAnchorCluster by mutableStateOf<HistoryCluster?>(null)

    fun clearSelection() {
        originAnchorCluster = null
        selectedCluster = null
        distanceFromPreviousSelectionMeters = null
        selectedRecordId = null
    }

    fun selectMapPoint(
        pointId: String,
        clusters: List<HistoryCluster>,
        focusCluster: (HistoryCluster) -> Unit,
        groupedRecordIds: Set<String> = emptySet(),
        groupPosition: com.google.android.gms.maps.model.LatLng? = null
    ) {
        val groupedClusters = if (groupedRecordIds.isEmpty()) {
            emptyList()
        } else {
            clusters.filter { cluster ->
                cluster.records.any { it.id in groupedRecordIds }
            }
        }
        val groupedRecords = groupedClusters
            .flatMap { it.records }
            .filter { it.id in groupedRecordIds }
            .distinctBy { it.id }
        val found = if (groupedRecords.isNotEmpty()) {
            HistoryCluster(
                id = pointId,
                position = groupPosition ?: groupedClusters.first().position,
                address = groupedClusters.first().address,
                records = groupedRecords
            )
        } else {
            clusters.firstOrNull { cluster ->
                cluster.id == pointId || cluster.records.any { it.id == pointId }
            }
        }

        if (found != null && selectedCluster?.id == found.id) {
            clearSelection()
            return
        }

        distanceFromPreviousSelectionMeters = selectedCluster?.let { previous ->
            found?.let { distanceBetweenHistoryClusters(previous, it) }
        }

        originAnchorCluster = found
        selectedCluster = found
        selectedRecordId = null

        if (found != null) {
            focusCluster(found)
        }
    }

    fun selectTerritory(
        historyId: String,
        clusters: List<HistoryCluster>,
        focusCluster: (HistoryCluster) -> Unit
    ) {
        val found = clusters.firstOrNull { cluster ->
            cluster.records.any { it.id == historyId }
        }

        if (
            found != null &&
            selectedCluster?.id == found.id &&
            selectedRecordId == historyId
        ) {
            clearSelection()
            return
        }

        distanceFromPreviousSelectionMeters = selectedCluster?.let { previous ->
            found?.let { distanceBetweenHistoryClusters(previous, it) }
        }

        originAnchorCluster = found
        selectedCluster = found
        selectedRecordId = historyId

        if (found != null) {
            focusCluster(found)
        }
    }

    fun selectClusterFromCard(
        cluster: HistoryCluster,
        focusCluster: (HistoryCluster) -> Unit
    ) {
        selectedCluster = cluster
        selectedRecordId = null
        focusCluster(cluster)
    }

    fun resetAfterDelete() {
        recordToDelete = null
        clearSelection()
    }
}

@Composable
internal fun rememberWalkingHistorySelectionState(): WalkingHistorySelectionState =
    remember { WalkingHistorySelectionState() }
