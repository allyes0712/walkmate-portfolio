package com.example.chatagent.feature.game.presentation

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatagent.designsystem.theme.AppAccentColor
import com.example.chatagent.feature.game.application.GardenSession
import com.example.chatagent.feature.game.data.GardenGamePreferences
import com.example.chatagent.feature.game.data.SharedPreferencesGardenProgressStore
import com.example.chatagent.feature.game.domain.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MergeGardenViewModel @JvmOverloads constructor(
    application: Application,
    private val session: GardenSession = GardenSession(SharedPreferencesGardenProgressStore(application))
) : AndroidViewModel(application) {
    // 홈과 게임이 같은 ViewModel을 사용하므로 설정을 바꾸면 두 화면이 같은 값을 읽는다.
    private val gamePreferences = GardenGamePreferences(application)
    var gameHapticsEnabled by mutableStateOf(gamePreferences.hapticsEnabled)
        private set

    fun toggleGameHaptics() {
        val enabled = !gameHapticsEnabled
        gamePreferences.hapticsEnabled = enabled
        gameHapticsEnabled = enabled
    }

    var tappedBoardIndex by mutableStateOf<Int?>(null)
        private set
    var boardTapEvent by mutableIntStateOf(0)
        private set
    var gameHapticEvent by mutableIntStateOf(0)
        private set
    var garden by mutableStateOf(session.garden)
        private set
    var selection by mutableStateOf<GardenLocation?>(null)
        private set
    var camera by mutableStateOf(GardenCameraView())
        private set
    var editingField by mutableStateOf<Int?>(null)
        private set
    var editingSignpost by mutableStateOf(false)
        private set
    var movingSignpost by mutableStateOf(false)
        private set
    var movingField by mutableStateOf<Int?>(null)
        private set
    var fieldEditError by mutableStateOf<String?>(null)
        private set
    val selectedPlot get() = (selection as? GardenLocation.Board)?.index
    val selectedField get() = (selection as? GardenLocation.Field)?.index
    var message by mutableStateOf("식물을 창고에 넣고, 원하는 화면에서 꺼내 배치해보세요.")
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var placementError by mutableStateOf<String?>(null)
        private set

    fun purchaseResource(resource: GardenResource): Boolean {
        return try {
            garden = session.updateGarden { GardenResourceShop.purchase(it, resource) }
            message = "${resource.label} ${GardenResourceShop.PACK_AMOUNT}개를 구매했어요."
            true
        } catch (error: Exception) {
            message = error.message ?: "재화를 구매하지 못했습니다."
            false
        }
    }

    fun craft(catalogId: String): Boolean {
        val slot = garden.warehouse.indexOfFirst { it == null }
        val next = garden.craft(catalogId)
        if (next == garden) return false
        save(next)
        closeGame()
        selection = GardenLocation.Warehouse(slot)
        placementError = null
        return true
    }

    fun plantFlower(warehouseIndex: Int, bedIndex: Int): Boolean {
        garden = session.refreshGrowth()
        val source = garden.warehouse.getOrNull(warehouseIndex) as? GardenPlant
        if (source == null || source.kind == MergeGarden.GRASS || bedIndex !in garden.flowerBed.slots.indices) return false
        val next = garden.plantInFlowerBed(warehouseIndex, bedIndex, System.currentTimeMillis())
        if (next == garden) return false
        save(next)
        gameHapticEvent++
        message = "꽃밭에 심었어요. 시간이 지나면 최종 단계까지 자라요."
        return true
    }

    fun storeFlowerInBed(source: GardenLocation): Boolean {
        val plant = garden.itemAt(source) as? GardenPlant ?: return false
        if (plant.kind == MergeGarden.GRASS) return false
        val next = garden.plantInFirstEmptyFlowerBed(source, System.currentTimeMillis())
        if (next == garden) {
            message = "꽃밭이 가득 찼어요. 꽃은 원래 자리에 있어요."
            return false
        }
        save(next)
        gameHapticEvent++
        selection = null
        message = "꽃밭에 심었어요."
        return true
    }

    fun storeFlower(bedIndex: Int, warehouseIndex: Int? = null): Boolean {
        garden = session.refreshGrowth()
        if (garden.flowerBed.slots.getOrNull(bedIndex) == null) return false
        if (warehouseIndex == null && garden.warehouse.none { it == null }) { message = "창고가 가득 찼어요. 빈 칸을 만들어주세요."; return false }
        if (warehouseIndex != null) {
            if (warehouseIndex !in garden.warehouse.indices) return false
            val displaced = garden.warehouse[warehouseIndex]
            if (displaced != null && (displaced !is GardenPlant || displaced.kind == MergeGarden.GRASS)) return false
        }
        val next = garden.storeFlowerBedPlant(bedIndex, System.currentTimeMillis(), warehouseIndex)
        if (next == garden) return false
        save(next)
        gameHapticEvent++
        message = "꽃을 창고에 보관했어요. 머지와 정원에서 사용할 수 있어요."
        return true
    }

    fun moveFlower(source: Int, target: Int): Boolean {
        garden = session.refreshGrowth()
        if (garden.flowerBed.slots.getOrNull(source) == null || target !in garden.flowerBed.slots.indices || source == target) return false
        val next = garden.moveFlowerBedPlant(source, target, System.currentTimeMillis())
        if (next == garden) return false
        save(next)
        gameHapticEvent++
        message = "꽃을 옮겼어요. 다 자란 같은 종류를 상하좌우로 붙여 교배해보세요."
        return true
    }

    fun keepInWarehouse() { selection = null; placementError = null }

    init {
        viewModelScope.launch {
            while (isActive) { garden = session.refreshGrowth(); delay(250) }
        }
    }

    suspend fun collectWalkRewards(walks: Flow<List<RewardableWalk>>) {
        walks.collect { updateRewardMessage(session.settleWalkHistory(it)) }
    }

    fun creditWalkRewards(rewards: List<WalkReward>) {
        updateRewardMessage(session.settleWalkRewards(rewards))
    }

    private fun updateRewardMessage(credited: WalkRewardAmount) {
        garden = session.garden
        // 초기 잔액 복원과 신규 지급을 구분한 도메인 결과를 그대로 표시한다.
        if (credited.coins > 0 || credited.energy > 0) {
            message = "산책 보상 · 금화 +${credited.coins} · 에너지 +${credited.energy}"
        }
    }

    fun beginTransfer(source: GardenLocation): Boolean {
        if (source != GardenLocation.Signpost && garden.itemAt(source) == null) return false
        selection = source
        return true
    }

    fun transfer(source: GardenLocation, target: GardenLocation): Boolean {
        val sourceItem = garden.itemAt(source)
        val targetItem = garden.itemAt(target)
        val next = garden.transfer(source, target)
        if (next == garden) {
            val sourcePlant = garden.itemAt(source) as? GardenPlant
            val targetPlant = garden.itemAt(target) as? GardenPlant
            val required = if (target is GardenLocation.Board && sourcePlant != null && targetPlant != null && sourcePlant.canMergeInto(targetPlant))
                GardenEconomy.mergeEnergyCost(sourcePlant.level) else null
            message = if (required != null && garden.energy < required)
                "합성하려면 에너지 ${required}이 필요해요." else "놓을 수 없는 칸이에요. 원래 자리에 돌아갑니다."
            return false
        }
        val spentEnergy = garden.energy - next.energy
        val merged = spentEnergy > 0
        val swapped = targetItem != null && next.itemAt(source) == targetItem && next.itemAt(target) == sourceItem
        save(next)
        if (sourceItem is GardenPlant) gameHapticEvent++
        selection = target
        dismissFieldActions()
        message = if (merged) "합쳤어요! 에너지 −$spentEnergy" else if (swapped) "서로 자리를 바꿨어요." else when (target) {
            is GardenLocation.Warehouse -> "창고에 보관했어요. 게임과 들판에서 함께 사용할 수 있어요."
            else -> "머지판에 배치했어요."
        }
        return true
    }

    fun placeInField(source: GardenLocation, position: FieldPosition): Boolean {
        if (!garden.canPlaceInField(source, position)) {
            val item = garden.itemAt(source)
            val shape = item?.let(GardenPlacement::footprint)
            placementError = when {
                source !is GardenLocation.Field && source != GardenLocation.Signpost && garden.field.items.all { it != null } ->
                    "들판에 보관할 수 있는 40개를 모두 배치했어요."
                shape != null && !shape.fitsWithinField(position) ->
                    "보이는 땅이어도 배치 범위 밖이에요. 조금 더 안쪽에 놓아주세요."
                shape != null && shape.overlaps(position, GardenPlacement.rabbitFootprint, GardenPlacement.rabbit) ->
                    "토끼 자리와 겹쳐요. 토끼에서 조금 더 떨어진 곳에 놓아주세요."
                GardenTabletop.accepts(item) -> "겹치지 않는 땅이나 소품이 들어가는 넓은 상판 안에 놓아주세요."
                else -> "다른 오브젝트와 겹치지 않는 들판 안을 눌러주세요."
            }
            message = requireNotNull(placementError)
            return false
        }
        val target = (source as? GardenLocation.Field)?.index ?: garden.field.items.indexOfFirst { it == null }
        save(garden.placeInField(source, position))
        selection = if (source == GardenLocation.Signpost) GardenLocation.Signpost else GardenLocation.Field(target)
        placementError = null
        dismissFieldActions()
        message = "들판에 배치했어요. 홈에도 같은 위치로 반영돼요."
        return true
    }

    fun select(location: GardenLocation) {
        if (isPlaying && location is GardenLocation.Board && garden.itemAt(location) != null) {
            tappedBoardIndex = location.index
            boardTapEvent++
        }
        if (isPlaying && location is GardenLocation.Board && garden.plots.getOrNull(location.index) == 0) {
            plantSeed(location.index)
            return
        }
        val from = selection
        if (from == location) { selection = null; return }
        if (from != null && location !is GardenLocation.Field && transfer(from, location)) return
        selection = location.takeIf { garden.itemAt(it) != null }
    }
    fun tapPlot(index: Int) = select(if (isPlaying) GardenLocation.Board(index) else GardenLocation.Field(index))
    fun tapField(position: FieldPosition, hitIndex: Int) {
        val selected = selection
        if (selected == GardenLocation.Signpost && movingSignpost) {
            placeInField(selected, position)
            return
        }
        if ((selected is GardenLocation.Warehouse && garden.itemAt(selected) is GardenDecoration) ||
            (selected is GardenLocation.Field && movingField == selected.index)) {
            placeInField(selected, position)
        } else if (hitIndex >= 0) {
            dismissFieldActions()
            select(GardenLocation.Field(hitIndex))
        } else if (selected is GardenLocation.Warehouse || (selected is GardenLocation.Field && movingField == selected.index)) {
            placeInField(selected, position)
        } else { selection = null; dismissFieldActions() }
    }
    fun showSignpostActions() {
        dismissFieldActions()
        selection = GardenLocation.Signpost
        editingSignpost = true
    }
    fun resizeSelectedSignpost(delta: Int) {
        if (!editingSignpost || (delta != -10 && delta != 10)) return
        val percent = (garden.field.signpostScalePercent + delta).coerceIn(50, 150)
        if (percent == garden.field.signpostScalePercent) return
        val resized = garden.field.resizeSignpost(percent)
        if (resized == garden.field) {
            fieldEditError = "공간이 부족해요. 다른 오브젝트나 토끼와 떨어진 곳으로 옮겨주세요."
        } else {
            save(garden.copy(field = resized))
            fieldEditError = null
        }
    }
    fun moveSelectedSignpost() {
        editingSignpost = false
        movingSignpost = true
    }
    fun showFieldActions(index: Int) {
        if (garden.field.items.getOrNull(index) == null) return
        dismissFieldActions()
        selection = GardenLocation.Field(index)
        editingField = index
        fieldEditError = null
        movingField = null
        message = "꾹 누른 채 드래그해 옮기거나, 창고로 보내기를 눌러주세요."
    }
    fun moveSelectedField() {
        val index = editingField ?: return
        movingField = index
        editingField = null
        fieldEditError = null
        message = "원하는 빈자리를 누르거나 식물을 드래그해 옮겨주세요."
    }
    fun returnSelectedFieldToWarehouse() {
        val index = editingField ?: return
        storeInWarehouse(GardenLocation.Field(index))
    }

    fun sellSelectedField() {
        val index = editingField ?: return
        val item = garden.field.items.getOrNull(index) as? GardenDecoration ?: return
        val next = garden.sellFieldDecoration(index)
        if (next == garden) {
            fieldEditError = "테이블 위 소품을 보관하려면 창고에 빈 칸 ${garden.field.childrenOf(index).size}개가 필요해요."
            return
        }
        save(next)
        selection = null
        placementError = null
        dismissFieldActions()
        message = "${item.spec.name} 판매 · 나무 +${item.spec.woodCost / 2} · 꽃 +${item.spec.flowerCost / 2}"
    }

    fun storeInWarehouse(source: GardenLocation): Boolean {
        if (garden.itemAt(source) == null) return false
        // Dropping an item back on the icon simply keeps it in its existing warehouse slot.
        if (source is GardenLocation.Warehouse) {
            selection = null
            placementError = null
            dismissFieldActions()
            return true
        }
        val required = 1 + if (source is GardenLocation.Field) garden.field.childrenOf(source.index).size else 0
        if (garden.warehouse.count { it == null } < required) {
            fieldEditError = if (required == 1) "창고가 가득 찼어요. 먼저 창고에 빈 칸을 만들어주세요."
                else "함께 보관하려면 창고에 빈 칸 ${required}개가 필요해요."
            placementError = fieldEditError
            message = requireNotNull(fieldEditError)
            return false
        }
        val slot = garden.warehouse.indexOfFirst { it == null }
        if (slot < 0) { message = "창고가 가득 찼어요. 먼저 창고에 빈 칸을 만들어주세요."; return false }
        if (!transfer(source, GardenLocation.Warehouse(slot))) return false
        selection = null
        placementError = null
        return true
    }
    fun resizeSelectedField(delta: Int) {
        val item = editingField?.let { garden.field.items.getOrNull(it) } ?: return
        if (!item.canResizeInField || (delta != -10 && delta != 10)) return
        updateSelectedAppearance(item.appearance.copy(scalePercent = (item.appearance.scalePercent + delta).coerceIn(50, 150)))
    }
    fun rotateSelectedField() {
        val item = editingField?.let { garden.field.items.getOrNull(it) } ?: return
        updateSelectedAppearance(item.appearance.copy(quarterTurns = (item.appearance.quarterTurns + 1) % 4))
    }
    private fun updateSelectedAppearance(appearance: GardenAppearance) {
        val index = editingField ?: return
        val item = garden.field.items.getOrNull(index) ?: return
        if (item.appearance == appearance) return
        val next = garden.transformField(index, appearance)
        if (next == garden) {
            fieldEditError = "공간이 부족해요. 다른 오브젝트나 토끼와 떨어진 곳으로 옮겨주세요."
        } else {
            save(next)
            fieldEditError = null
        }
    }
    fun dismissFieldActions() { editingSignpost = false; movingSignpost = false; editingField = null; movingField = null; fieldEditError = null }
    fun orbitCamera(yawDelta: Float, pitchDelta: Float, zoomScale: Float = 1f) {
        if (isPlaying) return
        dismissFieldActions()
        selection = null
        camera = camera.orbit(yawDelta, pitchDelta).zoomBy(zoomScale)
    }
    fun panCamera(deltaX: Float, deltaZ: Float) {
        if (isPlaying) return
        dismissFieldActions()
        selection = null
        camera = camera.panBy(deltaX, deltaZ)
    }
    fun toggleCamera() { dismissFieldActions(); camera = camera.togglePreset() }

    fun cancelDrag() { message = "이동을 취소했어요. 식물은 원래 자리에 있어요." }

    fun plantSeed(index: Int) {
        if (garden.plots.getOrNull(index) != 0) return
        if (garden.coins < GardenEconomy.SPROUT_COST) { message = "씨앗은 ${GardenEconomy.SPROUT_COST}금화가 필요해요."; return }
        garden = session.plantSeed(index, AppAccentColor.entries.map { if (it == AppAccentColor.GREEN) 0xFFFFFFFF.toInt() else it.seed.toArgb() })
        if (garden.plots[index] != MergeGarden.SEED) return
        gameHapticEvent++
        selection = GardenLocation.Board(index)
        message = "씨앗을 심었어요! 10초 뒤 새싹이 나와요. −${GardenEconomy.SPROUT_COST} 금화"
    }

    fun harvestFlower(bedIndex: Int): Boolean {
        val next = garden.harvestFlowerBed(bedIndex, System.currentTimeMillis())
        val harvested = next.harvestedTrees > garden.harvestedTrees ||
            (garden.flowerBed.slots.getOrNull(bedIndex) != null && next.flowerBed.slots.getOrNull(bedIndex) == null)
        val gold = next.coins - garden.coins
        val flowers = next.flowers - garden.flowers
        save(next)
        if (harvested) message = when {
            gold > 0 -> "수확했어요! 금화 +$gold"
            flowers > 0 -> "수확했어요! 꽃 +$flowers"
            else -> "수확했어요."
        }
        return harvested
    }

    fun harvest() {
        val selected = editingField?.let { GardenLocation.Field(it) } ?: selection ?: return
        harvestAt(selected)
    }

    fun harvestWarehouse(index: Int) { harvestAt(GardenLocation.Warehouse(index)) }

    private fun harvestAt(selected: GardenLocation) {
        val next = when (selected) {
            is GardenLocation.Board -> garden.harvest(selected.index)
            is GardenLocation.Field -> garden.harvestField(selected.index)
            is GardenLocation.Warehouse -> garden.harvestWarehouse(selected.index)
            else -> return
        }
        if (next == garden) return
        val gold = next.coins - garden.coins
        val wood = next.wood - garden.wood
        val flowers = next.flowers - garden.flowers
        save(next)
        selection = null
        dismissFieldActions()
        message = when {
            gold > 0 -> "수확했어요! 금화 +$gold"
            wood > 0 -> "수확했어요! 나무 +$wood"
            flowers > 0 -> "수확했어요! 꽃 +$flowers"
            else -> "수확했어요."
        }
    }
    fun openGame() {
        isPlaying = true
        dismissFieldActions()
        selection = null
        message = "머지판 ↔ 창고로 드래그해 옮겨보세요. 씨앗 심기는 에너지 무료, 합성은 단계에 따라 1·2·4·8·16가 들어요."
    }
    fun closeGame() {
        isPlaying = false
        dismissFieldActions()
        selection = null
        message = "창고에서 들판으로 꺼내거나, 들판의 식물을 창고에 넣어보세요."
    }
    fun reset() {
        dismissFieldActions()
        garden = session.resetGarden()
        selection = null
        message = "들판과 창고를 초기화했어요. 산책 기록 기준 금화 ${garden.coins} · 에너지 ${garden.energy}로 다시 시작해요."
    }
    private fun save(next: MergeGarden) { garden = session.updateGarden { next } }
}
