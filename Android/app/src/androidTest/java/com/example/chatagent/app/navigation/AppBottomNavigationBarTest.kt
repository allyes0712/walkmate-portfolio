package com.example.chatagent.app.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AppBottomNavigationBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun restoredTabsHaveFiveDestinationsInTheirOriginalOrder() {
        compose.setContent { MaterialTheme { AppBottomNavigationBar(AppScreen.HOME, {}) } }
        val labels = listOf("Map", "History", "Home", "Chat", "Setting")
        val centers = labels.map { label ->
            compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.x
        }
        assertTrue(centers.zipWithNext().all { (left, right) -> left < right })
        compose.onAllNodes(hasClickAction()).assertCountEquals(5)
        compose.onNodeWithText("Game").assertDoesNotExist()
        compose.onNodeWithText("Home").assertIsSelected()
    }

    @Test fun gameKeepsHomeSelectedAndHomeClickReturnsToTheHomeDestination() {
        val screen = mutableStateOf(AppScreen.GAME)
        compose.setContent { MaterialTheme { AppBottomNavigationBar(screen.value, { screen.value = it }) } }
        compose.onNodeWithText("Home").assertIsSelected().performClick()
        compose.runOnIdle { assertEquals(AppScreen.HOME, screen.value) }
        compose.onNodeWithText("Home").assertIsSelected()
    }

    @Test fun statusKeepsSettingsSelectedAndOtherTabsRemainNavigable() {
        val screen = mutableStateOf(AppScreen.STATUS)
        compose.setContent { MaterialTheme { AppBottomNavigationBar(screen.value, { screen.value = it }) } }
        compose.onNodeWithText("Setting").assertIsSelected()
        compose.onNodeWithText("History").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(AppScreen.HISTORY, screen.value) }
    }
}
