package com.example.chatagent.feature.game.presentation.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.chatagent.feature.game.domain.GardenShopItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun GardenDecorationPreview(item: GardenShopItem, modifier: Modifier = Modifier) {
    val bitmap = rememberDecorationBitmap(item)
    bitmap?.let { Image(it, "${item.name} 미리보기", modifier, contentScale = ContentScale.Fit) }
}

@Composable
internal fun rememberDecorationBitmap(item: GardenShopItem?): ImageBitmap? {
    return rememberPreviewBitmap(item?.previewAsset)
}

@Composable
internal fun rememberPreviewBitmap(assetPath: String?): ImageBitmap? {
    val assets = LocalContext.current.assets
    val bitmap by produceState<ImageBitmap?>(null, assetPath, assets) {
        value = assetPath?.let { path -> withContext(Dispatchers.IO) {
            assets.open(path).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        } }
    }
    return bitmap
}
