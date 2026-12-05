package com.example.chatagent.feature.game.domain

import kotlin.math.hypot
import com.example.chatagent.platform.rendering3d.scene.GardenSignpostLayout

/** Portable item identity, including a seed's absolute germination deadline. */
data class GardenPlant(val level: Int, val kind: Int, val color: Int, val sproutsAtMillis: Long = 0,
    override val appearance: GardenAppearance = GardenAppearance()) : GardenItem {
    init {
        require(kind in MergeGarden.GRASS..MergeGarden.TULIP)
        require(level == MergeGarden.SEED || level in 1..MergeGarden.maxLevel(kind))
        require(color == 0 || color ushr 24 == 255)
        require(if (level == MergeGarden.SEED) sproutsAtMillis > 0 else sproutsAtMillis == 0L)
    }
    val harvestReward get() = GardenEconomy.harvestReward(level, kind)
    override val canHarvest get() = harvestReward.available
    override fun grow(now: Long) = if (level == MergeGarden.SEED && now >= sproutsAtMillis) copy(level = 1, sproutsAtMillis = 0) else this
    fun canMergeInto(other: GardenPlant) = level > 0 && level == other.level && level < MergeGarden.maxLevel(other.kind) &&
        (level <= 2 || (kind == other.kind && (kind == MergeGarden.GRASS || color == other.color)))
}

data class FieldPosition(val x: Float, val z: Float) {
    init { require(x.isFinite() && z.isFinite()) }
    fun distanceTo(other: FieldPosition) = hypot(x - other.x, z - other.z)
}

/** Compact ground footprints allow close placement without changing rendered model sizes. */
object GardenPlacement {
    // World-space bounds belong to the field, not the phone's current camera viewport.
    const val HALF_WIDTH = 2_000f
    const val BACK = -3_000f
    const val FRONT = 2_000f
    const val GAP = 2f
    val rabbit = FieldPosition(0f, 205f)
    val signpost = FieldPosition(GardenSignpostLayout.X, GardenSignpostLayout.Z)
    val rabbitFootprint = GardenFootprint.Box(34f, 52f)
    fun overlapsSignpost(item: GardenItem, position: FieldPosition, signpostPosition: FieldPosition = signpost,
        signpostRadius: Float = GardenSignpostLayout.RADIUS * GardenSignpostLayout.DEFAULT_SCALE_PERCENT / 100f): Boolean =
        footprint(item).overlaps(position, GardenFootprint.Circle(signpostRadius), signpostPosition)

    fun footprint(item: GardenItem): GardenFootprint {
        val scale = item.appearance.scale
        return when (item) {
            is GardenDecoration -> {
                if (item.spec.category == GardenShopCategory.PLANT) GardenFootprint.Circle(item.spec.radius * .7f * scale)
                else {
                    val width = item.spec.modelWidth * .45f * scale
                    val depth = item.spec.modelDepth * .45f * scale
                    if (item.appearance.quarterTurns % 2 == 0) GardenFootprint.Box(width, depth)
                    else GardenFootprint.Box(depth, width)
                }
            }
            is GardenPlant -> GardenFootprint.Circle(plantRadius(item) * scale * when {
                item.level <= 2 -> .8f
                item.kind != MergeGarden.GRASS -> .7f
                item.level >= 5 -> .55f
                else -> .65f
            })
        }
    }

    /** Bounding radius for diagnostics; collision tests use the actual footprint shape. */
    fun radius(item: GardenItem): Float = when (val shape = footprint(item)) {
        is GardenFootprint.Circle -> shape.radius
        is GardenFootprint.Box -> hypot(shape.halfWidth, shape.halfDepth)
    }
    private fun plantRadius(plant: GardenPlant): Float {
        // XZ dimensions of scene_scale exports; seeds reserve the first sprout's footprint.
        val (width, depth) = when {
            plant.level <= 2 -> .199080f to .193525f
            plant.kind == MergeGarden.DAISY -> .358774f to .218784f
            plant.kind == MergeGarden.TULIP -> .202325f to .190694f
            plant.level >= 5 -> 3.155875f to 2.286164f
            else -> .711941f to .593180f
        }
        return hypot(width, depth) * com.example.chatagent.platform.rendering3d.scene.GardenModelScale.WORLD_UNITS_PER_METER / 2f
    }
    fun legacyPosition(index: Int): FieldPosition = if (index < 36)
        FieldPosition((index % 6 - 2.5f) * 92f, (index / 6 - 2.5f) * 92f - 128f)
        else FieldPosition(if ((index - 36) % 2 == 0) -138f else 138f, 194f + (index - 36) / 2 * 92f)
}

