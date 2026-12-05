package com.example.chatagent.feature.walking.data

import android.content.Context
import android.util.Log
import androidx.work.*
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.representativeTrack
import com.example.chatagent.capability.music.metadata.ItunesMetadataEnricher
import com.example.chatagent.platform.location.LocationCaptureHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Optional metadata is retriable and never delays committing the user's route/photo/memo. */
class WalkEnrichmentWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val id = inputData.getString("id") ?: return@withContext Result.failure()
            val repository = HistoryRepository.getInstance(applicationContext)
            val record = repository.getAllRecords().firstOrNull { it.id == id } ?: return@withContext Result.success()
            val addressOnly = inputData.getBoolean(ADDRESS_ONLY, false)
            if (addressOnly && !WalkRecordAddress.needsRepair(record)) return@withContext Result.success()
            val position = WalkRecordAddress.position(record)
            val address = position?.let {
                LocationCaptureHelper.getAddressOrNull(applicationContext, it.latitude, it.longitude)
            }
            if (addressOnly) {
                if (position == null) return@withContext Result.success() // Retry when valid geometry is later saved.
                if (address == null) {
                    Log.w(TAG, "Address lookup unavailable for $id; attempt=$runAttemptCount")
                    return@withContext if (runAttemptCount < 5) Result.retry() else Result.failure()
                }
                repository.updateRecord(id) { latest ->
                    WalkRecordAddress.applyResolved(record, latest, position, address)
                }
                val remaining = repository.getAllRecords().firstOrNull { it.id == id }
                if (remaining != null && WalkRecordAddress.needsRepair(remaining) &&
                    WalkRecordAddress.position(remaining) != null) {
                    // A route/photo changed during lookup. KEEP may have coalesced its enqueue;
                    // this retry reads the new geometry instead of losing the requested repair.
                    return@withContext if (runAttemptCount < 5) Result.retry() else Result.failure()
                }
                Log.i(TAG, "Address repair finished for $id")
                return@withContext Result.success()
            }
            val playlist = record.playlist.map { ItunesMetadataEnricher.enrichOrFallback(it) }
            val media = playlist.representativeTrack()
            repository.updateRecord(id) { latest ->
                WalkRecordAddress.applyResolved(record, latest, position, address).copy(
                    playlist = if (latest.playlist == record.playlist) playlist else latest.playlist,
                    mediaTitle = if (latest.playlist == record.playlist) media?.title ?: latest.mediaTitle else latest.mediaTitle,
                    mediaArtist = if (latest.playlist == record.playlist) media?.artist ?: latest.mediaArtist else latest.mediaArtist,
                    mediaAppName = if (latest.playlist == record.playlist) media?.appName ?: latest.mediaAppName else latest.mediaAppName
                )
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "Walk enrichment failed; attempt=$runAttemptCount", failure)
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "WalkEnrichmentWorker"
        private const val ADDRESS_ONLY = "addressOnly"

        /** Reuses the completion worker without touching media, steps, timestamps or route points. */
        suspend fun enqueueAddressRepair(context: Context, record: HistoryItem) = withContext(Dispatchers.IO) {
            if (!WalkRecordAddress.needsRepair(record) || WalkRecordAddress.position(record) == null) return@withContext
            val request = OneTimeWorkRequestBuilder<WalkEnrichmentWorker>()
                .setInputData(workDataOf("id" to record.id, ADDRESS_ONLY to true))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork("walk-address-repair-${record.id}", ExistingWorkPolicy.KEEP, request)
                .result.get()
            Unit
        }

        suspend fun enqueue(context: Context, id: String) = withContext(Dispatchers.IO) {
            val request = OneTimeWorkRequestBuilder<WalkEnrichmentWorker>()
                .setInputData(workDataOf("id" to id))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("walk-enrichment-$id", ExistingWorkPolicy.KEEP, request)
                .result.get()
            Unit
        }
    }
}
