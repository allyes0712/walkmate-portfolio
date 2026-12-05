package com.example.chatagent.feature.history.data

import android.content.Context
import android.util.Log
import com.example.chatagent.feature.history.data.alias.HistoryLocationAliasIndexer
import com.example.chatagent.feature.history.data.alias.LocationAliasBackfillWorker
import com.example.chatagent.feature.history.data.maintenance.HistoryWeatherEnricher
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.data.storage.HistoryRecordStore
import com.example.chatagent.feature.history.data.storage.RoomHistoryRecordStore
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.data.WalkEnrichmentWorker
import com.example.chatagent.feature.walking.data.WalkRecordAddress
import com.example.chatagent.platform.location.LocationCaptureHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class HistoryRepository private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val codec = HistoryJsonCodec()
    private val database = com.example.chatagent.platform.database.AppDatabase.getInstance(appContext)
    private val store = RoomHistoryRecordStore(database)
    private val media = HistoryMediaSynchronizer(database)
    private val locationAliases = HistoryLocationAliasIndexer(database)
    val records: StateFlow<List<HistoryItem>> get() = store.records
    private val failures = kotlinx.coroutines.flow.MutableStateFlow<Throwable?>(null)
    val loadError: StateFlow<Throwable?> = failures
    private val weather = HistoryWeatherEnricher(store, scope,
        onError = { Log.w(TAG, "History weather enrichment failed", it) })
    internal val recordStore: HistoryRecordStore get() = store
    init {
        scope.launch {
            try { store.observeChanges() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { failures.value = failure }
        }
    }

    private var maintenanceStarted = false

    /** Invoked once by app bootstrap after storage is available. Normal writes still update indexes. */
    @Synchronized
    fun startMaintenance() {
        if (maintenanceStarted) return
        repairDetachedLegacyRouteSeeds()
        maintenanceStarted = true
        refreshMissingWeather()
        // Startup, import and later saves all reach this flow. Live checkpoints stay outside History.
        // KEEP coalesces repeated emissions; a failed lookup remains eligible for a later retry.
        scope.launch {
            store.records.collect { items ->
                items.filter(WalkRecordAddress::needsRepair).forEach { item ->
                    try {
                        WalkEnrichmentWorker.enqueueAddressRepair(appContext, item)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Could not schedule address repair for ${item.id}", failure)
                    }
                }
            }
        }
        // 기존 기록과 복원된 기록도 새 기록과 동일한 Cell/Alias 파이프라인으로 소급 처리한다.
        scope.launch {
            try {
                locationAliases.rebuildAll(store.records.value)
                LocationAliasBackfillWorker.enqueue(appContext)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Location alias backfill initialization failed", failure)
            }
        }
    }
    suspend fun addRecord(item: HistoryItem) = withContext(Dispatchers.IO) {
        store.addRecord(item)
        store.records.value.firstOrNull { it.id == item.id }?.let(locationAliases::rebuildHistory)
        LocationAliasBackfillWorker.enqueue(appContext)
        weather.enrich(item.id)
    }
    suspend fun updateRecord(item: HistoryItem) = withContext(Dispatchers.IO) {
        store.updateRecord(item)
        store.records.value.firstOrNull { it.id == item.id }?.let(locationAliases::rebuildHistory)
        LocationAliasBackfillWorker.enqueue(appContext)
    }
    suspend fun updateRecord(id: String, transform: (HistoryItem) -> HistoryItem) =
        withContext(Dispatchers.IO) {
            store.updateRecord(id, transform)
            store.records.value.firstOrNull { it.id == id }?.let(locationAliases::rebuildHistory)
            LocationAliasBackfillWorker.enqueue(appContext)
        }
    suspend fun updateRecords(ids: Set<String>, transform: (HistoryItem) -> HistoryItem) =
        withContext(Dispatchers.IO) {
            store.updateRecords(ids, transform)
            store.records.value.filter { it.id in ids }.forEach(locationAliases::rebuildHistory)
            LocationAliasBackfillWorker.enqueue(appContext)
        }
    fun getAllRecords() = store.getAllRecords()
    suspend fun deleteRecord(id: String) = withContext(Dispatchers.IO) {
        store.deleteRecord(id)
        locationAliases.pruneOrphans()
    }
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        store.clearAll()
        locationAliases.pruneOrphans()
    }
    suspend fun deleteRecapturedMusic(historyId: String, track: com.example.chatagent.capability.music.CapturedMedia? = null): Set<String> =
        withContext(Dispatchers.IO) {
            com.example.chatagent.platform.database.DatabaseIo.run {
                val deleted = media.deleteRecapturedMusic(historyId, track)
                store.refresh()
                deleted
            }
        }
    suspend fun importRecords(records: List<HistoryItem>, overwrite: Boolean) =
        withContext(Dispatchers.IO) {
            store.importRecords(records, overwrite)
            locationAliases.rebuildAll(store.records.value)
            LocationAliasBackfillWorker.enqueue(appContext)
        }
    fun refreshMissingWeather() = weather.refresh()
    fun getRecordsJsonString(): String {
        check(loadError.value == null) { "기록 원본을 읽지 못해 백업을 중단했습니다." }
        return codec.encode(records.value)
    }
    fun parseRecordsJson(jsonStr: String) = codec.decode(jsonStr)

    /** 구버전의 기본 좌표 seed만 제거하고, 영향받은 산책 기록의 대표 위치를 다시 계산한다. */
    private fun repairDetachedLegacyRouteSeeds() {
        // 경로를 조회한 뒤 사진·메모가 수정되거나 기록이 삭제될 수 있으므로 최신 행만 갱신한다.
        if (store.records.value.none { it.isWalkRecord &&
            LocationCaptureHelper.removeDetachedLegacyDefaultSeed(it.routePoints) != it.routePoints }) return
        val repaired = mutableListOf<HistoryItem>()
        store.mutate { current ->
            current.map { latest ->
                if (!latest.isWalkRecord) return@map latest
                val route = LocationCaptureHelper.removeDetachedLegacyDefaultSeed(latest.routePoints)
                if (route == latest.routePoints) return@map latest
                val removed = latest.routePoints.size - route.size
                val midpoint = if (latest.photoPath == null) LocationCaptureHelper.calculateRouteMidpoint(route) else null
                latest.copy(
                    routePoints = route,
                    routePointTimings = latest.routePointTimings.drop(removed),
                    latitude = midpoint?.latitude ?: latest.latitude,
                    longitude = midpoint?.longitude ?: latest.longitude
                ).also(repaired::add)
            }
        }
        if (repaired.isEmpty()) return
        Log.i(TAG, "Removed detached legacy route seed from ${repaired.size} walk record(s)")
        scope.launch {
            repaired.forEach { snapshot ->
                if (snapshot.photoPath != null) return@forEach
                val latitude = snapshot.latitude ?: return@forEach
                val longitude = snapshot.longitude ?: return@forEach
                val address = LocationCaptureHelper.getAddress(appContext, latitude, longitude)
                store.updateRecord(snapshot.id) { latest ->
                    if (
                        latest.latitude == latitude && latest.longitude == longitude &&
                        latest.photoPath == null && latest.locationAddress == snapshot.locationAddress &&
                        address.isNotBlank()
                    ) latest.copy(locationAddress = address) else latest
                }
            }
        }
    }
    companion object {
        private const val TAG = "HistoryRepository"

        @Volatile
        private var INSTANCE: HistoryRepository? = null

        fun getInstance(context: Context): HistoryRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: HistoryRepository(context).also { INSTANCE = it }
            }
        }
    }
}