data class GardenField(
    val items: List<GardenItem?> = List(CAPACITY) { null },
    val positions: List<FieldPosition> = List(CAPACITY, GardenPlacement::legacyPosition),
    val signpostPosition: FieldPosition = GardenPlacement.signpost,
    val signpostScalePercent: Int = GardenSignpostLayout.DEFAULT_SCALE_PERCENT,
    val supports: List<Int> = List(CAPACITY) { -1 }
) {
    // Free placement capacity is independent of the square merge board.
    companion object { const val CAPACITY = 40 }
    init { require(items.size == CAPACITY && positions.size == items.size) }
    init { require(signpostScalePercent in 50..150 && signpostScalePercent % 10 == 0) }
    init { require(supports.size == CAPACITY && supports.all { it in -1 until CAPACITY }) }
    val supportHeights get() = supports.map { if (it >= 0) GardenTabletop.height(items[it]) else 0f }.toFloatArray()
    val tableHeights get() = items.map(GardenTabletop::height).toFloatArray()
    val tableRadii get() = items.map(GardenTabletop::radius).toFloatArray()
    val signpostScale get() = signpostScalePercent / 100f
    val signpostRadius get() = GardenSignpostLayout.RADIUS * signpostScale
    val decorationPaths get() = items.map { (it as? GardenDecoration)?.spec?.modelAsset }.toTypedArray()
    val scales get() = items.map { it?.appearance?.scale ?: 1f }.toFloatArray()
    val yawDegrees get() = items.map { it?.appearance?.yawDegrees ?: 0f }.toFloatArray()
    val plots get() = items.map { (it as? GardenPlant)?.level ?: 0 }
    val kinds get() = items.map { (it as? GardenPlant)?.kind ?: MergeGarden.GRASS }
    val colors get() = items.map { (it as? GardenPlant)?.color ?: 0 }

    fun canPlace(plant: GardenItem, position: FieldPosition, ignoredIndex: Int = -1,
        support: Int = supportAt(plant, position, ignoredIndex)): Boolean {
        if (!canPlaceAt(plant, position, ignoredIndex, support)) return false
        if (ignoredIndex !in items.indices || childrenOf(ignoredIndex).isEmpty()) return true
        val candidate = withPlacement(ignoredIndex, plant, position, support)
        return candidate.childrenOf(ignoredIndex).all(candidate::isValidPlacement)
    }

    fun isValidSignpostPosition(position: FieldPosition): Boolean {
        val footprint = GardenFootprint.Circle(signpostRadius)
        return footprint.fitsWithinField(position) &&
            !footprint.overlaps(position, GardenPlacement.rabbitFootprint, GardenPlacement.rabbit)
    }

    fun canPlaceSignpost(position: FieldPosition): Boolean {
        val footprint = GardenFootprint.Circle(signpostRadius)
        return isValidSignpostPosition(position) &&
            items.indices.all { i -> supports[i] >= 0 || items[i]?.let {
                !footprint.overlaps(position, GardenPlacement.footprint(it), positions[i])
            } != false }
    }

    fun resizeSignpost(scalePercent: Int): GardenField {
        if (scalePercent !in 50..150 || scalePercent % 10 != 0) return this
        val resized = copy(signpostScalePercent = scalePercent)
        return if (resized.canPlaceSignpost(signpostPosition)) resized else this
    }

    fun moveSignpost(position: FieldPosition): GardenField =
        if (canPlaceSignpost(position)) copy(signpostPosition = position) else this

    fun place(index: Int, plant: GardenItem, position: FieldPosition,
        support: Int = supportAt(plant, position, index)): GardenField {
        if (index !in items.indices || !canPlace(plant, position, index, support)) return this
        return withPlacement(index, plant, position, support)
    }

    fun move(from: Int, to: Int): GardenField {
        val plant = items.getOrNull(from) ?: return this
        if (to !in items.indices || items[to] != null || !canPlace(plant, positions[to], from)) return this
        val placed = place(from, plant, positions[to])
        return placed.copy(items = placed.items.toMutableList().apply { this[to] = plant; this[from] = null },
            positions = placed.positions.toMutableList().apply { this[to] = placed.positions[from]; this[from] = positions[from] },
            supports = placed.supports.mapIndexed { i, parent -> when {
                i == from -> -1
                i == to -> placed.supports[from]
                parent == from -> to
                else -> parent
            } })
    }

    /** Used only to migrate crowded grid saves; normal placement never snaps to these candidates. */
    fun nearestFreePosition(plant: GardenItem, preferred: FieldPosition): FieldPosition? {
        if (canPlace(plant, preferred)) return preferred
        return sequence {
            for (x in -GardenPlacement.HALF_WIDTH.toInt()..GardenPlacement.HALF_WIDTH.toInt() step 12)
                for (z in GardenPlacement.BACK.toInt()..GardenPlacement.FRONT.toInt() step 12)
                    yield(FieldPosition(x.toFloat(), z.toFloat()))
        }.filter { canPlace(plant, it) }.minByOrNull { it.distanceTo(preferred) }
    }
}
