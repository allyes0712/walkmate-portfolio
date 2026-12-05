package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.feature.game.domain.GardenLocation
import com.example.chatagent.feature.game.domain.GardenPlant
import com.example.chatagent.feature.game.domain.itemAt
import com.example.chatagent.designsystem.components.DateWeatherHeader
import com.example.chatagent.designsystem.components.TopControlIconButton
import com.example.chatagent.feature.game.presentation.GardenDragLayout

@Composable
internal fun GardenHeader(garden: MergeGarden, dateString: String, weatherText: String,
    onRefreshWeather: () -> Unit, onHelp: () -> Unit, onShop: () -> Unit,
    modifier: Modifier = Modifier, darkSky: Boolean = false,
    warehouseButton: @Composable () -> Unit = {},
    warehousePanel: @Composable () -> Unit = {},
    showDateWeather: Boolean = true,
    onBackHome: (() -> Unit)? = null,
    gameSwitchButton: (@Composable () -> Unit)? = null,
    gameHapticsEnabled: Boolean = true,
    onToggleGameHaptics: () -> Unit = {}) {
    val foreground = if (darkSky) Color(0xFFF4F7FF) else MaterialTheme.colorScheme.onSurface
    var moreExpanded by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        if (onBackHome != null) Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackHome, modifier = Modifier.size(48.dp).testTag("gameBackButton")) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "홈으로 돌아가기",
                    tint = MaterialTheme.colorScheme.secondary)
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { moreExpanded = true }, modifier = Modifier.size(48.dp).testTag("gameMoreButton")) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "더보기",
                        tint = MaterialTheme.colorScheme.secondary)
                }
                DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                    DropdownMenuItem(text = { Text("도움말") }, onClick = {
                        moreExpanded = false
                        onHelp()
                    }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary) },
                        modifier = Modifier.testTag("gameHelpMenuItem"))
                    DropdownMenuItem(text = { Text("진동 피드백") }, onClick = onToggleGameHaptics,
                        trailingIcon = { Switch(checked = gameHapticsEnabled, onCheckedChange = null) },
                        modifier = Modifier.testTag("gameHapticsMenuItem"))
                }
            }
        }
        if (showDateWeather) Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DateWeatherHeader(dateString, weatherText, onRefreshWeather, Modifier.weight(1f), dateColor = foreground)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GardenStat(GardenCurrency.COIN, garden.coins, Modifier.weight(1f), white = onBackHome != null)
            GardenStat(GardenCurrency.ENERGY, garden.energy, Modifier.weight(1f), white = onBackHome != null)
            GardenStat(GardenCurrency.WOOD, garden.wood, Modifier.weight(1f), white = onBackHome != null)
            GardenStat(GardenCurrency.FLOWER, garden.flowers, Modifier.weight(1f), white = onBackHome != null)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            warehouseButton()
            Spacer(Modifier.weight(1f))
            gameSwitchButton?.invoke()
            TopControlIconButton(Icons.Outlined.Storefront, "상점 열기", onShop,
                modifier = Modifier.testTag("gardenShopButton"),
                containerAlpha = if (onBackHome == null) 0.76f else 1f)
        }
        warehousePanel()
    }
}

@Composable
internal fun GardenFlowerBedButton(garden: MergeGarden, dragged: GardenLocation?,
    layout: GardenDragLayout, onClick: () -> Unit) {
    val available = garden.flowerBed.slots.any { it == null }
    val carried = dragged?.let(garden::itemAt) as? GardenPlant
    val canStore = available && carried != null && carried.kind != MergeGarden.GRASS
    DisposableEffect(layout) { onDispose { layout.flowerBedIcon = Rect.Zero } }
    TopControlIconButton(Icons.Outlined.LocalFlorist, "꽃밭 열기", onClick,
        modifier = Modifier.testTag("flowerBedShortcut")
            .onGloballyPositioned { layout.flowerBedIcon = it.boundsInRoot() }
            .border(if (layout.flowerBedHovered) 2.dp else 0.dp,
                if (layout.flowerBedHovered) Color(0xFFE8DDA2) else Color.Transparent, RoundedCornerShape(12.dp)),
        tint = if (layout.flowerBedHovered && !canStore) Color(0xFFAD4F43)
            else if (layout.flowerBedHovered) Color(0xFF3C7047) else MaterialTheme.colorScheme.secondary)
}

@Composable
internal fun GardenMergeButton(onClick: () -> Unit) {
    TopControlIconButton(Icons.Outlined.GridView, "머지로 돌아가기", onClick,
        modifier = Modifier.testTag("mergeShortcut"))
}

@Composable
private fun GardenStat(currency: GardenCurrency, value: Long, modifier: Modifier = Modifier, white: Boolean = false) {
    Surface(modifier.heightIn(min = 32.dp), shape = RoundedCornerShape(12.dp),
        color = if (white) Color.White else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.95f)) {
        GardenCurrencyAmount(currency, value, Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary)
    }
}
