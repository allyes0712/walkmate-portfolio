package com.example.chatagent.feature.home.presentation

import com.example.chatagent.feature.game.presentation.GardenDragLayout

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.example.chatagent.capability.garden.scene.GardenScene
import com.example.chatagent.feature.game.domain.GardenLocation

/** Connects home controls to the garden surface retained by the app's tab host. */
class GardenHomeBinding internal constructor(val scene: GardenScene) {
    internal val layout = GardenDragLayout()
    internal var dragged: GardenLocation? by mutableStateOf(null)
    internal var characterHead: Offset? by mutableStateOf(null)
    internal var signpostCenters: SignpostActionCenters? by mutableStateOf(null)
    internal var onCharacterTap: () -> Unit = {}
}
