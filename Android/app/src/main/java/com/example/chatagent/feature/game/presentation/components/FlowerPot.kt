package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.GardenPlant
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.feature.game.presentation.GardenPlantLabels

@Composable
internal fun FlowerPot(plant: GardenPlant?, selected: Boolean, hidden: Boolean, tag: String,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    val pot = rememberPreviewBitmap("icons/game/pot.png")
    BoxWithConstraints(modifier.testTag(tag).semantics {
        contentDescription = if (plant == null) "빈 화분" else "${GardenPlantLabels.kindNames[plant.kind]} ${plant.level}단계 꽃"
        if (plant?.level == MergeGarden.FLOWER_MAX_LEVEL) stateDescription = "최종 단계 · 교배 가능"
    }.border(if (selected) 2.dp else 0.dp,
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)) {
        val cellSize = minOf(maxWidth, maxHeight)
        val potSize = cellSize * .72f
        val flowerSize = cellSize * .68f
        // PNG coordinates: pot rim at y=80/320, bottom at y=243/320.
        val potTop = maxHeight * .96f - potSize * (243f / 320f)
        val rimY = potTop + potSize * (80f / 320f)
        if (plant != null && !hidden) {
            val stemY = if (plant.level <= 2) .78f else .88f
            GardenPlantIcon(plant,
                Modifier.size(flowerSize).align(Alignment.TopCenter)
                    .offset(y = rimY - flowerSize * stemY + 2.dp),
                anchorAtStem = true)
        }
        pot?.let {
            Image(it, contentDescription = null,
                modifier = Modifier.size(potSize).align(Alignment.TopCenter).offset(y = potTop),
                contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color(0xFFD29A7F)))
        }
    }
}
