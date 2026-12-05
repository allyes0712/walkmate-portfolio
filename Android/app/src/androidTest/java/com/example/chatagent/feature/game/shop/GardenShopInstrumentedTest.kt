package com.example.chatagent.feature.game.shop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.chatagent.feature.game.presentation.shop.GardenShopDialog
import org.junit.Rule
import org.junit.Test

class GardenShopInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun catalogScrollsFiltersAndOpensTheCapturedPreview() {
        val open = mutableStateOf(true)
        compose.setContent { MaterialTheme { if (open.value) GardenShopDialog(onDismiss = { open.value = false }, onCraft = { true }, hasWarehouseSpace = true, wood = 0, flowers = 0) } }
        compose.onNodeWithTag("shopItem_AcornHouse").assertIsDisplayed()
        compose.onNodeWithTag("shopItems").performScrollToNode(hasTestTag("shopItem_WateringCan"))
        compose.onNodeWithTag("shopItem_WateringCan").assertIsDisplayed()
        compose.onNodeWithTag("shopCategory_PLANT").performClick()
        compose.onNodeWithTag("shopItem_CloverPatch").assertIsDisplayed().performClick()
        compose.onNodeWithTag("shopItemPreviewDialog").assertIsDisplayed()
        compose.onNodeWithText("닫기").performClick()
        compose.onNodeWithTag("shopItemPreviewDialog").assertDoesNotExist()
        compose.onNodeWithTag("shopItem_AcornHouse").assertDoesNotExist()
        compose.onNodeWithTag("shopCategory_ALL").performClick()
        compose.onNodeWithTag("shopItem_AcornHouse").assertIsDisplayed()
        compose.onNodeWithContentDescription("상점 닫기").performClick()
        compose.onNodeWithTag("gardenShop").assertDoesNotExist()
    }
}
