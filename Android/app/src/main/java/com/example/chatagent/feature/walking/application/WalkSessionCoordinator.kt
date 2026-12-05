package com.example.chatagent.feature.walking.application

import android.content.Context
import android.util.Log
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.data.WalkEnrichmentWorker
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.data.toHistoryRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 산책 종료와 기본 기록 저장, 후속 보강 작업의 실행 순서를 조율한다. */
object WalkSessionCoordinator {
    // 홈과 전역 오버레이가 공유하는 프로세스 수명의 잠금이다.
    // 동일 세션의 종료·저장을 직렬화하며 withLock이 작업 종료 시 잠금을 해제한다.
    private val finishMutex = Mutex()

    suspend fun finishAndSaveWalk(
        context: Context,
        historyRepo: HistoryRepository,
        walkTracker: WalkTracker
    ): HistoryItem? {
        val requestedSessionId = walkTracker.activeSessionId() ?: return null
        return finishMutex.withLock {
            val finishedAtMillis = walkTracker.state.value.lastCheckpointAtMillis ?: System.currentTimeMillis()
            val finalState = walkTracker.finishDurably(requestedSessionId) { snapshot ->
                val basic = requireNotNull(snapshot.toHistoryRecord(finishedAtMillis, "산책 기록"))
                if (historyRepo.getAllRecords().any { it.id == basic.id }) historyRepo.updateRecord(basic)
                else historyRepo.addRecord(basic)
            } ?: return@withLock null
            val recordId = requireNotNull(finalState.recordId)
            // 저장과 세션 종료가 끝난 뒤 후처리를 예약한다. 예약 실패로 완료한 산책을 다시 열지 않는다.
            withContext(NonCancellable) {
                try {
                    WalkEnrichmentWorker.enqueue(context, recordId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w("WalkSessionCoordinator", "Could not schedule enrichment for $recordId", failure)
                }
            }
            historyRepo.getAllRecords().firstOrNull { it.id == recordId }
        }
    }
}
