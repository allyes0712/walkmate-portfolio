package com.example.chatagent.feature.history.data.alias

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.chatagent.feature.history.data.db.LocationAliasEntity
import com.example.chatagent.feature.history.data.db.LocationCellAliasEntity
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.location.LocationAliasGeocoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Incrementally geocodes new route cells; existing DONE cells are a persistent shared cache. */
class LocationAliasBackfillWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val database = AppDatabase.getInstance(applicationContext)
            val dao = database.locationAliasDao()
            var processed = 0
            while (processed < MAX_CELLS_PER_RUN) {
                val batch = dao.pendingCells(minOf(BATCH_SIZE, MAX_CELLS_PER_RUN - processed))
                if (batch.isEmpty()) break
                batch.forEach { cell ->
                    try {
                        val resolved = LocationAliasGeocoder.resolve(
                            applicationContext, cell.latitude, cell.longitude, MAX_GEOCODER_RESULTS
                        )
                        if (resolved.isEmpty()) {
                            dao.markFailed(cell.cellId, "Geocoder returned no address")
                        } else {
                            database.runInTransaction {
                                val aliases = resolved.map { alias ->
                                    val aliasId = LocationAliasNormalizer.stableId(alias.type, alias.normalizedText)
                                    LocationAliasEntity(
                                        aliasId, alias.text, alias.normalizedText, alias.type, "ANDROID_GEOCODER"
                                    )
                                }
                                dao.insertAliases(aliases)
                                dao.insertCellAliases(resolved.map { alias ->
                                    LocationCellAliasEntity(
                                        cell.cellId,
                                        LocationAliasNormalizer.stableId(alias.type, alias.normalizedText),
                                        alias.rank,
                                        "ANDROID_GEOCODER"
                                    )
                                })
                                dao.markDone(cell.cellId, System.currentTimeMillis())
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        dao.markFailed(cell.cellId, failure.message ?: failure.javaClass.simpleName)
                    }
                }
                processed += batch.size
            }
            if (dao.pendingCells(1).isNotEmpty()) Result.retry() else Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK = "location-alias-backfill"
        private const val BATCH_SIZE = 20
        private const val MAX_CELLS_PER_RUN = 500
        private const val MAX_GEOCODER_RESULTS = 5

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<LocationAliasBackfillWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.KEEP, request)
        }
    }
}
