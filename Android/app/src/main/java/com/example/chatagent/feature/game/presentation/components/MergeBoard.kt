package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.GardenDragLayout

@Composable
internal fun MergeBoard(garden: MergeGarden, selection: GardenLocation?, dragged: GardenLocation?,
    layout: GardenDragLayout, modifier: Modifier = Modifier, tappedIndex: Int? = null, tapEvent: Int = 0, onTap: (GardenLocation) -> Unit) {
    Column(modifier.aspectRatio(1f).testTag("mergeBoard")
        .onGloballyPositioned { layout.board = it.boundsInRoot() }) {
        repeat(MergeGarden.SIDE) { row ->
            Row(Modifier.weight(1f)) {
                repeat(MergeGarden.SIDE) { column ->
                    val index = row * MergeGarden.SIDE + column
                    if (index < MergeGarden.PLOT_COUNT) {
                        val location = GardenLocation.Board(index)
                        GardenItemSlot(garden.plantAt(index), selection == location, dragged == location,
                            "mergeCell$index", Modifier.weight(1f).fillMaxHeight(),
                            backgroundColor = Color.White, wiggleEvent = if (tappedIndex == index) tapEvent else 0,
                            onClick = { onTap(location) })
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
