package com.example.chatagent.capability.garden

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.chatagent.capability.garden.presentation.GardenSceneSurface
import com.example.chatagent.capability.garden.presentation.rememberGardenScene
import com.example.chatagent.capability.garden.scene.GardenSignpostAction
import com.example.chatagent.designsystem.theme.AppFonts
import com.example.chatagent.designsystem.theme.rememberAppTypeface
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.toVisualState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Exercises the scene used by the retained home surface, including font and field updates. */
class GardenSignpostInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private var originalFont = ""

    @Before fun initialize() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".refactor"))
        AppFonts.initialize(app)
        originalFont = AppFonts.selected.value
        assertTrue(AppFonts.select(app, "dunggeunmo.ttf"))
        compose.runOnUiThread {
            com.google.android.filament.Filament.init()
            com.google.android.filament.gltfio.Gltfio.init()
        }
    }

    @After fun restoreFont() {
        AppFonts.select(ApplicationProvider.getApplicationContext<Application>(), originalFont)
    }

    @Test fun signpostPickingSurvivesThemeFontAndFieldReset() {
        var field by mutableStateOf(GardenField())
        var anchors by mutableStateOf<List<Offset>?>(null)
        var walks = 0
        var games = 0
        compose.setContent {
            MaterialTheme {
                val state = remember(field) { field.toVisualState() }
                val scene = rememberGardenScene(state, "rabbit", showSignpost = true)
                val density = LocalDensity.current
                val typeface = rememberAppTypeface()
                SideEffect {
                    scene.setSignpostTypeface(typeface)
                    scene.setSignpostScreenLayout(with(density) { 80.dp.toPx() },
                        with(density) { 160.dp.toPx() }, with(density) { 44.dp.toPx() })
                }
                GardenSceneSurface(scene, Modifier.fillMaxSize().testTag("signpostScene"),
                    hitTest = scene::isSignpostAtScreen,
                    onPickedEntity = {
                        when (scene.signpostActionForEntity(it)) {
                            GardenSignpostAction.WALK -> walks++
                            GardenSignpostAction.GAME -> games++
                            null -> Unit
                        }
                    },
                    onFrame = {
                        anchors = scene.signpostActionScreenPositions()?.let {
                            listOf(Offset(it[0], it[1]), Offset(it[2], it[3]))
                        }
                    })
            }
        }
        compose.waitUntil(20_000) { anchors != null }
        val initial = anchors!!
        repeat(4) { step ->
            when (step) {
                1 -> compose.runOnIdle {
                    assertTrue(AppFonts.select(ApplicationProvider.getApplicationContext<Application>(), "gowun_batang_regular.ttf"))
                }
                2 -> compose.runOnIdle {
                    field = field.place(0, GardenDecoration("Birdhouse"), FieldPosition(-120f, -300f))
                }
                3 -> compose.runOnIdle { field = GardenField() }
            }
            compose.waitForIdle()
            compose.onNodeWithTag("signpostScene").performTouchInput { click(anchors!![0]) }
            compose.waitUntil(5_000) { walks == step + 1 }
            compose.onNodeWithTag("signpostScene").performTouchInput { click(anchors!![1]) }
            compose.waitUntil(5_000) { games == step + 1 }
            compose.runOnIdle { assertEquals(initial, anchors) }
        }
        compose.onNodeWithTag("signpostScene").performTouchInput { click(Offset(10f, 10f)) }
        compose.runOnIdle { assertEquals(4, walks); assertEquals(4, games) }
    }
}
