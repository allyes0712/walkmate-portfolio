package com.example.chatagent.feature.game

import android.app.Application
import com.example.chatagent.feature.history.data.HistoryRepository
import androidx.lifecycle.ViewModelStore
import com.example.chatagent.feature.game.application.GardenSession
import com.example.chatagent.feature.game.data.SharedPreferencesGardenProgressStore
import org.junit.After
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.chatagent.feature.home.presentation.HomeScreen
import com.example.chatagent.feature.game.presentation.MergeGardenScreen
import com.example.chatagent.feature.game.presentation.MergeGardenViewModel
import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.domain.WalkReward
import com.example.chatagent.capability.garden.scene.GardenProjection
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class GardenDragInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var model: MergeGardenViewModel
    private val modelStore = ViewModelStore()
    private var nextModelId = 0
    private var nowMillis = 1_000_000L

    private fun createModel(application: Application = ApplicationProvider.getApplicationContext()): MergeGardenViewModel =
        MergeGardenViewModel(application, GardenSession(SharedPreferencesGardenProgressStore(application)) { nowMillis })
            .also { modelStore.put("garden-${nextModelId++}", it) }

    @After fun tearDown() { compose.runOnUiThread { modelStore.clear() }
        com.example.chatagent.platform.rendering3d.scene.GardenSceneTime.setPreviewHour(null)
    }

    @Before fun setUp() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        check(application.packageName.endsWith(".refactor")) { "Use the isolated test application" }
        compose.runOnUiThread {
            // This test hosts the screen without MainActivity's native-library bootstrap.
            com.google.android.filament.Filament.init()
            com.google.android.filament.gltfio.Gltfio.init()
        }
    }

    private fun showGarden(garden: MergeGarden = MergeGarden(energy = 10), play: Boolean = true,
        openWarehouse: Boolean = true, onStartWalk: () -> Unit = {}, onPlayGame: (() -> Unit)? = null) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        application.getSharedPreferences("merge_garden_test", 0).edit()
            .putString("garden", GardenSaveCodec.encode(garden)).putLong("coin_balance", garden.coins)
            .putLong("energy_balance", garden.energy).putLong("wood_balance", garden.wood)
            .putLong("flower_balance", garden.flowers)
            .putStringSet("rewarded_walk_ids", emptySet())
            .putStringSet("energy_rewarded_walk_ids", emptySet()).commit()
        // Existing drag fixtures use the overhead view; the app now starts from the front.
        compose.runOnUiThread { model = createModel(application); model.toggleCamera(); if (play) model.openGame() }
        val history = HistoryRepository.getInstance(application)
        compose.setContent {
            MaterialTheme {
                if (model.isPlaying) MergeGardenScreen(viewModel = model, onReturnHome = model::closeGame)
                else HomeScreen(historyRepository = history, viewModel = model, onStartWalk = onStartWalk,
                    onPlayGame = onPlayGame ?: model::openGame)
            }
        }
        compose.waitForIdle()
        if (openWarehouse) compose.onNodeWithContentDescription("창고 펼치기").performClick()
    }

    private fun point(index: Int): Offset {
        val size = compose.onNodeWithTag("mergeBoard").fetchSemanticsNode().size
        return Offset((index % 6 + .5f) * size.width / 6f, (index / 6 + .5f) * size.height / 6f)
    }

    private fun drag(from: Int, to: Int, cancelGesture: Boolean = false) {
        val start = point(from)
        val end = point(to)
        compose.onNodeWithTag("mergeBoard").performTouchInput {
            down(start)
            moveTo((start + end) / 2f, delayMillis = 80)
            moveTo(end, delayMillis = 80)
            if (cancelGesture) cancel() else up()
        }
        compose.waitForIdle()
    }

    @Test fun seedsBecomeSproutsAfterTenSecondsWithoutAnExtraCharge() {
        showGarden(MergeGarden(coins = 20))
        compose.onNodeWithTag("mergeCell0").performClick()
        var seedIndex = -1
        compose.runOnIdle {
            seedIndex = model.garden.plots.indexOf(MergeGarden.SEED)
            assertTrue(seedIndex >= 0)
            assertEquals(15L, model.garden.coins)
            nowMillis += 9_999
        }
        compose.runOnIdle { assertEquals(MergeGarden.SEED, model.garden.plots[seedIndex]) }
        compose.runOnIdle { nowMillis++ }
        compose.waitUntil(timeoutMillis = 5_000) { model.garden.plots[seedIndex] == 1 }
        compose.runOnIdle {
            assertEquals(15L, model.garden.coins)
            assertEquals(0L, model.garden.sproutsAtMillis[seedIndex])
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun largeFlowerCanBeHarvestedAtStageFour() {
        showGarden(MergeGarden(
            plots = List(MergeGarden.PLOT_COUNT) { if (it == 14) 4 else 0 },
            kinds = List(MergeGarden.PLOT_COUNT) { if (it == 14) MergeGarden.TULIP else 0 },
            colors = List(MergeGarden.PLOT_COUNT) { if (it == 14) 0xFFFFCC00.toInt() else 0 }
        ))
        val flower = point(14)
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(flower) }
        compose.onNodeWithText("재화 수확").performClick()
        compose.runOnIdle {
            assertEquals(0, model.garden.plots[14])
            assertEquals(0L, model.garden.coins)
            assertEquals(10L, model.garden.flowers)
        }
    }

    @Test fun walkCreditIsPaidOnceAcrossRestartsAndPlantingDeductsFive() {
        showGarden()
        val before = model.garden
        compose.onNodeWithText("씨앗 심기").assertDoesNotExist()
        compose.onNodeWithTag("mergeCell0").performClick()
        compose.runOnIdle {
            assertEquals(before, model.garden)
            model.creditWalkRewards(listOf(WalkReward("walk-1", 20), WalkReward("walk-1", 20)))
            assertEquals(20L, model.garden.coins)
        }
        compose.onNodeWithTag("mergeCell0").performClick()
        compose.runOnIdle {
            assertEquals(15L, model.garden.coins)
            val restored = createModel()
            restored.creditWalkRewards(listOf(WalkReward("walk-1", 20)))
            assertEquals(15L, restored.garden.coins)
            model.creditWalkRewards(listOf(WalkReward("walk-1", 20)))
            assertEquals(15L, model.garden.coins)
        }
        for (index in 1..3) compose.onNodeWithTag("mergeCell$index").performClick()
        compose.runOnIdle {
            assertEquals(0L, model.garden.coins)
            val spent = model.garden
            model.plantSeed(4)
            assertEquals(spent, model.garden)
            model.creditWalkRewards(listOf(WalkReward("walk-1", 20), WalkReward("walk-2", 50)))
            assertEquals(50L, model.garden.coins)
        }
    }

    @Test fun emptyCellTapsPlantExactlyThereWhileDragsMoveWithoutCharging() {
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 14), openWarehouse = false)
        val first = point(5)
        val second = point(35)
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(first); click(second) }
        compose.runOnIdle {
            assertEquals(MergeGarden.SEED, model.garden.plots[5])
            assertEquals(MergeGarden.SEED, model.garden.plots[35])
            assertEquals(2, model.garden.plots.count { it != 0 })
            assertEquals(4L, model.garden.coins)
        }
        val planted = model.garden
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(first) }
        compose.onNodeWithTag("mergeCell0").performClick()
        compose.runOnIdle { assertEquals(planted, model.garden) }
        drag(5, 6)
        compose.runOnIdle {
            assertEquals(0, model.garden.plots[5])
            assertEquals(MergeGarden.SEED, model.garden.plots[6])
            assertEquals(4L, model.garden.coins)
            assertEquals(planted.sproutsAtMillis[5], model.garden.sproutsAtMillis[6])
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun gameAndFieldButtonsStayAtTheSameBottomRightPosition() {
        showGarden(play = false, openWarehouse = false)
        val bounds = compose.onNodeWithTag("gardenGameButton").fetchSemanticsNode().boundsInRoot
        val root = compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.center.x > root.center.x)
        assertTrue(bounds.top > root.top + root.height * .8f)
        compose.onNodeWithText("게임하기").performClick()
        compose.onNodeWithText("들판으로").assertIsDisplayed()
        assertEquals(bounds, compose.onNodeWithTag("gardenGameButton").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("창고 펼치기").performClick()
        assertEquals(bounds, compose.onNodeWithTag("gardenGameButton").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("들판으로").performClick()
        assertEquals(bounds, compose.onNodeWithTag("gardenGameButton").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun resetSetsFiveHundredAndDamagedGardenSavePreservesWalletAndWalkReceipts() {
        showGarden()
        compose.runOnIdle {
            model.creditWalkRewards(listOf(WalkReward("walk-1", 240)))
            model.plantSeed(0)
            assertEquals(235L, model.garden.coins)
            model.reset()
            assertEquals(500L, model.garden.coins)
            assertEquals(MergeGarden().plots, model.garden.plots)
            val application = ApplicationProvider.getApplicationContext<Application>()
            application.getSharedPreferences("merge_garden_test", 0).edit()
                .putString("garden", "damaged-save").commit()
            val restored = createModel(application)
            assertEquals(500L, restored.garden.coins)
            restored.creditWalkRewards(listOf(WalkReward("walk-1", 240)))
            assertEquals(500L, restored.garden.coins)
        }
    }

    @Test fun legacyPreferencesKeepCoinsPlantsAndManualGrantMetadata() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val preferences = application.getSharedPreferences("merge_garden_test", 0)
        val plots = List(36) { if (it == 20) 4 else 0 }.joinToString(",")
        val metadata = List(36) { 0 }.joinToString(",")
        preferences.edit().clear()
            .putString("garden", "3|$plots|2302|8|0|$metadata|$metadata")
            .putStringSet("rewarded_walk_ids", setOf("old-walk"))
            .putLong("manual_walk_regrant_2026-10-05", 2284).commit()
        compose.runOnUiThread {
            val restored = createModel(application)
            assertEquals(2302L, restored.garden.coins)
            assertEquals(5, restored.garden.field.plots[20])
            assertEquals(36, restored.garden.plots.size)
            restored.creditWalkRewards(listOf(WalkReward("old-walk", 100)))
            assertEquals(2302L, restored.garden.coins)
            restored.plantSeed(0)
            assertEquals(2297L, restored.garden.coins)
            val reopened = createModel(application)
            assertEquals(restored.garden, reopened.garden)
            assertEquals(2284L, preferences.getLong("manual_walk_regrant_2026-10-05", 0))
        }
    }

    @Test fun dragMergesMatchingPlants() {
        showGarden()
        drag(14, 15)
        compose.runOnIdle {
            assertEquals(0, model.garden.plots[14])
            assertEquals(2, model.garden.plots[15])
            assertEquals(0L, model.garden.coins)
            assertEquals(9L, model.garden.energy)
            assertEquals(1, model.garden.merges)
        }
    }

    @Test fun dragMovesIntoEmptyPlot() {
        showGarden()
        drag(14, 35)
        compose.runOnIdle {
            assertEquals(1, model.garden.plots[35])
            assertEquals(0, model.garden.plots[14])
            assertEquals(0L, model.garden.coins)
        }
    }

    @Test fun mismatchAndCancelledDragLeaveBoardUntouched() {
        showGarden()
        val before = model.garden
        drag(14, 20)
        compose.runOnIdle { assertEquals(before, model.garden) }
        drag(14, 15, cancelGesture = true)
        compose.runOnIdle { assertEquals(before, model.garden) }
    }

    @Test fun secondFingerCancelsDrag() {
        showGarden()
        val before = model.garden
        val start = point(14)
        val end = point(15)
        val secondFinger = point(0)
        compose.onNodeWithTag("mergeBoard").performTouchInput {
            down(0, start)
            moveTo(0, end, delayMillis = 100)
            down(1, secondFinger)
            up(1)
            up(0)
        }
        compose.runOnIdle { assertEquals(before, model.garden) }
    }

    @Test fun tapsStillMergeAndOutsideDropDoesNot() {
        showGarden()
        val before = model.garden
        val start = point(14)
        compose.onNodeWithTag("mergeBoard").performTouchInput {
            down(start)
            moveTo(Offset(-60f, -60f), delayMillis = 100)
            up()
        }
        compose.runOnIdle { assertEquals(before, model.garden) }
        // The rejected drag leaves the source selected; tapping it deselects it.
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(start) }
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(start) }
        val end = point(15)
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(end) }
        compose.runOnIdle { assertEquals(1, model.garden.merges) }
    }

    @Test fun largeTreeCanMoveAndDoesNotBlockDropsIntoNeighboringTiles() {
        showGarden(MergeGarden(plots = MutableList(MergeGarden.PLOT_COUNT) { 0 }.apply {
            this[14] = 5
            this[35] = 1
        }))
        drag(35, 8)
        compose.runOnIdle {
            assertEquals(1, model.garden.plots[8])
            assertEquals(5, model.garden.plots[14])
        }
        drag(14, 0)
        compose.runOnIdle {
            assertEquals(5, model.garden.plots[0])
            assertEquals(0, model.garden.plots[14])
        }
    }

    @Test fun flowersOnlyMergeWhenKindLevelAndColorMatch() {
        val coral = 0xFFE85A5A.toInt()
        val blue = 0xFF239DCA.toInt()
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, energy = 10)
            .plant(14, MergeGarden.DAISY, coral)
            .plant(15, MergeGarden.DAISY, blue)
            .plant(16, MergeGarden.DAISY, coral)
            .plant(20, MergeGarden.TULIP, coral)
            .copy(plots = List(MergeGarden.PLOT_COUNT) { if (it in listOf(14, 15, 16, 20)) 3 else 0 }))
        val before = model.garden
        drag(14, 20)
        compose.runOnIdle { assertEquals(before, model.garden) }
        drag(14, 15)
        compose.runOnIdle { assertEquals(before, model.garden) }
        drag(14, 16)
        compose.runOnIdle {
            assertEquals(4, model.garden.plots[16])
            assertEquals(MergeGarden.DAISY, model.garden.kinds[16])
            assertEquals(coral, model.garden.colors[16])
            assertEquals(0, model.garden.colors[14])
        }
        drag(20, 35)
        compose.runOnIdle {
            assertEquals(MergeGarden.TULIP, model.garden.kinds[35])
            assertEquals(coral, model.garden.colors[35])
        }
    }
    // The floating controls no longer shorten the viewport: ground in front view is near its bottom.
    private fun waitForRenderedGarden(requireHouse: Boolean = false) {
        compose.waitUntil(timeoutMillis = 20_000) {
            val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            var green = 0
            var house = 0
            for (x in bitmap.width / 5 until bitmap.width * 4 / 5 step 20) {
                for (y in bitmap.height / 5 until bitmap.height * 19 / 20 step 20) {
                    val pixel = bitmap.getPixel(x, y)
                    if (android.graphics.Color.green(pixel) > android.graphics.Color.red(pixel) * 1.1f &&
                        android.graphics.Color.green(pixel) > android.graphics.Color.blue(pixel) * 1.1f) green++
                    if (android.graphics.Color.red(pixel) > android.graphics.Color.green(pixel) * 1.03f &&
                        android.graphics.Color.green(pixel) > android.graphics.Color.blue(pixel) * 1.15f) house++
                }
            }
            bitmap.recycle()
            green > 100 && (!requireHouse || house > 8)
        }
    }

    private fun screenshot(name: String) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(application.cacheDir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun rootPoint(tag: String): Offset = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center -
        compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot.topLeft

    private fun fieldPoint(x: Float, z: Float, heightAboveGround: Float = 0f): Offset {
        val bounds = compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot
        val projection = GardenProjection().apply {
            resize(bounds.width.toInt(), bounds.height.toInt())
            setView(model.camera.yaw.toDouble(), model.camera.pitch.toDouble(), model.camera.zoom.toDouble())
            setPan(model.camera.panX.toDouble(), model.camera.panZ.toDouble())
        }
        val point = projection.project(x, projection.groundHeight(x, z) + heightAboveGround, z)
        return bounds.topLeft + Offset(point[0], point[1]) -
            compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot.topLeft
    }

    private fun dragAcross(start: Offset, end: Offset, cancelGesture: Boolean = false, hold: Boolean = false) {
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(start)
            if (hold) advanceEventTime(650)
            moveTo((start + end) / 2f, delayMillis = 80)
            moveTo(end, delayMillis = 80)
            if (cancelGesture) cancel() else up()
        }
        compose.waitForIdle()
    }

    @Test fun gameEntryPlacementAndReturnKeepBoardAndFieldSeparate() {
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { if (it == 14) 3 else 0 }, energy = 5), play = false)
        compose.onNodeWithText("게임하기").performClick()
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseSlot0"))
        compose.runOnIdle {
            assertEquals(0, model.garden.plots[14])
            assertEquals(3, (model.garden.warehouse[0] as GardenPlant).level)
        }
        screenshot("warehouse-board.png")
        compose.onNodeWithText("들판으로").performClick()
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-97.35f, -121.75f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(3, (model.garden.field.items[0] as GardenPlant).level)
            assertEquals(-97.35f, model.garden.field.positions[0].x, .1f)
            assertEquals(-121.75f, model.garden.field.positions[0].z, .1f)
        }
        dragAcross(fieldPoint(-97.35f, -121.75f), rootPoint("warehouseSlot1"), hold = true)
        compose.runOnIdle { assertNull(model.garden.field.items[0]) }
        compose.onNodeWithText("게임하기").performClick()
        dragAcross(rootPoint("warehouseSlot1"), rootPoint("mergeCell0"))
        compose.runOnIdle {
            assertEquals(3, model.garden.plots[0])
            assertNull(model.garden.warehouse[1])
            assertEquals(5L, model.garden.energy)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun fieldOverlapRejectsDropAndFreeMovementPersistsCoordinates() {
        val plant = GardenPlant(3, 0, 0)
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, warehouse = List(12) { if (it < 2) plant else null }), play = false)
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-100f, -150f))
        val placed = model.garden
        dragAcross(rootPoint("warehouseSlot1"), fieldPoint(-90f, -145f))
        compose.runOnIdle { assertEquals(placed, model.garden) }
        dragAcross(fieldPoint(-100f, -150f), fieldPoint(105.5f, -190.25f), hold = true)
        screenshot("warehouse-field.png")
        compose.runOnIdle {
            assertEquals(105.5f, model.garden.field.positions[0].x, .1f)
            assertEquals(-190.25f, model.garden.field.positions[0].z, .1f)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun warehouseCancellationAndOccupiedSlotsDoNotLosePlants() {
        showGarden(MergeGarden(warehouse = List(12) { if (it == 0) GardenPlant(1, 0, 0) else null }))
        val before = model.garden
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseSlot0"))
        compose.runOnIdle { assertEquals(before, model.garden) }
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseSlot1"), cancelGesture = true)
        compose.runOnIdle { assertEquals(before, model.garden) }
    }

    @Test fun zeroEnergyBlocksMergeButAllowsMoving() {
        showGarden(MergeGarden(energy = 0))
        val before = model.garden
        drag(14, 15)
        compose.runOnIdle { assertEquals(before, model.garden) }
        drag(14, 0)
        compose.runOnIdle {
            assertEquals(1, model.garden.plots[0])
            assertEquals(0L, model.garden.energy)
        }
    }

    @Test fun secondWarehousePageTransfersTheVisibleSlotRatherThanThePreviousPage() {
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, warehouse = List(12) {
            when (it) { 1 -> GardenPlant(1, 0, 0); 7 -> GardenPlant(3, 2, 0xFFFFCC00.toInt()); else -> null }
        }))
        compose.onNodeWithTag("warehousePanel").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("warehouseSlot7").assertIsDisplayed()
        dragAcross(rootPoint("warehouseSlot7"), rootPoint("mergeCell0"))
        compose.runOnIdle {
            assertEquals(3, model.garden.plots[0])
            assertEquals(2, model.garden.kinds[0])
            assertNull(model.garden.warehouse[7])
            assertNotNull(model.garden.warehouse[1])
        }
        compose.onNodeWithTag("warehousePanel").performTouchInput { swipeRight() }
        compose.onNodeWithTag("warehouseSlot1").assertIsDisplayed()
    }

    private fun withFieldPlant(fullWarehouse: Boolean = false): MergeGarden = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 },
        warehouse = List(12) { if (fullWarehouse) GardenPlant(1, 0, 0) else null })
        .plant(0).placeInField(GardenLocation.Board(0), FieldPosition(-100f, -150f))

    private fun holdField(x: Float = -100f, z: Float = -150f) {
        val point = fieldPoint(x, z)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(point); advanceEventTime(650); up()
        }
        compose.waitForIdle()
    }

    @Test fun fieldRequiresLongPressAndMenuReturnsPlantToWarehouse() {
        showGarden(withFieldPlant(), play = false)
        val before = model.garden
        dragAcross(fieldPoint(-100f, -150f), fieldPoint(110f, -180f))
        compose.runOnIdle { assertEquals(before, model.garden) }
        holdField()
        compose.onNodeWithTag("enlargeFieldItem").assertDoesNotExist()
        compose.onNodeWithTag("shrinkFieldItem").assertDoesNotExist()
        compose.onNodeWithText("옮기기").assertIsDisplayed()
        compose.onNodeWithText("창고로 보내기").performClick()
        compose.runOnIdle {
            assertNull(model.garden.field.items[0])
            assertEquals(GardenPlant(1, 0, 0), model.garden.warehouse[0])
            assertEquals(before.energy, model.garden.energy)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun longPressResizesAndRotatesAnObjectAndKeepsSettingsThroughStorage() {
        val original = FieldPosition(-100f, -150f)
        val before = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 52, energy = 7).craft("LogBench")
            .placeInField(GardenLocation.Warehouse(0), original)
        showGarden(before, play = false, openWarehouse = false)
        holdField(original.x, original.z)
        compose.onNodeWithTag("enlargeFieldItem").performClick()
        compose.onNodeWithText("110%").assertIsDisplayed()
        compose.onNodeWithTag("rotateFieldItem").performClick()
        compose.runOnIdle {
            assertEquals(GardenAppearance(110, 1), model.garden.field.items[0]!!.appearance)
            assertEquals(before.coins, model.garden.coins)
            assertEquals(before.energy, model.garden.energy)
            assertEquals(model.garden, createModel().garden)
        }
        compose.onNodeWithText("취소").performClick()
        // Native picking must follow the rotated and resized silhouette.
        holdField(original.x, original.z)
        compose.onNodeWithTag("shrinkFieldItem").performClick()
        repeat(3) { compose.onNodeWithTag("rotateFieldItem").performClick() }
        compose.onNodeWithText("100%").assertIsDisplayed()
        compose.runOnIdle { assertEquals(GardenAppearance(), model.garden.field.items[0]!!.appearance) }
        compose.onNodeWithTag("shrinkFieldItem").performClick()
        compose.onNodeWithTag("rotateFieldItem").performClick()
        val body = fieldPoint(original.x, original.z, 25f) +
            compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot.topLeft
        // Native GPU frames can lag behind the Compose controls; verify the edited model is rendered.
        compose.waitUntil(timeoutMillis = 20_000) {
            val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            var woodPixels = 0
            for (x in (body.x.toInt() - 100).coerceAtLeast(0)..(body.x.toInt() + 100).coerceAtMost(bitmap.width - 1) step 5) {
                for (y in (body.y.toInt() - 100).coerceAtLeast(0)..(body.y.toInt() + 100).coerceAtMost(bitmap.height - 1) step 5) {
                    val pixel = bitmap.getPixel(x, y)
                    if (android.graphics.Color.red(pixel) > android.graphics.Color.green(pixel) * 1.03f &&
                        android.graphics.Color.green(pixel) > android.graphics.Color.blue(pixel) * 1.15f) woodPixels++
                }
            }
            bitmap.recycle()
            woodPixels > 10
        }
        screenshot("garden-object-transform.png")
        compose.onNodeWithText("창고로 보내기").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").performClick()
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-120f, -200f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(GardenAppearance(90, 1), model.garden.field.items[0]!!.appearance)
            assertEquals(-120f, model.garden.field.positions[0].x, .2f)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun crowdedObjectRejectsEnlargementButAllowsRotationAndShrinking() {
        val before = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }).craft("LogBench")
            .placeInField(GardenLocation.Warehouse(0), FieldPosition(-100f, -150f))
        val crowded = before.copy(field = before.field.place(1, GardenPlant(1, 0, 0), FieldPosition(-26f, -150f)))
        showGarden(crowded, play = false, openWarehouse = false)
        holdField()
        compose.onNodeWithTag("enlargeFieldItem").performClick()
        compose.onNodeWithText("공간이 부족해요. 다른 오브젝트나 토끼와 떨어진 곳으로 옮겨주세요.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(crowded, model.garden) }
        compose.onNodeWithTag("rotateFieldItem").performClick()
        compose.onNodeWithTag("shrinkFieldItem").performClick()
        compose.runOnIdle {
            assertEquals(GardenAppearance(90, 1), model.garden.field.items[0]!!.appearance)
            assertNull(model.fieldEditError)
        }
    }

    @Test fun fullWarehouseRejectsLongPressReturnWithoutLosingPlant() {
        showGarden(withFieldPlant(fullWarehouse = true), play = false)
        val before = model.garden
        holdField()
        compose.onNodeWithText("창고로 보내기").performClick()
        compose.runOnIdle { assertEquals(before, model.garden) }
        compose.runOnIdle { assertEquals("창고가 가득 찼어요. 먼저 창고에 빈 칸을 만들어주세요.", model.message) }
    }

    @Test fun pinchZoomAllowsPlacementOutsideOriginalScreenAndPreservesItWhenZoomingIn() {
        val plant = GardenPlant(3, MergeGarden.TULIP, 0xFFFF99AA.toInt())
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, warehouse = List(12) { if (it == 0) plant else null }), play = false)
        val before = model.garden
        val field = compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot
        val root = compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot
        val center = field.topLeft - root.topLeft + Offset(field.width * .5f, field.height * .6f)
        fun pinch(start: Float, end: Float) {
            compose.onNodeWithTag("gardenDragSurface").performTouchInput {
                down(0, center - Offset(field.width * start, 0f))
                down(1, center + Offset(field.width * start, 0f))
                updatePointerTo(0, center - Offset(field.width * end, 0f))
                updatePointerTo(1, center + Offset(field.width * end, 0f))
                move(delayMillis = 120)
                up(1); up(0)
            }
            compose.waitForIdle()
        }
        pinch(.35f, .12f)
        compose.runOnIdle {
            assertEquals(.35f, model.camera.zoom, .01f)
            assertEquals(before, model.garden)
        }
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(650f, -250f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(plant, model.garden.field.items[0])
            assertEquals(650f, model.garden.field.positions[0].x, .2f)
            assertEquals(-250f, model.garden.field.positions[0].z, .2f)
        }
        val placed = model.garden
        pinch(.12f, .35f)
        compose.runOnIdle {
            assertTrue(model.camera.zoom > 1f)
            assertEquals(placed, model.garden)
            assertEquals(placed, createModel().garden)
        }
        pinch(.35f, .12f)
        holdField(650f, -250f)
        compose.onNodeWithText("창고로 보내기").performClick()
        compose.runOnIdle {
            assertEquals(plant, model.garden.warehouse[0])
            assertNull(model.garden.field.items[0])
        }
    }

    @Test fun singleFingerPansWithoutRotatingAndHeldDragStillMovesAnObject() {
        showGarden(withFieldPlant(), play = false, openWarehouse = false)
        waitForRenderedGarden()
        val garden = model.garden
        val camera = model.camera
        val start = fieldPoint(-100f, -150f, 20f)
        dragAcross(start, start + Offset(100f, 50f))
        compose.runOnIdle {
            assertEquals(camera.yaw, model.camera.yaw, 0f)
            assertEquals(camera.pitch, model.camera.pitch, 0f)
            assertEquals(camera.zoom, model.camera.zoom, 0f)
            assertTrue(model.camera.panX != 0f || model.camera.panZ != 0f)
            assertEquals(garden, model.garden)
            assertNull(model.editingField)
        }
        val panned = model.camera
        dragAcross(fieldPoint(-100f, -150f), fieldPoint(-180f, -220f), hold = true)
        compose.runOnIdle {
            assertEquals(panned, model.camera)
            assertEquals(-180f, model.garden.field.positions[0].x, .2f)
            assertEquals(-220f, model.garden.field.positions[0].z, .2f)
        }
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        compose.runOnIdle { assertEquals(0f, model.camera.panX, 0f); assertEquals(0f, model.camera.panZ, 0f) }
    }

    @Test fun twoFingerOrbitPreservesPlantsAndSingleButtonTogglesCameraPresets() {
        showGarden(withFieldPlant(), play = false)
        val before = model.garden
        val camera = model.camera
        val a = fieldPoint(-150f, -100f)
        val b = fieldPoint(50f, -100f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(0, a); down(1, b)
            moveTo(0, a + Offset(80f, 70f), delayMillis = 80)
            moveTo(1, b + Offset(80f, 70f), delayMillis = 80)
            up(1); up(0)
        }
        compose.runOnIdle {
            assertNotEquals(camera.yaw, model.camera.yaw)
            assertNotEquals(camera.pitch, model.camera.pitch)
            assertEquals(before, model.garden)
        }
        // Picking and placement must still agree with the orbit camera.
        dragAcross(fieldPoint(-100f, -150f), fieldPoint(110.5f, -180.25f), hold = true)
        compose.runOnIdle {
            assertEquals(110.5f, model.garden.field.positions[0].x, .2f)
            assertEquals(-180.25f, model.garden.field.positions[0].z, .2f)
        }
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        compose.runOnIdle {
            assertTrue(model.camera.homePreset)
            assertEquals(com.example.chatagent.platform.rendering3d.scene.HomeGardenCamera.PITCH_DEGREES.toFloat(), model.camera.pitch, .001f)
        }
        screenshot("garden-home-camera.png")
        compose.onNodeWithContentDescription("위에서 보는 시점으로 전환").performClick()
        compose.runOnIdle { assertEquals(camera, model.camera) }
    }

    @Test fun addingSecondFingerDuringHeldDragOrbitsWithoutDroppingPlant() {
        showGarden(withFieldPlant(), play = false)
        val before = model.garden
        val start = fieldPoint(-100f, -150f)
        val second = fieldPoint(100f, -150f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(0, start); advanceEventTime(650)
            moveTo(0, start + Offset(50f, 0f), delayMillis = 80)
            down(1, second)
            moveTo(1, second + Offset(0f, 70f), delayMillis = 80)
            up(1); up(0)
        }
        compose.runOnIdle { assertEquals(before, model.garden); assertNull(model.editingField) }
    }

    @Test fun longPressMoveActionPlacesAtTappedPositionInHomeView() {
        showGarden(withFieldPlant(), play = false)
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        holdField()
        compose.onNodeWithText("옮기기").performClick()
        val destination = fieldPoint(100.25f, -80.5f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(destination) }
        compose.runOnIdle {
            assertEquals(100.25f, model.garden.field.positions[0].x, .2f)
            assertEquals(-80.5f, model.garden.field.positions[0].z, .2f)
            assertNull(model.movingField)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun homeSkyRejectsWarehouseDropAndSphericalGroundAcceptsIt() {
        val plant = GardenPlant(3, 1, 0xFFFF99AA.toInt())
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 },
            warehouse = List(12) { if (it == 0) plant else null }), play = false)
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        val field = compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot
        val root = compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot
        val sky = field.topLeft - root.topLeft + Offset(field.width * .15f, field.height * .2f)
        val before = model.garden
        dragAcross(rootPoint("warehouseSlot0"), sky)
        compose.runOnIdle { assertEquals(before, model.garden) }
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-100.25f, -70.5f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(plant, model.garden.field.items[0])
            assertEquals(-100.25f, model.garden.field.positions[0].x, .2f)
            assertEquals(-70.5f, model.garden.field.positions[0].z, .2f)
        }
    }

    @Test fun warehouseOverlaysFieldWithoutResizingAndReopensWithWorkingDragTargets() {
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { if (it == 14) 3 else 0 }), play = false, openWarehouse = false)
        val fieldBounds = compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot
        assertEquals(compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot, fieldBounds)
        compose.onNodeWithTag("warehouseSlot0").assertDoesNotExist()
        compose.onNodeWithContentDescription("창고 펼치기").performClick()
        assertEquals(fieldBounds, compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("창고 접기").performClick()
        compose.onNodeWithTag("warehouseSlot0").assertDoesNotExist()
        compose.waitForIdle()
        assertEquals(fieldBounds, compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("gardenGameButton").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").assertExists().performClick()
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseSlot0"))
        compose.runOnIdle {
            assertEquals(3, (model.garden.warehouse[0] as GardenPlant).level)
            assertEquals(0, model.garden.plots[14])
        }
        compose.onNodeWithTag("gardenGameButton").performClick()
        compose.onNodeWithTag("warehouseSlot0").assertExists()
        compose.runOnIdle { assertFalse(model.isPlaying) }
    }

    @Test fun floatingWarehouseBlocksCameraAndFieldDropsBehindItsPanel() {
        val plant = GardenPlant(3, 0, 0)
        val before = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, warehouse = List(12) { if (it == 0) plant else null })
        showGarden(before, play = false)
        val root = compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot.topLeft
        val panel = compose.onNodeWithTag("warehousePanel").fetchSemanticsNode().boundsInRoot
        val headerPoint = Offset(panel.center.x - 30f, panel.top + 30f) - root
        val camera = model.camera
        dragAcross(headerPoint, headerPoint + Offset(60f, 0f))
        compose.runOnIdle { assertEquals(camera, model.camera); assertEquals(before, model.garden) }
        dragAcross(rootPoint("warehouseSlot0"), headerPoint)
        compose.runOnIdle { assertEquals(before, model.garden) }
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-100f, -150f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(plant, model.garden.field.items[0])
        }
        waitForRenderedGarden()
        screenshot("warehouse-overlaid-open.png")
        compose.onNodeWithTag("warehouseToggle").performClick()
        screenshot("warehouse-overlaid-closed.png")
    }

    @Test fun closedWarehouseIconStoresBoardItemInFirstEmptySlotAndPersistsIt() {
        val stored = GardenPlant(2, 0, 0)
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { if (it == 14) 3 else 0 },
            warehouse = List(12) { if (it == 0) stored else null }, coins = 123, energy = 7), openWarehouse = false)
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseToggle"))
        compose.onNodeWithTag("warehouseSlot0").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, model.garden.plots[14])
            assertEquals(stored, model.garden.warehouse[0])
            assertEquals(3, (model.garden.warehouse[1] as GardenPlant).level)
            assertEquals(123L, model.garden.coins)
            assertEquals(7L, model.garden.energy)
            assertNull(model.selection)
            assertEquals(model.garden, createModel().garden)
        }
        screenshot("warehouse-icon-closed.png")
        compose.onNodeWithTag("warehouseToggle").performClick()
        compose.onNodeWithTag("warehouseSlot1").assertExists()
        screenshot("warehouse-icon-open.png")
        val before = model.garden
        dragAcross(rootPoint("warehouseSlot1"), rootPoint("warehouseToggle"))
        compose.runOnIdle { assertEquals(before, model.garden); assertNull(model.selection) }
        dragAcross(rootPoint("warehouseSlot1"), rootPoint("mergeCell14"))
        compose.runOnIdle { assertEquals(3, model.garden.plots[14]); assertNull(model.garden.warehouse[1]) }
    }

    @Test fun sixBySixBoardStaysFixedWhenWarehouseOpensAndLastCellStillAcceptsDrops() {
        showGarden(MergeGarden(), openWarehouse = false)
        val closed = compose.onNodeWithTag("mergeBoard").fetchSemanticsNode().boundsInRoot
        assertEquals(closed.width, closed.height, 1f)
        compose.onNodeWithTag("mergeCell35").assertExists()
        compose.onNodeWithTag("mergeCell36").assertDoesNotExist()
        compose.onNodeWithTag("warehouseToggle").performClick()
        val opened = compose.onNodeWithTag("mergeBoard").fetchSemanticsNode().boundsInRoot
        assertEquals(closed, opened)
        val panel = compose.onNodeWithTag("warehousePanel").fetchSemanticsNode().boundsInRoot
        assertTrue(opened.bottom <= panel.top)
        drag(14, 35)
        compose.runOnIdle { assertEquals(1, model.garden.plots[35]); assertEquals(0, model.garden.plots[14]) }
        screenshot("merge-board-6x6-open.png")
        compose.onNodeWithTag("warehouseToggle").performClick()
        assertEquals(closed, compose.onNodeWithTag("mergeBoard").fetchSemanticsNode().boundsInRoot)
        screenshot("merge-board-6x6-closed.png")
    }

    @Test fun closedWarehouseIconAcceptsLongPressedFieldDecoration() {
        val item = GardenDecoration("Birdhouse", GardenAppearance(120, 1))
        val garden = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }).copy(field = GardenField().place(0, item, FieldPosition(-100f, -150f)))
        showGarden(garden, play = false, openWarehouse = false)
        dragAcross(fieldPoint(-100f, -150f, 30f), rootPoint("warehouseToggle"), hold = true)
        compose.onNodeWithTag("warehouseSlot0").assertDoesNotExist()
        compose.runOnIdle {
            assertNull(model.garden.field.items[0])
            assertEquals(item, model.garden.warehouse[0])
            assertNull(model.selection)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun rabbitTapShowsTemporaryGreetingWhileFieldTapsPreserveItemsAndPlacement() {
        val before = withFieldPlant()
        showGarden(before, play = false, openWarehouse = false)
        waitForRenderedGarden()
        val rabbit = fieldPoint(0f, 205f, 45f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(rabbit) }
        compose.onNodeWithTag("rabbitGreeting").assertIsDisplayed()
        compose.runOnIdle { assertEquals(before, model.garden) }
        compose.mainClock.advanceTimeBy(2600)
        compose.onNodeWithTag("rabbitGreeting").assertDoesNotExist()
        val plant = fieldPoint(-100f, -150f, 10f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(plant) }
        compose.runOnIdle {
            assertEquals(GardenLocation.Field(0), model.selection)
            assertEquals(before, model.garden)
        }
        compose.onNodeWithTag("rabbitGreeting").assertDoesNotExist()
        // Camera movement and held object movement must not count as rabbit taps.
        dragAcross(rabbit, rabbit + Offset(70f, 0f))
        compose.onNodeWithTag("rabbitGreeting").assertDoesNotExist()
        compose.runOnIdle { assertEquals(before, model.garden) }
    }

    @Test fun occupiedBoardTapAnimatesWithoutSpendingResourcesAndEmptyTapStillPlants() {
        val before = MergeGarden(plots = List(36) { if (it == 0) 1 else 0 }, coins = 20)
        showGarden(before, openWarehouse = false)
        val first = point(0)
        compose.onNodeWithTag("mergeBoard").performTouchInput { click(first) }
        compose.runOnIdle {
            assertEquals(0, model.tappedBoardIndex); assertEquals(1, model.boardTapEvent)
            assertEquals(before, model.garden)
        }
        compose.onNodeWithTag("mergeCell0").performClick()
        compose.runOnIdle { assertEquals(2, model.boardTapEvent) }
        compose.onNodeWithTag("mergeCell1").performClick()
        compose.runOnIdle { assertEquals(15L, model.garden.coins); assertEquals(MergeGarden.SEED, model.garden.plots[1]) }
    }

    @Test fun lampsRenderAtNightOnGroundAndTabletop() {
        com.example.chatagent.platform.rendering3d.scene.GardenSceneTime.setPreviewHour(20f)
        val field = GardenField().place(0, GardenDecoration("StumpTable"), FieldPosition(-150f, -100f))
            .place(1, GardenDecoration("GardenLantern"), FieldPosition(-130f, -100f))
            .place(2, GardenDecoration("FlowerLamp"), FieldPosition(130f, -100f))
        assertEquals(0, field.supports[1])
        showGarden(MergeGarden(field = field), play = false, openWarehouse = false)
        waitForRenderedGarden(requireHouse = true)
        android.os.SystemClock.sleep(1200)
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        screenshot("garden-lamps-night.png")
        compose.runOnIdle { assertEquals(field, model.garden.field) }
    }

    @Test fun tabletopDragRendersAtHeightAndMovesStoresWithTable() {
        val table = GardenDecoration("StumpTable")
        val prop = GardenDecoration("AppleBasket")
        val center = FieldPosition(-100f, -150f)
        showGarden(MergeGarden(field = GardenField().place(0, table, center),
            warehouse = List(12) { if (it == 0) prop else null }), play = false)
        waitForRenderedGarden(requireHouse = true)
        val height = GardenTabletop.height(table) +
            com.example.chatagent.platform.rendering3d.scene.HomeGardenSurface.height(center.x, center.z) -
            com.example.chatagent.platform.rendering3d.scene.HomeGardenSurface.height(-80f, -150f)
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-80f, -150f, height))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(prop, model.garden.field.items[1])
            assertEquals(0, model.garden.field.supports[1])
            assertEquals(-80f, model.garden.field.positions[1].x, .3f)
            assertEquals(-150f, model.garden.field.positions[1].z, .3f)
            assertEquals(model.garden, createModel().garden)
        }
        compose.onNodeWithContentDescription("창고 접기").performClick()
        // Pick the elevated prop itself, proving native hit bounds follow its rendered height.
        val body = fieldPoint(-80f, -150f, height + 15f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(body); advanceEventTime(650); moveTo(body, delayMillis = 1); up()
        }
        compose.runOnIdle { assertEquals(1, model.editingField) }
        compose.onNodeWithText("취소").performClick()
        // Filament renders independently of Compose's idle clock.
        android.os.SystemClock.sleep(500)
        screenshot("tabletop-prop.png")
        compose.runOnIdle { model.toggleCamera() }
        compose.waitForIdle()
        android.os.SystemClock.sleep(500)
        screenshot("tabletop-front.png")
        val frontBody = fieldPoint(-80f, -150f, height + 15f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(frontBody); advanceEventTime(650); moveTo(frontBody, delayMillis = 1); up()
        }
        compose.runOnIdle { assertEquals(1, model.editingField) }
        compose.onNodeWithText("취소").performClick()
        compose.runOnIdle { model.toggleCamera() }
        compose.waitForIdle()
        // Grab the table stem rather than the prop resting on its top.
        dragAcross(fieldPoint(-100f, -150f, 30f), fieldPoint(70f, -150f, 30f), hold = true)
        compose.runOnIdle {
            assertTrue(model.garden.field.positions[0].x > 0f)
            assertEquals(20f, model.garden.field.positions[1].x - model.garden.field.positions[0].x, .3f)
            assertEquals(0, model.garden.field.supports[1])
        }
        val moved = model.garden.field.positions[0]
        dragAcross(fieldPoint(moved.x, moved.z, 30f), rootPoint("warehouseToggle"), hold = true)
        compose.runOnIdle {
            assertNull(model.garden.field.items[0]); assertNull(model.garden.field.items[1])
            assertEquals(table, model.garden.warehouse[0]); assertEquals(prop, model.garden.warehouse[1])
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun compactFurnitureFootprintsAllowCloseDropsAndRejectOverlappingRotation() {
        val bed = GardenDecoration("LeafNestBed")
        val before = MergeGarden(field = GardenField().place(0, bed, FieldPosition(-200f, -150f)),
            warehouse = List(12) { if (it == 0) bed else null })
        showGarden(before, play = false)
        waitForRenderedGarden(requireHouse = true)
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-55f, -150f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(bed, model.garden.field.items[1])
            assertEquals(-55f, model.garden.field.positions[1].x, .2f)
            assertEquals(model.garden, createModel().garden)
        }
        holdField(-55f, -150f)
        compose.onNodeWithTag("rotateFieldItem").performClick()
        compose.onNodeWithText("공간이 부족해요. 다른 오브젝트나 토끼와 떨어진 곳으로 옮겨주세요.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(GardenAppearance(), model.garden.field.items[1]!!.appearance) }
    }

    @Test fun enlargedFurnitureAndSwayingPlantsRenderAndRemainSelectable() {
        var field = GardenField()
        field = field.place(0, GardenDecoration("LeafNestBed"), FieldPosition(-230f, 190f))
        field = field.place(1, GardenDecoration("LowWoodenPlatform"), FieldPosition(260f, 190f))
        field = field.place(2, GardenDecoration("LogBench"), FieldPosition(0f, -450f))
        field = field.place(3, GardenDecoration("TwigShelf"), FieldPosition(270f, -200f))
        field = field.place(4, GardenPlant(5, 0, 0), FieldPosition(-250f, -200f))
        field = field.place(5, GardenPlant(5, 1, 0xFFFF88AA.toInt()), FieldPosition(0f, -70f))
        assertEquals(6, field.items.filterNotNull().size)
        val before = MergeGarden(field = field)
        showGarden(before, play = false, openWarehouse = false)
        compose.runOnIdle { model.orbitCamera(0f, 0f, .8f) }
        waitForRenderedGarden(requireHouse = true)
        screenshot("rabbit-sized-furniture.png")
        holdField(0f, -70f)
        compose.onNodeWithText("재화 수확").assertIsDisplayed()
        compose.runOnIdle { assertEquals(5, model.editingField) }
        compose.onNodeWithText("취소").performClick()
        holdField(-250f, -200f)
        compose.runOnIdle { assertEquals(4, model.editingField); assertEquals(before, model.garden) }
        compose.onNodeWithText("취소").performClick()
        holdField(-230f, 190f)
        compose.runOnIdle { assertEquals(0, model.editingField) }
        compose.onNodeWithText("창고로 보내기").performClick()
        compose.runOnIdle {
            assertNull(model.garden.field.items[0])
            assertEquals(GardenDecoration("LeafNestBed"), model.garden.warehouse[0])
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun homeSignpostIsNotSelectableInTheGameField() {
        val before = MergeGarden(field = GardenField(signpostPosition = FieldPosition(105f, 286f), signpostScalePercent = 100))
        showGarden(before, play = false, openWarehouse = false)
        waitForRenderedGarden()
        val point = fieldPoint(105f, 286f, 60f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput {
            down(point); advanceEventTime(650); up()
        }
        compose.onNodeWithText("표지판").assertDoesNotExist()
        compose.onNodeWithTag("shrinkSignpost").assertDoesNotExist()
        compose.onNodeWithText("옮기기").assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(model.editingSignpost)
            assertNull(model.selection)
            assertEquals(before, model.garden)
        }
    }

    @Test fun homeSignpostArrowsRespondToTouches() {
        var walks = 0
        var games = 0
        showGarden(play = false, openWarehouse = false,
            onStartWalk = { walks++ }, onPlayGame = { games++ })
        waitForRenderedGarden()
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithTag("signpostWalkButton").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("signpostGameButton").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("signpostWalkButton").performTouchInput { click(center) }
        compose.onNodeWithTag("signpostGameButton").performTouchInput { click(center) }
        compose.waitUntil(timeoutMillis = 10_000) { walks == 1 && games == 1 }
        compose.runOnIdle {
            assertEquals(1, walks)
            assertEquals(1, games)
        }
    }

    @Test fun expandedWarehouseClosesOnlyAfterOutsideTap() {
        showGarden(play = false)
        compose.onNodeWithTag("warehousePanel").assertIsDisplayed()
        compose.onNodeWithTag("warehouseSlot0").performTouchInput { click(center) }
        compose.onNodeWithTag("warehousePanel").assertIsDisplayed()
        compose.onNodeWithTag("mergeGardenTouch").performTouchInput { click(center) }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("warehousePanel").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("창고 펼치기").assertIsDisplayed()
    }

    @Test fun gameWarehouseClosesAfterBoardTap() {
        showGarden()
        compose.onNodeWithTag("warehousePanel").assertIsDisplayed()
        compose.onNodeWithTag("mergeCell0").performTouchInput { click(center) }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("warehousePanel").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("창고 펼치기").assertIsDisplayed()
    }

    @Test fun warehouseIconRejectsFullStorageAndCancelledDropsWithoutLosingItems() {
        val full = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { if (it == 14) 3 else 0 }, warehouse = List(12) { GardenPlant(1, 0, 0) })
        showGarden(full, openWarehouse = false)
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseToggle"))
        compose.runOnIdle { assertEquals(full, model.garden); assertTrue(model.message.startsWith("창고가 가득")) }
        compose.runOnIdle { model.transfer(GardenLocation.Warehouse(0), GardenLocation.Board(0)) }
        val before = model.garden
        dragAcross(rootPoint("mergeCell14"), rootPoint("warehouseToggle"), cancelGesture = true)
        compose.runOnIdle { assertEquals(before, model.garden) }
    }

    @Test fun longPressedSproutCanBeHarvestedForGoldAndSaved() {
        showGarden(withFieldPlant().copy(coins = 7, energy = 4), play = false)
        holdField()
        compose.onNodeWithText("재화 수확").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertNull(model.garden.field.items[0])
            assertNull(model.editingField)
            assertEquals(17L, model.garden.coins)
            assertEquals(4L, model.garden.energy)
            assertEquals(0L, model.garden.wood)
            assertEquals(0L, model.garden.flowers)
            assertEquals("수확했어요! 금화 +10", model.message)
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun shopCraftsFreeDecorationPlacesMovesAndStoresItAcrossReload() {
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 77, energy = 6, wood = 8, flowers = 9),
            play = true, openWarehouse = false)
        compose.onNodeWithText("상점").performClick()
        compose.onNodeWithTag("shopItem_AcornHouse").performClick()
        compose.onNodeWithText("나무 0 · 꽃 0").assertIsDisplayed()
        screenshot("crafting-popup.png")
        compose.onNodeWithTag("craftShopItem").performClick()
        compose.onNodeWithTag("gardenShop").assertDoesNotExist()
        compose.onNodeWithTag("decorationPlacement").assertIsDisplayed()
        compose.runOnIdle {
            assertFalse(model.isPlaying)
            assertEquals(GardenDecoration("AcornHouse"), model.garden.warehouse[0])
            assertEquals(model.garden, createModel().garden)
        }
        val destination = fieldPoint(-40f, -250f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(destination) }
        compose.onNodeWithTag("decorationPlacement").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(GardenDecoration("AcornHouse"), model.garden.field.items[0])
            assertNull(model.garden.warehouse[0])
            assertEquals(77L, model.garden.coins)
            assertEquals(6L, model.garden.energy)
            assertEquals(8L, model.garden.wood)
            assertEquals(9L, model.garden.flowers)
            assertEquals(model.garden, createModel().garden)
        }
        // Native hit testing must include catalog models, even though their plant level is zero.
        holdField(-40f, -250f)
        compose.onNodeWithText("재화 수확").assertDoesNotExist()
        compose.onNodeWithText("옮기기").performClick()
        val moved = fieldPoint(40f, -280f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(moved) }
        compose.runOnIdle { assertEquals(40f, model.garden.field.positions[0].x, .2f) }
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        waitForRenderedGarden(requireHouse = true)
        screenshot("crafted-field.png")
        compose.onNodeWithContentDescription("위에서 보는 시점으로 전환").performClick()
        holdField(40f, -280f)
        compose.onNodeWithText("창고로 보내기").performClick()
        compose.onNodeWithContentDescription("창고 펼치기").performClick()
        compose.onNodeWithTag("warehouseSlot0").assertContentDescriptionEquals("도토리 집")
        compose.runOnIdle {
            assertNull(model.garden.field.items[0])
            assertEquals(GardenDecoration("AcornHouse"), model.garden.warehouse[0])
            assertEquals(model.garden, createModel().garden)
        }
        // The warehouse thumbnail also supports dragging back into the field.
        dragAcross(rootPoint("warehouseSlot0"), fieldPoint(-40f, -260f))
        compose.runOnIdle {
            assertNull(model.garden.warehouse[0])
            assertEquals(GardenDecoration("AcornHouse"), model.garden.field.items[0])
            assertEquals(-40f, model.garden.field.positions[0].x, .2f)
        }
    }

    @Test fun rejectedCraftPlacementCanBeCancelledAndKeepsTheItemInStorage() {
        showGarden(MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }), play = false, openWarehouse = false)
        compose.onNodeWithText("상점").performClick()
        compose.onNodeWithTag("shopItem_Cottage").performClick()
        compose.onNodeWithTag("craftShopItem").performClick()
        val rabbit = fieldPoint(0f, 205f)
        compose.onNodeWithTag("gardenDragSurface").performTouchInput { click(rabbit) }
        compose.onNodeWithText("토끼 자리와 겹쳐요. 토끼에서 조금 더 떨어진 곳에 놓아주세요.").assertIsDisplayed()
        compose.onNodeWithText("창고 보관").performClick()
        compose.onNodeWithTag("decorationPlacement").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(model.garden.field.items.all { it == null })
            assertEquals(GardenDecoration("Cottage"), model.garden.warehouse[0])
            assertEquals(model.garden, createModel().garden)
        }
    }

    @Test fun fullWarehouseDisablesCraftingWithoutChangingItemsOrResources() {
        val full = MergeGarden(warehouse = List(12) { GardenPlant(1, 0, 0) }, wood = 100, flowers = 200)
        showGarden(full, play = false, openWarehouse = false)
        compose.onNodeWithText("상점").performClick()
        compose.onNodeWithTag("shopItem_AcornHouse").performClick()
        compose.onNodeWithTag("craftShopItem").assertIsNotEnabled()
        compose.onNodeWithText("창고에 빈 칸을 만든 뒤 제작해주세요.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(full, model.garden) }
    }

    @Test fun frontViewDragsAnObjectsBodyBackAndForwardAndCancellationKeepsItsPosition() {
        val original = FieldPosition(-40f, -250f)
        val garden = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }).craft("AcornHouse")
            .placeInField(GardenLocation.Warehouse(0), original)
        showGarden(garden, play = false, openWarehouse = false)
        val sceneBounds = compose.onNodeWithTag("mergeGardenTouch").fetchSemanticsNode().boundsInRoot
        val headerBounds = compose.onNodeWithTag("gardenHeader").fetchSemanticsNode().boundsInRoot
        assertEquals(sceneBounds.top, headerBounds.top, 1f)
        assertTrue(sceneBounds.contains(headerBounds.center))
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        val body = fieldPoint(original.x, original.z, 180f)
        dragAcross(body, body + Offset(0f, -100f), hold = true)
        var behind = original
        compose.runOnIdle {
            behind = model.garden.field.positions[0]
            assertEquals(original.x, behind.x, .1f)
            assertTrue(behind.z < original.z - 40f)
            assertTrue(behind.z > original.z - 100f)
            assertEquals(model.garden, createModel().garden)
        }
        val bodyBehind = fieldPoint(behind.x, behind.z, 180f)
        dragAcross(bodyBehind, bodyBehind + Offset(0f, 100f), hold = true)
        compose.runOnIdle {
            assertEquals(original.x, model.garden.field.positions[0].x, .1f)
            assertEquals(original.z, model.garden.field.positions[0].z, .1f)
        }
        val restored = model.garden
        dragAcross(body, body + Offset(0f, -100f), cancelGesture = true, hold = true)
        compose.runOnIdle { assertEquals(restored, model.garden) }
    }

    @Test fun frontViewCanDragPastTheOldBackBoundaryAndShowsNearAndFarDecorations() {
        val original = FieldPosition(-40f, -550f)
        val house = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }).craft("AcornHouse")
            .placeInField(GardenLocation.Warehouse(0), original)
        // Keep the draggable house visible instead of obscuring it with another full-size house.
        val garden = house.copy(field = house.field
            .place(1, GardenPlant(6, MergeGarden.GRASS, 0), FieldPosition(142f, -80f))
            .place(2, GardenPlant(5, MergeGarden.TULIP, 0xFFFF99AA.toInt()), FieldPosition(-210f, -50f))
            .place(3, GardenDecoration("LogBench"), FieldPosition(-160f, 180f)))
        showGarden(garden, play = false, openWarehouse = false)
        compose.onNodeWithContentDescription("정면 시점으로 전환").performClick()
        val body = fieldPoint(original.x, original.z, 180f)
        dragAcross(body, body + Offset(0f, -240f), hold = true)
        compose.runOnIdle {
            assertEquals(original.x, model.garden.field.positions[0].x, .1f)
            assertTrue(model.garden.field.positions[0].z < original.z - 100f)
            assertEquals(model.garden, createModel().garden)
        }
        val behind = model.garden.field.positions[0]
        val fartherBody = fieldPoint(behind.x, behind.z, 180f)
        dragAcross(fartherBody, fartherBody + Offset(0f, -400f), hold = true)
        compose.runOnIdle {
            assertTrue(model.garden.field.positions[0].z < -700f)
            assertEquals(model.garden, createModel().garden)
        }
        // Wait for the tan house, not just the asynchronous scene's initial ground frame.
        val farScreen = fieldPoint(model.garden.field.positions[0].x, model.garden.field.positions[0].z, 260f)
        val root = compose.onNodeWithTag("gardenDragSurface").fetchSemanticsNode().boundsInRoot.topLeft
        compose.waitUntil(timeoutMillis = 20_000) {
            val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            val x = (root.x + farScreen.x).toInt().coerceIn(0, bitmap.width - 1)
            val y = (root.y + farScreen.y).toInt().coerceIn(0, bitmap.height - 1)
            var tan = 0
            for (px in (x - 50).coerceAtLeast(0)..(x + 50).coerceAtMost(bitmap.width - 1) step 5) {
                for (py in (y - 50).coerceAtLeast(0)..(y + 50).coerceAtMost(bitmap.height - 1) step 5) {
                    val pixel = bitmap.getPixel(px, py)
                    if (android.graphics.Color.red(pixel) > android.graphics.Color.green(pixel) * 1.03f &&
                        android.graphics.Color.green(pixel) > android.graphics.Color.blue(pixel) * 1.1f) tan++
                }
            }
            bitmap.recycle()
            tan > 10
        }
        screenshot("garden-perspective-front.png")
    }

}
