package com.example.chatagent.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.chatagent.feature.chat.presentation.ChatRouteMapPreview
import com.example.chatagent.feature.chat.presentation.WalkingCourseComparisonDialog
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WalkingCourseComparisonUiTest {
    @get:Rule val compose = createComposeRule()

    private fun walk(id: String, meters: Int): HistoryItem {
        val start = 1_700_000_000_000L
        val points = (0..meters step 20).map { LatLng(37.0 + it / 111_195.0, 127.0) }
        return HistoryItem(id = id, timestamp = start, isWalkRecord = true, routePoints = points,
            routePointTimings = points.indices.map { RoutePointTiming(start + it * 12_000L, it * 12_000L) })
    }

    @Test fun cardOpensComparisonAndUpdatesWhenDirectionOrAvailableRecordsChange() {
        val base = walk("base", 400)
        var records by mutableStateOf(listOf(base, walk("longer", 600), walk("shorter", 260)))
        var comparison by mutableStateOf<String?>(null)
        var openedHistory: String? = null
        compose.setContent {
            MaterialTheme {
                Column {
                    ChatRouteMapPreview(base) { comparison = it }
                    comparison?.let { id ->
                        WalkingCourseComparisonDialog(id, records, onOpenHistory = { openedHistory = it }) { comparison = null }
                    }
                }
            }
        }
        compose.onNodeWithText("이 길과 비슷한 다른 길").performClick()
        fun awaitText(text: String) {
            compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        awaitText("거리 +200m")
        compose.onNodeWithText("조금 더 짧게").performClick()
        awaitText("거리 -140m")
        compose.onNodeWithContentDescription("기준 걷기 구간과 추천 구간 비교 지도").assertExists()
        compose.onNodeWithText("추천 구간의 원본 기록으로 새 대화").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("shorter", openedHistory) }
        // 비교 중 기록을 삭제해도 사라진 경로의 좌표나 수치를 계속 표시하지 않는다.
        compose.runOnIdle { records = listOf(base) }
        awaitText("다른 길이 아직 없어요")
        compose.onNodeWithContentDescription("기준 걷기 구간과 추천 구간 비교 지도").assertDoesNotExist()
        compose.runOnIdle { records = emptyList() }
        awaitText("기준 산책 기록을 찾을 수 없어요")
        compose.onNodeWithText("닫기").performClick()
        compose.onNodeWithText("비슷한 걷기 구간").assertDoesNotExist()
    }
}
