package com.example.chatagent.feature.game.presentation

import com.example.chatagent.feature.game.domain.MergeGarden

internal object GardenPlantLabels {
    val levelNames = listOf("빈 칸", "작은 새싹", "큰 새싹", "풀", "큰 풀", "나무", "제일 큰 나무")
    val flowerLevelNames = listOf("빈 칸", "작은 새싹", "큰 새싹", "작은 꽃", "큰 꽃", "제일 큰 꽃")
    val kindNames = listOf("풀", "데이지", "튤립")
}

internal fun MergeGarden.plantName(index: Int): String = when {
    plots[index] == MergeGarden.SEED -> "${GardenPlantLabels.kindNames[kinds[index]]} 씨앗"
    plots[index] == 0 -> GardenPlantLabels.levelNames[0]
    kinds[index] == MergeGarden.GRASS -> GardenPlantLabels.levelNames[plots[index]]
    else -> "${GardenPlantLabels.kindNames[kinds[index]]} ${GardenPlantLabels.flowerLevelNames[plots[index]]}"
}
