package com.example.chatagent.app.navigation

import android.app.Application
import com.example.chatagent.feature.history.data.HistoryRepository
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.chatagent.feature.game.application.GardenProgressStore
import com.example.chatagent.feature.game.application.GardenSession
import com.example.chatagent.feature.game.domain.GardenProgress
import com.example.chatagent.feature.home.presentation.GardenHomeBinding
import com.example.chatagent.feature.home.presentation.HomeScreen
import com.example.chatagent.feature.game.presentation.MergeGardenScreen
import com.example.chatagent.feature.game.presentation.MergeGardenViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class GardenTabHostInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val models = ViewModelStore()
    private lateinit var model: MergeGardenViewModel
    private lateinit var binding: GardenHomeBinding
    private lateinit var root: View

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".refactor"))
        compose.runOnUiThread {
            com.google.android.filament.Filament.init()
            com.google.android.filament.gltfio.Gltfio.init()
            val store = object : GardenProgressStore {
                var progress = GardenProgress()
                override fun load() = progress
                override fun save(progress: GardenProgress) { this.progress = progress }
            }
            model = MergeGardenViewModel(app, GardenSession(store))
            models.put("garden", model)
        }
    }

    @After fun tearDown() { compose.runOnUiThread { models.clear() } }

    private fun textures(view: View): List<TextureView> = buildList {
        if (view is TextureView) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(textures(view.getChildAt(index)))
    }

    private fun tapGameArrow() {
        // 실제 입력처럼 장면이 투영한 좌표를 공유 표면에 보내 Filament가 선택한 엔티티를 검증한다.
        val point = compose.runOnIdle {
            requireNotNull(binding.signpostCenters).game.also {
                assertTrue("Projected game arrow outside the signpost at $it", binding.scene.isSignpostAtScreen(it.x, it.y))
            }
        }
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(point) }
    }

    @Test fun tabsKeepOneSurfaceAndHomePickingReturnsAfterPassiveChat() {
        var tab by mutableStateOf(AppScreen.HOME)
        var walking by mutableStateOf(false)
        var games = 0
        val history = HistoryRepository.getInstance(ApplicationProvider.getApplicationContext())
        compose.setContent {
            root = LocalView.current.rootView
            MaterialTheme {
                GardenTabHost(model, "rabbit", tab == AppScreen.HOME && !walking, tab == AppScreen.CHAT,
                    responsePreparing = false, bottomNavigationPadding = 80.dp,
                    onStartWalk = {}, onPlayGame = { games++ }, modifier = Modifier.fillMaxSize()) { shared ->
                    SideEffect { binding = shared }
                    when (tab) {
                        AppScreen.HOME -> if (walking) {
                            // Exercise the host's walk visibility transition without GPS/map services.
                            Box(Modifier.fillMaxSize().testTag("walkOverlay"))
                        } else HomeScreen(bottomNavigationPadding = 80.dp, historyRepository = history,
                            viewModel = model, gardenBinding = shared)
                        AppScreen.GAME -> MergeGardenScreen(viewModel = model, onReturnHome = {
                            model.closeGame()
                            tab = AppScreen.HOME
                        })
                        AppScreen.CHAT -> Box(Modifier.fillMaxSize().testTag("chatOverlay"))
                        else -> Text("다른 탭")
                    }
                }
            }
        }
        compose.waitUntil(10_000) { ::binding.isInitialized && binding.signpostCenters != null }
        lateinit var texture: TextureView
        val firstBinding = binding
        compose.runOnIdle { texture = textures(root).single() }
        tapGameArrow()
        compose.waitUntil(5_000) { games == 1 }
        compose.onNodeWithTag("cameraToggle").performClick()
        val homeCamera = model.camera

        repeat(2) {
            compose.runOnIdle { tab = AppScreen.CHAT }
            compose.waitUntil(5_000) { binding.signpostCenters == null }
            compose.onNodeWithTag("cameraToggle").assertDoesNotExist()
            compose.onNodeWithTag("chatOverlay").performTouchInput { swipeLeft(); click() }
            compose.runOnIdle {
                assertSame(firstBinding, binding)
                assertSame(texture, textures(root).single())
                assertEquals(homeCamera, model.camera)
                assertFalse(binding.scene.isSignpostAtScreen(0f, 0f))
                tab = AppScreen.HISTORY
            }
            compose.waitForIdle()
            compose.runOnIdle {
                assertSame(texture, textures(root).single())
                tab = AppScreen.HOME
            }
            compose.waitUntil(5_000) { binding.signpostCenters != null }
            compose.runOnIdle { assertSame(texture, textures(root).single()) }
        }
        tapGameArrow()
        compose.waitUntil(5_000) { games == 2 }
        compose.onNodeWithTag("cameraToggle").performClick()
        compose.runOnIdle {
            assertNotEquals(homeCamera, model.camera)
            model.openGame()
            tab = AppScreen.GAME
        }
        compose.onNodeWithTag("mergeBoard").assertIsDisplayed()
        compose.onNodeWithTag("cameraToggle").assertDoesNotExist()
        compose.runOnIdle { assertSame(texture, textures(root).single()) }
        compose.onNodeWithContentDescription("홈으로 돌아가기").performClick()
        compose.onNodeWithTag("cameraToggle").assertIsDisplayed()
        compose.onNodeWithTag("mergeBoard").assertDoesNotExist()
        compose.runOnIdle { assertSame(texture, textures(root).single()) }

        val cameraBeforeWalk = model.camera
        compose.runOnIdle { walking = true }
        compose.onNodeWithTag("walkOverlay").assertIsDisplayed()
        compose.onNodeWithTag("cameraToggle").assertDoesNotExist()
        compose.runOnIdle {
            assertSame(firstBinding, binding)
            assertSame(texture, textures(root).single())
            assertFalse(binding.scene.isSignpostAtScreen(0f, 0f))
            tab = AppScreen.CHAT
        }
        compose.onNodeWithTag("chatOverlay").assertIsDisplayed()
        compose.runOnIdle {
            assertSame(texture, textures(root).single())
            tab = AppScreen.HOME
        }
        compose.onNodeWithTag("walkOverlay").assertIsDisplayed()
        compose.runOnIdle { walking = false }
        compose.waitUntil(5_000) { binding.signpostCenters != null }
        compose.onNodeWithTag("cameraToggle").assertIsDisplayed()
        tapGameArrow()
        compose.waitUntil(5_000) { games == 3 }
        compose.runOnIdle {
            assertSame(firstBinding, binding)
            assertSame(texture, textures(root).single())
            assertEquals(cameraBeforeWalk, model.camera)
        }
    }
}
