package com.example.chatagent.capability.garden

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.chatagent.capability.garden.presentation.GardenView
import com.example.chatagent.feature.game.domain.GardenField
import com.example.chatagent.feature.game.presentation.toVisualState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class GardenViewInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val head = AtomicReference<Offset?>(null)

    @Before fun initializeRenderer() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".refactor"))
        compose.runOnUiThread {
            com.google.android.filament.Filament.init()
            com.google.android.filament.gltfio.Gltfio.init()
        }
    }

    private fun awaitHead(): Offset {
        compose.waitUntil(10_000) { head.get()?.let { it.x > 1f && it.y > 1f } == true }
        return head.get()!!
    }

    @Test fun backgroundIgnoresTapDragAndPinchWhileOverlayAcceptsText() {
        var input by mutableStateOf("")
        val visualState = GardenField().toVisualState()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    GardenView(visualState, "rabbit", Modifier.fillMaxSize().testTag("garden"),
                        onCharacterHeadPositionChanged = head::set)
                    TextField(input, { input = it },
                        Modifier.align(Alignment.TopCenter).testTag("input"))
                }
            }
        }
        val before = awaitHead()
        compose.onNodeWithTag("garden").performTouchInput {
            click(before)
            swipe(Offset(width * .2f, height * .6f), Offset(width * .8f, height * .7f), 400)
            pinch(Offset(width * .4f, height * .6f), Offset(width * .6f, height * .6f),
                Offset(width * .2f, height * .6f), Offset(width * .8f, height * .6f), 400)
        }
        compose.waitForIdle()
        val after = awaitHead()
        assertEquals(before.x, after.x, 1f)
        assertEquals(before.y, after.y, 1f)
        compose.onNodeWithTag("input").performTextInput("정원 배경 위에서 대화")
        compose.onNodeWithTag("input").assertTextContains("정원 배경 위에서 대화")
    }

    @Test fun rendererCanRemountAndChangeCharacter() {
        var mounted by mutableStateOf(true)
        var character by mutableStateOf("rabbit")
        val visualState = GardenField().toVisualState()
        compose.setContent {
            if (mounted) GardenView(visualState, character, Modifier.fillMaxSize(),
                onCharacterHeadPositionChanged = head::set)
        }
        awaitHead()
        compose.runOnIdle { mounted = false }
        compose.waitForIdle()
        compose.runOnIdle { head.set(null); mounted = true }
        awaitHead()
        compose.runOnIdle { head.set(null); character = "guinea" }
        val next = awaitHead()
        assertTrue(next.x.isFinite() && next.y.isFinite())
    }
}
