package com.example.chatagent.feature.game.presentation

import com.example.chatagent.capability.garden.model.GardenCamera
import com.example.chatagent.capability.garden.model.GardenObjectVisual
import com.example.chatagent.capability.garden.model.GardenVisualState
import com.example.chatagent.feature.game.domain.GardenField

/** Game state flows into rendering; the rendering capability never reads game state. */
fun GardenField.toVisualState(): GardenVisualState {
    val levels = plots
    val plantKinds = kinds
    val plantColors = colors
    val paths = decorationPaths
    val objectScales = scales
    val rotations = yawDegrees
    val heights = supportHeights
    val tops = tableHeights
    val radii = tableRadii
    return GardenVisualState(
        objects = positions.mapIndexed { index, position ->
            GardenObjectVisual(
                x = position.x, z = position.z,
                level = levels[index], kind = plantKinds[index], color = plantColors[index],
                decorationPath = paths[index], scale = objectScales[index], yawDegrees = rotations[index],
                support = supports[index], supportHeight = heights[index],
                tableHeight = tops[index], tableRadius = radii[index],
            )
        },
        signpostX = signpostPosition.x,
        signpostZ = signpostPosition.z,
        signpostScale = signpostScale,
    )
}

internal fun GardenCameraView.toVisualCamera() = GardenCamera(
    yaw = yaw.toDouble(), pitch = pitch.toDouble(), zoom = zoom.toDouble(), panX = panX, panZ = panZ,
)
