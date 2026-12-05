package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.GardenPlant
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.platform.rendering3d.scene.GardenFlowerColor

/** Asset-based icons shared by the board, warehouse, flower bed and drag previews. */
@Composable
internal fun GardenPlantIcon(plant: GardenPlant, modifier: Modifier = Modifier, anchorAtStem: Boolean = false) {
    val asset = when {
        plant.level == MergeGarden.SEED -> "seed"
        plant.level <= 2 -> "sprout"
        plant.kind == MergeGarden.GRASS -> if (plant.level < 5) "bush" else "tree"
        plant.kind == MergeGarden.DAISY -> "daisy"
        else -> "tulip"
    }
    val scale = when {
        plant.level == 1 -> .6f
        plant.level == 3 -> .65f
        plant.kind != MergeGarden.GRASS && plant.level == 4 -> .85f
        plant.kind == MergeGarden.GRASS && plant.level == 5 -> .75f
        else -> 1f
    }
    val tint = when {
        plant.level == MergeGarden.SEED -> Color(0xFF93663F)
        plant.level <= 2 -> Color(0xFFA8CC7D)
        plant.kind == MergeGarden.GRASS -> Color(0xFF568D50)
        plant.color == 0 -> Color(0xFFFFD785)
        else -> Color(GardenFlowerColor.petalTint(plant.color))
    }
    val iconModifier = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
        if (anchorAtStem) transformOrigin = TransformOrigin(.5f, if (plant.level <= 2) .78f else .88f)
    }
    if (asset == "daisy" || asset == "tulip") {
        val base = rememberPreviewBitmap("icons/flower_layers/${asset}_base.png")
        val petals = rememberPreviewBitmap("icons/flower_layers/${asset}_petals.png")
        Box(iconModifier) {
            // Wait for both layers so a partially loaded flower never flashes on screen.
            if (base != null && petals != null) {
                if (tint == Color.White) {
                    // Outline the petal asset's alpha silhouette, keeping the interior white.
                    whitePetalOutlineOffsets.forEach { offset ->
                        Image(petals, contentDescription = null,
                            modifier = Modifier.matchParentSize().offset(offset.x.dp, offset.y.dp),
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(Color(0xFFCDD2D0)))
                    }
                }
                Image(petals, contentDescription = null, modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(tint))
                // Keep the original stem, leaves and flower center colors above the petals.
                Image(base, contentDescription = null, modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Fit)
            }
        }
        return
    }
    val bitmap = rememberPreviewBitmap("icons/game/$asset.png")
    bitmap?.let {
        Image(it, contentDescription = null,
            modifier = iconModifier,
            contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(tint))
    }
}

private val whitePetalOutlineOffsets = listOf(
    Offset(-1f, 0f), Offset(1f, 0f), Offset(0f, -1f), Offset(0f, 1f),
    Offset(-.7f, -.7f), Offset(.7f, -.7f), Offset(-.7f, .7f), Offset(.7f, .7f)
)
