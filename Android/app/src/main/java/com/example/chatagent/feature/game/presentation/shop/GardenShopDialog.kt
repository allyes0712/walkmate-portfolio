package com.example.chatagent.feature.game.presentation.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import com.example.chatagent.feature.game.presentation.components.rememberPreviewBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chatagent.capability.character.domain.CharacterCatalog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.chatagent.feature.game.domain.GardenResource
import com.example.chatagent.feature.game.domain.GardenResourceShop
import com.example.chatagent.feature.game.domain.GardenShopCatalog
import com.example.chatagent.feature.game.domain.GardenShopCategory
import com.example.chatagent.feature.game.presentation.components.GardenDecorationPreview
import com.example.chatagent.feature.game.domain.GardenShopItem
import com.example.chatagent.feature.game.presentation.components.GardenCurrency
import com.example.chatagent.feature.game.presentation.components.GardenCurrencyAmount

@Composable
internal fun GardenShopDialog(onDismiss: () -> Unit, onCraft: (String) -> Boolean,
    hasWarehouseSpace: Boolean, wood: Long, flowers: Long, coins: Long = 0,
    energy: Long = 0, onPurchaseResource: (GardenResource) -> Boolean = { false },
    selectedCharacter: String = "rabbit", onChooseCharacter: (String) -> Boolean = { false }) {
    var categoryName by rememberSaveable { mutableStateOf<String?>("CHARACTER") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var purchaseMessage by remember { mutableStateOf<String?>(null) }
    val grid = rememberLazyGridState()
    LaunchedEffect(categoryName) { grid.scrollToItem(0) }
    val items = remember(categoryName) {
        GardenShopCatalog.items.filter { categoryName == null || it.category.name == categoryName }
            .sortedBy { it.woodCost + it.flowerCost }
    }
    val previewCharacter = CharacterCatalog.items.firstOrNull { "character_${it.id}" == selectedId }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 16.dp, vertical = 24.dp).widthIn(max = 640.dp)
            .fillMaxWidth().fillMaxHeight(.9f).testTag("gardenShop"),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            if (previewCharacter != null) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Text(previewCharacter.name, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(20.dp))
                    CharacterPreview(previewCharacter.id, Modifier.fillMaxWidth().aspectRatio(1f))
                    Text("홈·게임·지도에서 함께 사용할 캐릭터예요.", Modifier.padding(top = 16.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { selectedId = null }) { Text("목록으로") }
                        Spacer(Modifier.width(8.dp))
                        Button(enabled = previewCharacter.id != selectedCharacter, onClick = {
                            if (onChooseCharacter(previewCharacter.id)) { selectedId = null; onDismiss() }
                        }, modifier = Modifier.heightIn(min = 48.dp).testTag("chooseShopCharacter")) {
                            Text(if (previewCharacter.id == selectedCharacter) "사용 중" else "이 캐릭터 사용하기")
                        }
                    }
                }
            } else Column {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("상점", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("캐릭터와 들판 꾸미기", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            GardenCurrencyAmount(GardenCurrency.COIN, coins)
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "상점 닫기") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = categoryName == "CHARACTER", onClick = { categoryName = "CHARACTER" },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("shopCategory_CHARACTER"), label = { Text("캐릭터") })
                    FilterChip(selected = categoryName == "RESOURCE", onClick = { categoryName = "RESOURCE" },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("shopCategory_RESOURCE"), label = { Text("재화") })
                    GardenShopCategory.entries.forEach { category ->
                        FilterChip(modifier = Modifier.heightIn(min = 48.dp).testTag("shopCategory_${category.name}"), selected = categoryName == category.name, onClick = { categoryName = category.name },
                            label = { Text(category.label) })
                    }
                    FilterChip(modifier = Modifier.heightIn(min = 48.dp).testTag("shopCategory_ALL"), selected = categoryName == null, onClick = { categoryName = null }, label = { Text("전체") })
                }
                purchaseMessage?.let { message ->
                    Text(message, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                LazyVerticalGrid(columns = GridCells.Adaptive(140.dp), state = grid, modifier = Modifier.weight(1f).testTag("shopItems"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (categoryName == null || categoryName == "RESOURCE") {
                        items(GardenResource.entries, key = { "resource_${it.name}" }) { resource ->
                            val balance = when (resource) {
                                GardenResource.COIN -> coins
                                GardenResource.ENERGY -> energy
                                GardenResource.WOOD -> wood
                                GardenResource.FLOWER -> flowers
                            }
                            ResourcePackCard(resource, balance, onPurchase = {
                                purchaseMessage = if (onPurchaseResource(resource))
                                    "${resource.label} ${GardenResourceShop.PACK_AMOUNT}개를 구매했어요."
                                else "구매하지 못했습니다. 다시 확인해 주세요."
                            })
                        }
                    }
                    if (categoryName == null || categoryName == "CHARACTER") {
                        items(CharacterCatalog.items, key = { "character_${it.id}" }) { character ->
                            Surface(Modifier.fillMaxWidth().testTag("shopCharacter_${character.id}")
                                .clickable { selectedId = "character_${character.id}" },
                                shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(16.dp)) {
                                    CharacterPreview(character.id, Modifier.fillMaxWidth().aspectRatio(1f))
                                    Text(character.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(if (selectedCharacter == character.id) "사용 중" else "변경 가능", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    items(items, key = { it.id }) { item ->
                        Surface(Modifier.fillMaxWidth().testTag("shopItem_${item.id}").clickable { selectedId = item.id },
                            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(16.dp)) {
                                ShopPreview(item, Modifier.fillMaxWidth().aspectRatio(1f))
                                Text(item.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(item.category.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ShopItemPrice(item, Modifier.padding(top = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    val selected = GardenShopCatalog.items.firstOrNull { it.id == selectedId }
    if (selected != null) {
        AlertDialog(modifier = Modifier.testTag("shopItemPreviewDialog"), onDismissRequest = { selectedId = null }, title = { Text(selected.name) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ShopPreview(selected, Modifier.fillMaxWidth().aspectRatio(1f))
                    ShopItemPrice(selected, Modifier.padding(top = 16.dp), expanded = true)
                    if (!hasWarehouseSpace) Text("창고에 빈 칸을 만든 뒤 제작해주세요.", Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = { if (onCraft(selected.id)) { selectedId = null; onDismiss() } },
                    enabled = hasWarehouseSpace && wood >= selected.woodCost && flowers >= selected.flowerCost,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("craftShopItem")) { Text("제작하기") }
            },
            dismissButton = { TextButton(onClick = { selectedId = null }) { Text("닫기") } })
    }
}

@Composable
private fun ShopItemPrice(item: GardenShopItem, modifier: Modifier = Modifier, expanded: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val style = if (expanded) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium
        val iconSize = if (expanded) 24.dp else 20.dp
        GardenCurrencyAmount(GardenCurrency.WOOD, item.woodCost, iconSize = iconSize, style = style)
        GardenCurrencyAmount(GardenCurrency.FLOWER, item.flowerCost, iconSize = iconSize, style = style)
    }
}

@Composable
private fun ShopPreview(item: GardenShopItem, modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        GardenDecorationPreview(item, Modifier.fillMaxSize())
    }
}

@Composable
private fun CharacterPreview(characterId: String, modifier: Modifier = Modifier) {
    val character = CharacterCatalog.resolve(characterId)
    val bitmap = rememberPreviewBitmap("models/animal/previews/${character.id}.png")
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(it, "${character.name} 미리보기",
                Modifier.fillMaxSize().testTag("characterPreview_${character.id}"),
                contentScale = ContentScale.Fit)
        }
    }
}

@Composable
private fun ResourcePackCard(resource: GardenResource, balance: Long, onPurchase: () -> Unit) {
    val currency = GardenCurrency.valueOf(resource.name)
    val bitmap = rememberPreviewBitmap(currency.assetPath)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("shopResource_${resource.name}"),
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.size(56.dp),
                    contentScale = ContentScale.Fit,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.secondary)) }
            }
            Text("${resource.label} ${GardenResourceShop.PACK_AMOUNT}개", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("보유", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                GardenCurrencyAmount(currency, balance, iconSize = 16.dp)
            }
            Button(onClick = onPurchase, enabled = balance <= Long.MAX_VALUE - GardenResourceShop.PACK_AMOUNT,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("buyResource_${resource.name}")) {
                Text("${GardenResourceShop.PRICE_WON}원 구매", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
