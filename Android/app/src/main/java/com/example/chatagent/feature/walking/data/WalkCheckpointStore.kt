package com.example.chatagent.feature.walking.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.domain.WalkState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One crash-safe, process-local snapshot. It is never shown as a completed History record. */
internal class WalkCheckpointStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "active_walk_checkpoint.json"))
    private val codec = HistoryJsonCodec()
    private val mutex = Mutex()
    private val completedIds = mutableSetOf<String>()
    private var lastSavedAt = 0L

    suspend fun save(state: WalkState) = withContext(Dispatchers.IO) {
        val record = state.toHistoryRecord() ?: return@withContext
        val bytes = JSONObject().apply {
            put("version", 2)
            put("startedAtMillis", state.startedAtMillis)
            put("record", JSONArray(codec.encode(listOf(record))))
        }.toString().toByteArray(Charsets.UTF_8)
        mutex.withLock {
            if (record.id in completedIds || record.timestamp < lastSavedAt) return@withLock
            val output = file.startWrite()
            try {
                output.write(bytes)
                file.finishWrite(output)
                lastSavedAt = record.timestamp
            } catch (error: Throwable) {
                file.failWrite(output)
                throw error
            }
        }
    }

    suspend fun clear(recordId: String?) = withContext(Dispatchers.IO) {
        mutex.withLock {
            recordId?.let(completedIds::add)
            val savedId = runCatching { readSnapshot()?.first?.id }.getOrNull()
            if (savedId == recordId) file.delete()
        }
    }

    /** Returns an unfinished walk without deleting its crash-safe snapshot. */
    suspend fun recoverIfNeeded(repository: HistoryRepository): WalkState? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) {
                    return@withLock null
                }
                try {
                    val (record, startedAtMillis) = readSnapshot() ?: return@withLock null
                    if (!record.isWalkRecord) return@withLock null
                    if (repository.getAllRecords().any { it.id == record.id }) {
                        // A previous finish committed History but died before clearing the file.
                        file.delete()
                        return@withLock null
                    }
                    record.toRecoveredWalkState(startedAtMillis)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e("WalkCheckpointStore", "Could not recover walk checkpoint", error)
                    null
                }
            }
        }

    private fun readSnapshot(): Pair<HistoryItem, Long>? {
        val raw = file.openRead().bufferedReader().use { it.readText() }
        val root = if (raw.trimStart().startsWith("[")) null else JSONObject(raw)
        val records = root?.getJSONArray("record") ?: JSONArray(raw)
        val record = codec.decode(records.toString()).singleOrNull() ?: return null
        val fallbackStart = (record.timestamp - record.walkDurationSeconds * 1000L).coerceAtLeast(1L)
        val startedAtMillis = root?.optLong("startedAtMillis", fallbackStart)
            ?.takeIf { it in 1L..record.timestamp } ?: fallbackStart
        return record to startedAtMillis
    }
}
