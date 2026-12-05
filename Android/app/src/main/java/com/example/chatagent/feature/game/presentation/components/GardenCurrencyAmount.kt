package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class GardenCurrency(val label: String, val assetPath: String) {
    COIN("금화", "icons/coin.png"),
    ENERGY("에너지", "icons/energy.png"),
    WOOD("나무", "icons/wood.png"),
    FLOWER("꽃", "icons/flower.png")
}

@Composable
internal fun GardenCurrencyAmount(currency: GardenCurrency, amount: Long, modifier: Modifier = Modifier,
    iconSize: Dp = 20.dp, style: TextStyle = MaterialTheme.typography.labelMedium,
    color: Color = MaterialTheme.colorScheme.secondary) {
    val bitmap = rememberPreviewBitmap(currency.assetPath)
    Row(modifier.clearAndSetSemantics { contentDescription = "${currency.label} $amount" },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(iconSize)) {
            bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.size(iconSize),
                contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.secondary)) }
        }
        Text(amount.toString(), style = style, color = color, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
