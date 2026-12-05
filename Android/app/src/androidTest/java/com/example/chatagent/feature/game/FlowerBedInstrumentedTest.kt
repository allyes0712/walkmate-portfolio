package com.example.chatagent.feature.game

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.ViewModelStore
import com.example.chatagent.feature.game.application.*
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.MergeGardenScreen
import com.example.chatagent.feature.game.presentation.MergeGardenViewModel
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

class FlowerBedInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val models = ViewModelStore()
    @Before fun initializeNativeLibraries() {
        compose.runOnUiThread {
            com.google.android.filament.Filament.init()
            com.google.android.filament.gltfio.Gltfio.init()
        }
    }
    @After fun clearModels() { compose.runOnUiThread { models.clear() } }
    private class MemoryStore(var progress: GardenProgress) : GardenProgressStore {
        override fun load() = progress
        override fun save(progress: GardenProgress) { this.progress = progress }
    }
    private fun show(garden: MergeGarden, onReturnHome: () -> Unit = {}): Pair<MergeGardenViewModel, MemoryStore> {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val store = MemoryStore(GardenProgress(garden = garden))
        val model = MergeGardenViewModel(application, GardenSession(store))
        models.put("flower-bed", model)
        compose.runOnUiThread { model.openGame() }
        compose.setContent { MaterialTheme { MergeGardenScreen(viewModel = model,
            onReturnHome = onReturnHome) } }
        return model to store
    }

    @Test fun gameTopButtonsOpenExistingHelpAndReturnHomeFromBothViews() {
        var returnsHome = 0
        show(MergeGarden(), onReturnHome = { returnsHome++ })
        compose.onNodeWithTag("gameMoreButton").performClick()
        compose.onNodeWithTag("gameHelpMenuItem").performClick()
        compose.onNodeWithText("정원 가꾸는 방법").assertIsDisplayed()
        compose.onNodeWithText("닫기").performClick()
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithTag("gameBackButton").performClick()
        compose.runOnIdle { assertEquals(1, returnsHome) }
    }

    @Test fun moreMenuSavesHapticSettingAcrossGameViews() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val preferences = application.getSharedPreferences("garden_game_preferences", Context.MODE_PRIVATE)
        preferences.edit().putBoolean("haptic_feedback_enabled", true).commit()
        try {
            show(MergeGarden())
            compose.onNodeWithTag("gameMoreButton").performClick()
            compose.onNodeWithTag("gameHapticsMenuItem").performClick()
            compose.runOnIdle { assertFalse(preferences.getBoolean("haptic_feedback_enabled", true)) }
            compose.onNodeWithTag("flowerBedShortcut").performClick()
            compose.onNodeWithTag("gameMoreButton").performClick()
            compose.onNodeWithTag("gameHapticsMenuItem").performClick()
            compose.runOnIdle { assertTrue(preferences.getBoolean("haptic_feedback_enabled", false)) }
        } finally {
            preferences.edit().remove("haptic_feedback_enabled").commit()
        }
    }

    @Test fun shortcutsReplaceDateAndFlowersMoveBetweenSharedWarehouseAndBed() {
        val plant = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val (model, store) = show(MergeGarden(warehouse = List(12) { if (it == 0) plant else null }))
        compose.onNodeWithTag("dateWeatherHeader").assertDoesNotExist()
        compose.onNodeWithTag("gameTab_FLOWER_BED").assertDoesNotExist()
        val headerId = compose.onNodeWithTag("gameHeader").fetchSemanticsNode().id
        val shortcutPosition = compose.onNodeWithTag("flowerBedShortcut").fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        assertEquals(headerId, compose.onNodeWithTag("gameHeader").fetchSemanticsNode().id)
        assertEquals(shortcutPosition, compose.onNodeWithTag("mergeShortcut").fetchSemanticsNode().boundsInRoot.center)
        compose.onNodeWithContentDescription("창고 펼치기").assertExists()
        compose.onNodeWithTag("warehouseToggle").performClick()
        compose.onNodeWithTag("flowerBedScreen").assertIsDisplayed()
        compose.onNodeWithContentDescription("창고 접기").assertExists()
        compose.onNodeWithTag("warehousePanel").assertIsDisplayed()
        val flowerWarehouseSlot = compose.onNodeWithTag("warehouseSlot0").fetchSemanticsNode().boundsInRoot
        assertEquals(flowerWarehouseSlot.width, flowerWarehouseSlot.height, 1f)
        assertTrue(compose.onNodeWithTag("warehousePanel").fetchSemanticsNode().boundsInRoot.bottom <=
            compose.onNodeWithTag("flowerBedCell0").fetchSemanticsNode().boundsInRoot.top)
        assertTrue(compose.onNodeWithTag("warehouseToggle").fetchSemanticsNode().boundsInRoot.bottom <=
            compose.onNodeWithTag("warehousePanel").fetchSemanticsNode().boundsInRoot.top)
        drag("warehouseSlot0", "flowerBedCell0")
        compose.onNodeWithTag("flowerBedCell0").performClick()
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(plant, model.garden.flowerBed.slots[0]!!.plant)
            assertEquals(model.garden, store.progress.garden)
        }
        compose.onNodeWithTag("storeFlowerBedPlant").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(plant, model.garden.warehouse[0])
            assertNull(model.garden.flowerBed.slots[0])
        }
        compose.onNodeWithTag("mergeShortcut").performClick()
        compose.onNodeWithTag("mergeBoard").assertIsDisplayed()
        // Taps outside the warehouse dismiss it; reopen it before comparing both layouts.
        compose.onNodeWithContentDescription("창고 펼치기").performClick()
        val mergeWarehouseSlot = compose.onNodeWithTag("warehouseSlot0").fetchSemanticsNode().boundsInRoot
        assertEquals(mergeWarehouseSlot.width, mergeWarehouseSlot.height, 1f)
        assertTrue(compose.onNodeWithTag("warehousePanel").fetchSemanticsNode().boundsInRoot.bottom <=
            compose.onNodeWithTag("mergeBoard").fetchSemanticsNode().boundsInRoot.top)
        assertEquals(headerId, compose.onNodeWithTag("gameHeader").fetchSemanticsNode().id)
        compose.onNodeWithTag("gameTab_MERGE").assertDoesNotExist()
        assertEquals(shortcutPosition, compose.onNodeWithTag("flowerBedShortcut").fetchSemanticsNode().boundsInRoot.center)
        compose.onNodeWithTag("dateWeatherHeader").assertDoesNotExist()
    }

    private fun drag(source: String, target: String, cancelGesture: Boolean = false,
        surfaceTag: String = "flowerBedDragSurface",
        holdBeforeDrag: Boolean = source.startsWith("flowerBedCell") && surfaceTag == "flowerBedDragSurface") {
        val surface = compose.onNodeWithTag(surfaceTag)
        val origin = surface.fetchSemanticsNode().boundsInRoot.topLeft
        val from = compose.onNodeWithTag(source).fetchSemanticsNode().boundsInRoot.center - origin
        val to = compose.onNodeWithTag(target).fetchSemanticsNode().boundsInRoot.center - origin
        surface.performTouchInput {
            down(from)
            if (holdBeforeDrag) advanceEventTime(650)
            moveTo((from + to) / 2f, delayMillis = 80)
            moveTo(to, delayMillis = 80)
            if (cancelGesture) cancel() else up()
        }
        compose.waitForIdle()
    }

    private fun hold(tag: String, surfaceTag: String = "flowerBedDragSurface") {
        val surface = compose.onNodeWithTag(surfaceTag)
        val point = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center -
            surface.fetchSemanticsNode().boundsInRoot.topLeft
        surface.performTouchInput { down(point); advanceEventTime(650); up() }
        compose.waitForIdle()
    }

    @Test fun flowerShortcutOpensBedAndAcceptsBoardFlowersOnlyWhenSpaceRemains() {
        val flower = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val original = MergeGarden(
            plots = List(MergeGarden.PLOT_COUNT) { if (it == 0) 3 else 0 },
            kinds = List(MergeGarden.PLOT_COUNT) { if (it == 0) MergeGarden.DAISY else 0 },
            colors = List(MergeGarden.PLOT_COUNT) { if (it == 0) flower.color else 0 })
        val (model, _) = show(original)
        drag("mergeCell0", "flowerBedShortcut", surfaceTag = "gardenDragSurface")
        compose.runOnIdle {
            assertNull(model.garden.plantAt(0))
            assertEquals(flower, model.garden.flowerBed.slots[0]?.plant)
        }
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithTag("flowerBedScreen").assertIsDisplayed()
    }

    @Test fun mergeOnlyShortTapsSelectAndHoldsNeverPlantOrLeaveSelection() {
        val plant = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val initial = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 50, energy = 20,
            warehouse = List(12) { if (it == 0) plant else null })
            .transfer(GardenLocation.Warehouse(0), GardenLocation.Board(0))
        val (model, _) = show(initial)
        compose.onNodeWithTag("mergeCell0").performClick()
        compose.runOnIdle { assertEquals(GardenLocation.Board(0), model.selection) }
        hold("mergeCell0", "gardenDragSurface")
        compose.runOnIdle { assertNull(model.selection); assertEquals(initial, model.garden) }
        compose.onNodeWithTag("mergeCell0").performClick()
        hold("mergeCell2", "gardenDragSurface")
        compose.runOnIdle { assertNull(model.selection); assertEquals(initial, model.garden) }
        drag("mergeCell0", "mergeCell1", surfaceTag = "gardenDragSurface")
        compose.runOnIdle { assertNull(model.selection); assertEquals(plant, model.garden.plantAt(1)) }
        compose.onNodeWithTag("mergeCell1").performClick()
        drag("mergeCell1", "mergeCell2", cancelGesture = true, surfaceTag = "gardenDragSurface")
        compose.runOnIdle { assertNull(model.selection); assertEquals(plant, model.garden.plantAt(1)) }
    }

    @Test fun flowerPotAndEmptyPotHoldsClearSelectionWithoutMovingPlants() {
        val plant = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val initial = MergeGarden(flowerBed = FlowerBed(List(FlowerBed.CAPACITY) {
            if (it == 0) FlowerBedPlant(plant, System.currentTimeMillis()) else null
        }))
        val (model, _) = show(initial)
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithTag("flowerBedCell0").performClick()
        compose.onNodeWithTag("storeFlowerBedPlant").assertExists()
        hold("flowerBedCell0")
        compose.onNodeWithTag("storeFlowerBedPlant").assertDoesNotExist()
        compose.onNodeWithTag("flowerBedCell0").performClick()
        hold("flowerBedCell1")
        compose.onNodeWithTag("storeFlowerBedPlant").assertDoesNotExist()
        compose.runOnIdle { assertEquals(initial, model.garden) }
        drag("flowerBedCell0", "flowerBedCell1")
        compose.onNodeWithTag("storeFlowerBedPlant").assertDoesNotExist()
        compose.onNodeWithTag("flowerBedCell1").performClick()
        drag("flowerBedCell1", "flowerBedCell2", cancelGesture = true)
        compose.onNodeWithTag("storeFlowerBedPlant").assertDoesNotExist()
        compose.runOnIdle { assertEquals(plant, model.garden.flowerBed.slots[1]!!.plant) }
    }

    @Test fun holdingWarehouseFlowerClearsItsPendingTapPlacement() {
        val plant = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val initial = MergeGarden(warehouse = List(12) { if (it == 0) plant else null })
        val (model, _) = show(initial)
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithTag("warehouseToggle").performClick()
        compose.onNodeWithTag("warehouseSlot0").performClick()
        hold("warehouseSlot0")
        compose.onNodeWithTag("flowerBedCell0").performClick()
        compose.runOnIdle { assertEquals(initial, model.garden); assertNull(model.selection) }
    }

    @Test fun fieldMenuCanStillHarvestAfterLongPressSelectionIsCleared() {
        val plant = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val (model, _) = show(MergeGarden(field = GardenField().place(0, plant, FieldPosition(-600f, -400f))))
        compose.runOnIdle {
            model.showFieldActions(0)
            model.keepInWarehouse()
            assertNull(model.selection)
            model.harvest()
            assertNull(model.garden.field.items[0])
            assertEquals(5L, model.garden.flowers)
            assertNull(model.editingField)
        }
    }

    @Test fun flowerBedTapsAndImmediateDragsNeverMoveFlowers() {
        val now = System.currentTimeMillis()
        val first = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val second = GardenPlant(4, MergeGarden.TULIP, 0xFFFFFFFF.toInt())
        val initial = MergeGarden(flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { when(it) {
            0 -> FlowerBedPlant(first, now)
            1 -> FlowerBedPlant(second, now)
            else -> null
        } }))
        val (model, _) = show(initial)
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithTag("flowerBedCell0").performClick()
        compose.onNodeWithTag("flowerBedCell1").performClick()
        compose.runOnIdle { assertEquals(initial, model.garden) }
        compose.onNodeWithTag("flowerBedCell2").performClick()
        compose.runOnIdle { assertEquals(initial, model.garden) }
        drag("flowerBedCell0", "flowerBedCell1", holdBeforeDrag = false)
        compose.runOnIdle { assertEquals(initial, model.garden) }
        compose.onNodeWithTag("storeFlowerBedPlant").assertDoesNotExist()
        drag("flowerBedCell0", "flowerBedCell1")
        compose.runOnIdle {
            assertEquals(second, model.garden.flowerBed.slots[0]!!.plant)
            assertEquals(first, model.garden.flowerBed.slots[1]!!.plant)
        }
        compose.onNodeWithTag("storeFlowerBedPlant").assertDoesNotExist()
    }

    @Test fun dragsCrossSharedWarehouseAndBedWithoutDuplicatingOrCharging() {
        val plant = GardenPlant(3, MergeGarden.TULIP, 0xFFFF0000.toInt())
        val (model, store) = show(MergeGarden(coins = 50, energy = 20,
            warehouse = List(12) { if (it == 0) plant else null }))
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").assertExists()
        compose.onNodeWithTag("warehouseToggle").performClick()
        drag("warehouseSlot0", "flowerBedCell0")
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(plant, model.garden.flowerBed.slots[0]!!.plant)
        }
        drag("flowerBedCell0", "flowerBedCell1")
        compose.runOnIdle {
            assertNull(model.garden.flowerBed.slots[0])
            assertEquals(plant, model.garden.flowerBed.slots[1]!!.plant)
        }
        drag("flowerBedCell1", "warehouseToggle")
        compose.runOnIdle {
            assertEquals(plant, model.garden.warehouse[0])
            assertTrue(model.garden.flowerBed.slots.all { it == null })
            assertEquals(50L, model.garden.coins)
            assertEquals(20L, model.garden.energy)
            assertEquals(model.garden, store.progress.garden)
        }
    }

    @Test fun cancelledDropsKeepTheFlowerInTheWarehouse() {
        val now = System.currentTimeMillis()
        val plant = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val (model, _) = show(MergeGarden(warehouse = List(12) { if (it == 0) plant else null },
            flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { if (it == 0) FlowerBedPlant(plant, now) else null })))
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").assertExists()
        compose.onNodeWithTag("warehouseToggle").performClick()
        drag("warehouseSlot0", "flowerBedCell1", cancelGesture = true)
        compose.runOnIdle {
            assertEquals(plant, model.garden.warehouse[0])
            assertNull(model.garden.flowerBed.slots[1])
        }
    }

    @Test fun occupiedPotsAndWarehouseSlotsExchangeFlowersOnDrop() {
        val now = System.currentTimeMillis()
        val red = GardenPlant(3, MergeGarden.DAISY, 0xFFFF0000.toInt())
        val white = GardenPlant(4, MergeGarden.DAISY, 0xFFFFFFFF.toInt())
        val blue = GardenPlant(2, MergeGarden.TULIP, 0xFF4488FF.toInt())
        val (model, _) = show(MergeGarden(coins = 50, energy = 20,
            warehouse = List(12) { if (it == 0) red else null },
            flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { when(it) {
                0 -> FlowerBedPlant(white, now)
                1 -> FlowerBedPlant(blue, now)
                else -> null
            } })))
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithTag("warehouseToggle").performClick()
        drag("warehouseSlot0", "flowerBedCell0")
        compose.runOnIdle {
            assertEquals(white, model.garden.warehouse[0])
            assertEquals(red, model.garden.flowerBed.slots[0]!!.plant)
        }
        drag("flowerBedCell0", "flowerBedCell1")
        compose.runOnIdle {
            assertEquals(blue, model.garden.flowerBed.slots[0]!!.plant)
            assertEquals(red, model.garden.flowerBed.slots[1]!!.plant)
        }
        drag("flowerBedCell1", "warehouseSlot0")
        compose.runOnIdle {
            assertEquals(red, model.garden.warehouse[0])
            assertEquals(white, model.garden.flowerBed.slots[1]!!.plant)
            assertEquals(50L, model.garden.coins)
            assertEquals(20L, model.garden.energy)
        }
    }

    @Test fun incompatibleMergeBoardFlowersSwapOnDragAndTap() {
        val red = 0xFFFF0000.toInt(); val white = 0xFFFFFFFF.toInt()
        val (model, _) = show(MergeGarden(coins = 50, energy = 20,
            plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) 3 else 0 },
            kinds = List(MergeGarden.PLOT_COUNT) { if (it < 2) MergeGarden.DAISY else 0 },
            colors = List(MergeGarden.PLOT_COUNT) { when(it) { 0 -> red; 1 -> white; else -> 0 } }))
        drag("mergeCell0", "mergeCell1", surfaceTag = "gardenDragSurface")
        compose.runOnIdle {
            assertEquals(white, model.garden.colors[0])
            assertEquals(red, model.garden.colors[1])
            assertEquals(0, model.garden.merges)
            assertNull(model.selection)
        }
        compose.onNodeWithTag("mergeCell0").performClick()
        compose.onNodeWithTag("mergeCell1").performClick()
        compose.runOnIdle {
            assertEquals(red, model.garden.colors[0])
            assertEquals(white, model.garden.colors[1])
            assertEquals(50L, model.garden.coins)
            assertEquals(20L, model.garden.energy)
            assertEquals(0, model.garden.merges)
        }
    }

    @Test fun flowersOnOtherWarehousePagesCanBeDraggedToTheBed() {
        val plant = GardenPlant(2, MergeGarden.TULIP, 0xFFFFFFFF.toInt())
        val (model, _) = show(MergeGarden(warehouse = List(12) { if (it == 7) plant else null }))
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").assertExists()
        compose.onNodeWithTag("warehouseToggle").performClick()
        compose.onNodeWithTag("warehousePanel").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("warehouseSlot7").assertIsDisplayed()
        drag("warehouseSlot7", "flowerBedCell0")
        compose.runOnIdle {
            assertNull(model.garden.warehouse[7])
            assertEquals(plant, model.garden.flowerBed.slots[0]!!.plant)
        }
    }

    @Test fun grownMixedColorFlowersRenderAfterOfflineBreeding() {
        val now = System.currentTimeMillis()
        val slots = List(FlowerBed.CAPACITY) { index -> when(index) {
            0 -> FlowerBedPlant(GardenPlant(5, MergeGarden.DAISY, 0xFFFF0000.toInt()), now - FlowerBed.BREEDING_MILLIS)
            1 -> FlowerBedPlant(GardenPlant(5, MergeGarden.DAISY, 0xFFFFFFFF.toInt()), now - FlowerBed.BREEDING_MILLIS)
            else -> null
        } }
        val (model, _) = show(MergeGarden(flowerBed = FlowerBed(slots)))
        compose.onNodeWithTag("flowerBedShortcut").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").assertExists()
        compose.onNodeWithTag("warehouseToggle").performClick()
        compose.onNodeWithTag("flowerBedCell4").performClick()
        compose.runOnIdle {
            assertEquals(0xFFFF7F7F.toInt(), model.garden.flowerBed.slots[4]!!.plant.color)
            assertEquals(3, model.garden.flowerBed.slots.count { it != null })
        }
        val application = ApplicationProvider.getApplicationContext<Application>()
        File(application.filesDir, "flowerbed-preview.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
