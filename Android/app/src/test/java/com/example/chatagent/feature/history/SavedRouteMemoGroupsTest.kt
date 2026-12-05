package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.*
import com.example.chatagent.feature.history.domain.stay.*
import com.example.chatagent.feature.history.presentation.map.engine.routeMemosToGeoJson
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import org.junit.Assert.*
import org.junit.Test

class SavedRouteMemoGroupsTest {
    private fun entry(recordId: String, metersNorth: Double, text: String = "벤치에서 쉬었어요", createdAt: Long = 1) =
        SavedRouteMemo(recordId, RouteMemo(id = "$recordId-memo", latitude = 37.0 + metersNorth / 111195.0,
            longitude = 127.0, text = text, createdAt = createdAt))

    @Test fun savedCopiesFromMultipleRecordsBecomeOneDarkFootprint() {
        val first = entry("a", 0.0)
        val second = entry("b", 30.0)
        val routes = listOf(first, second).map { SelectedHistoryRoute(it.recordId, emptyList(), 0, listOf(it.memo)) }
        val features = routeMemosToGeoJson(routes).features().orEmpty()
        assertEquals(1, features.size)
        assertEquals(2, features.single().getNumberProperty("memoCount").toInt())
        assertEquals("a", features.single().getStringProperty("recordId"))
        assertEquals(first.memo.id, features.single().getStringProperty("memoId"))
    }

    @Test fun fixedAnchorPreventsChainingAndDoesNotDiscardDifferentTexts() {
        val first = entry("a", 0.0)
        val second = entry("b", 40.0, "다른 메모", 2)
        val third = entry("c", 80.0, createdAt = 3)
        val groups = SavedRouteMemoGroups.group(listOf(third, second, first))
        assertEquals(2, groups.size)
        assertEquals(listOf(first, second), groups.first().entries)
        assertEquals(first.position, groups.first().position)
        assertEquals(listOf(third), groups.last().entries)
    }

    @Test fun sharedMemoEditPreservesIdsCoordinatesAndOtherNotes() {
        val first = entry("a", 0.0)
        val second = entry("b", 30.0)
        val unrelated = RouteMemo(latitude = 37.2, longitude = 127.2, text = "그대로 유지")
        val targets = listOf(first, second)
        val updated = listOf(first, second).map { entry ->
            SavedRouteMemoGroups.updateText(HistoryItem(id = entry.recordId,
                note = "일반 메모", routeMemos = listOf(entry.memo, unrelated)), targets, "함께 수정")
        }
        updated.forEachIndexed { index, record ->
            assertEquals(targets[index].memo.copy(text = "함께 수정"), record.routeMemos.first())
            assertEquals(unrelated, record.routeMemos.last())
            assertEquals("일반 메모", record.note)
            assertEquals(listOf(unrelated), SavedRouteMemoGroups.delete(record, targets).routeMemos)
        }
    }

    @Test fun deletedSharedMemoCannotBeRecreatedByEdit() {
        val target = entry("a", 0.0)
        assertTrue(runCatching {
            SavedRouteMemoGroups.updateText(HistoryItem(id = "a"), listOf(target), "수정")
        }.isFailure)
    }
}
