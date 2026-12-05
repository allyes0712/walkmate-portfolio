package com.example.chatagent.feature.walking

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.walking.presentation.RouteMemoBottomSheet
import com.example.chatagent.feature.walking.presentation.RouteMemoEditorTarget
import com.example.chatagent.feature.walking.presentation.RouteCoordinateAddButton
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RouteMemoDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectingCoordinateShowsAddButtonAndOnlyAddOpensEditor() {
        var selection by mutableStateOf<RouteMemoEditorTarget?>(null)
        var editor by mutableStateOf<RouteMemoEditorTarget?>(null)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    RouteCoordinateAddButton(selection) { editor = it }
                }
                editor?.let { RouteMemoBottomSheet(it, false, { editor = null }, {}, {}) }
            }
        }
        compose.onNodeWithContentDescription("선택한 경로 좌표에 메모 추가").assertDoesNotExist()
        compose.runOnIdle { selection = RouteMemoEditorTarget("walk", LatLng(37.5, 127.0)) }
        compose.onNodeWithContentDescription("선택한 경로 좌표에 메모 추가").assertIsDisplayed()
        compose.onNodeWithText("발자국 위치 메모").assertDoesNotExist()
        // Another line tap replaces the coordinate before adding a memo.
        compose.runOnIdle { selection = RouteMemoEditorTarget("walk", LatLng(37.6, 127.1)) }
        compose.onNodeWithContentDescription("선택한 경로 좌표에 메모 추가").performClick()
        compose.onNodeWithText("발자국 위치 메모").assertIsDisplayed()
        compose.onNodeWithText("37.600000, 127.100000").assertIsDisplayed()
        compose.onNodeWithText("취소").performClick()
        compose.runOnIdle { selection = null }
        compose.onNodeWithContentDescription("선택한 경로 좌표에 메모 추가").assertDoesNotExist()
    }

    @Test fun emptyMemoCannotBeSavedAndNaturalLanguageIsTrimmed() {
        var saved: String? = null
        val target = RouteMemoEditorTarget("walk", LatLng(37.5, 127.0))
        compose.setContent {
            MaterialTheme {
                RouteMemoBottomSheet(target, false, {}, { saved = it }, {})
            }
        }
        compose.onNodeWithText("37.500000, 127.000000").assertIsDisplayed()
        compose.onNodeWithText("저장").assertIsNotEnabled()
        compose.onNodeWithText("이 위치에 대한 메모").performTextInput("  벤치가 있고 그늘이 많아요.  ")
        compose.onNodeWithText("저장").performClick()
        compose.runOnIdle { assertEquals("벤치가 있고 그늘이 많아요.", saved) }
    }

    @Test fun existingMemoCanBeEditedOrDeletedFromItsMarkerDialog() {
        var saved: String? = null
        var deleted = false
        val memo = RouteMemo("footprint", 37.5, 127.0, "그늘이 많아요.", 1L)
        val target = RouteMemoEditorTarget("walk", LatLng(memo.latitude, memo.longitude), memo)
        compose.setContent {
            MaterialTheme {
                RouteMemoBottomSheet(target, false, {}, { saved = it }, { deleted = true })
            }
        }
        compose.onNodeWithText("그늘이 많아요.").assertIsDisplayed()
        compose.onNodeWithText("이 위치에 대한 메모").performTextReplacement("벤치도 있어요.")
        compose.onNodeWithText("저장").performClick()
        compose.runOnIdle { assertEquals("벤치도 있어요.", saved) }
        compose.onNodeWithText("삭제").performClick()
        compose.runOnIdle { assertTrue(deleted) }
    }
}
