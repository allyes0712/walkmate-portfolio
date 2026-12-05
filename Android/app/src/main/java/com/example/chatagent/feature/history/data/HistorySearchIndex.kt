package com.example.chatagent.feature.history.data

import android.content.Context
import com.example.chatagent.feature.history.data.db.HistorySearchDatabase
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * HistoryItem의 검색 필드만 Room에 색인한다.
 * 후보 필터링은 이 인덱스의 SQL에서 수행하고, 원본 HistoryItem은 ID로 context에 복원한다.
 */
class HistorySearchIndex(context: Context) {
    private val database = HistorySearchDatabase.getInstance(context)
    private val dao = database.historySearchDao()
    private var indexedRecords: List<HistoryItem>? = null
    private val syncMutex = Mutex()
    @Volatile private var dirty = true

    fun markDirty() {
        dirty = true
    }

    suspend fun findTimestampCandidateIds(
        startTimestamp: Long,
        endTimestamp: Long,
        records: List<HistoryItem>,
        hourStart: Int = -1,
        hourEnd: Int = -1,
        minuteStart: Int = -1,
        minuteEnd: Int = -1,
        weekdays: Set<Int> = emptySet(),
        daysOfMonth: Set<Int> = emptySet(),
        limit: Int = 500
    ): List<String> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val weekdayMask = if (weekdays.isEmpty()) "" else {
                weekdays.sorted().joinToString(separator = ",", prefix = ",", postfix = ",")
            }
            val monthDayMask = if (daysOfMonth.isEmpty()) "" else {
                daysOfMonth.sorted().joinToString(separator = ",", prefix = ",", postfix = ",")
            }
            dao.findTimestampCandidateIds(startTimestamp, endTimestamp, hourStart, hourEnd, minuteStart, minuteEnd, weekdayMask, monthDayMask, limit)
        }
    }

}
