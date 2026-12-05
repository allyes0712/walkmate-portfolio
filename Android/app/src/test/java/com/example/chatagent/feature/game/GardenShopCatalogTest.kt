package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.domain.GardenShopCatalog
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.*
import org.junit.Test

class GardenShopCatalogTest {
    @Test fun allCatalogPricesStayWithinTheMaterialBudget() {
        for (item in GardenShopCatalog.items) {
            assertTrue(item.id, item.woodCost in 10L..1000L)
            assertTrue(item.id, item.flowerCost in 0L..500L)
        }
    }

    @Test fun runtimeItemModelsHaveValidGlbContainers() {
        val assets = File("src/main/assets")
        for (item in GardenShopCatalog.items) {
            val bytes = File(assets, item.modelAsset).readBytes()
            val header = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            assertEquals(item.id, 0x46546C67, header.int)
            assertEquals(item.id, 2, header.int)
            assertEquals(item.id, bytes.size, header.int)
        }
    }

    @Test fun everyItemAssetHasCatalogMetadataAndANonemptyCapturedPreview() {
        val assets = File("src/main/assets")
        val modelIds = File(assets, "models/items").listFiles()!!.filter { it.extension == "glb" }.map { it.nameWithoutExtension }.toSet()
        val items = GardenShopCatalog.items
        assertEquals(items.size, items.map { it.id }.toSet().size)
        assertEquals(modelIds - "ArrowSignpost", items.map { it.id }.toSet())
        assertNull(GardenShopCatalog.find("ArrowSignpost"))
        for (item in items) {
            assertTrue(item.name.isNotBlank())
            assertTrue(File(assets, item.modelAsset).isFile)
            val image = ImageIO.read(File(assets, item.previewAsset))
            assertNotNull(item.id, image)
            assertEquals(512, image.width)
            assertEquals(512, image.height)
            var visible = 0
            var transparent = 0
            for (y in 0 until image.height step 4) for (x in 0 until image.width step 4) {
                if ((image.getRGB(x, y) ushr 24) > 32) visible++ else transparent++
            }
            assertTrue("Empty model capture: ${item.id}", visible > 100)
            assertTrue("Preview should retain transparent margins: ${item.id}", transparent > 100)
        }
    }
}
