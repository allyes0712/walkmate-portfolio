package com.example.chatagent.feature.game.shop

import android.content.Context
import android.graphics.Bitmap
import android.opengl.Matrix
import android.os.Bundle
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.feature.game.domain.GardenShopCatalog
import com.example.chatagent.feature.game.domain.GardenShopItem
import com.example.chatagent.platform.rendering3d.engine.FilamentContext
import com.example.chatagent.platform.rendering3d.engine.GlbModel
import com.example.chatagent.platform.rendering3d.engine.Scene3D
import com.google.android.filament.Camera
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.gltfio.Gltfio
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Opt-in asset exporter: run with -e captureShopPreviews true on the isolated app. */
class GardenShopPreviewCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun captureCatalog() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("captureShopPreviews") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.packageName.endsWith(".refactor")) { "Capture only with the isolated application" }
        compose.runOnUiThread { Filament.init(); Gltfio.init() }
        val scene = ShopCaptureScene()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FilamentView(Modifier.size(with(LocalDensity.current) { 512.toDp() }),
                        enableTouch = false, enableLongPress = false, forwardTouchesToUnderlyingView = false,
                        sceneFactory = { scene })
                }
            }
        }
        val output = File(context.filesDir, "shop-previews").apply { mkdirs() }
        val captureItemId = InstrumentationRegistry.getArguments().getString("captureItemId")
        for ((index, item) in GardenShopCatalog.items.filter { captureItemId == null || it.id == captureItemId }.withIndex()) {
            compose.runOnUiThread { scene.show(item) }
            compose.waitUntil(timeoutMillis = 30_000) { scene.renderedId == item.id && scene.frames >= 20 }
            var bitmap: Bitmap? = null
            compose.waitUntil(timeoutMillis = 30_000) {
                bitmap?.recycle()
                compose.runOnUiThread {
                    val texture = findTexture(compose.activity.window.decorView) ?: error("No preview TextureView")
                    bitmap = texture.bitmap
                }
                val candidate = bitmap
                var visible = 0
                if (candidate != null) {
                    for (y in 0 until candidate.height step 4) for (x in 0 until candidate.width step 4) {
                        if ((candidate.getPixel(x, y) ushr 24) > 32) visible++
                    }
                }
                visible > 100
            }
            val capture = checkNotNull(bitmap) { "No rendered bitmap for ${item.id}" }
            File(output, "${item.id}.png").outputStream().use { capture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            capture.recycle()
            instrumentation.sendStatus(0, Bundle().apply { putString("stream", "Captured ${index + 1}/${GardenShopCatalog.items.size}: ${item.id}\n") })
        }
    }

    private fun findTexture(view: View): TextureView? {
        if (view is TextureView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findTexture(view.getChildAt(i))?.let { return it }
        return null
    }
}

/** Uses the app's Filament renderer, preserving the GLB materials in every saved thumbnail. */
private class ShopCaptureScene : Scene3D {
    private var ctx: FilamentContext? = null
    private lateinit var context: Context
    private var model: GlbModel? = null
    private var requested: GardenShopItem? = null
    @Volatile var renderedId: String? = null
    @Volatile var frames = 0
    private var light = 0
    private var fill = 0
    private var environment: IndirectLight? = null
    private var halfFrame = 1.0
    private val yaw = Math.toRadians(30.0)
    private val pitch = Math.toRadians(25.0)

    fun show(item: GardenShopItem) { requested = item; frames = 0 }

    override fun setup(context: Context, ctx: FilamentContext) {
        this.context = context
        this.ctx = ctx
        light = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, .98f, .93f).intensity(130000f)
            .direction(-.4f, -1f, -.7f).castShadows(true).build(ctx.engine, light)
        ctx.scene.addEntity(light)
        fill = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(.92f, .96f, 1f).intensity(50000f)
            .direction(.4f, .6f, .9f).castShadows(false).build(ctx.engine, fill)
        ctx.scene.addEntity(fill)
        environment = IndirectLight.Builder().irradiance(1, floatArrayOf(.6f, .6f, .6f)).intensity(32000f).build(ctx.engine)
        ctx.scene.indirectLight = environment
        camera()
    }

    override fun update(deltaSeconds: Float) {
        val ctx = ctx ?: return
        val item = requested ?: return
        if (renderedId != item.id) {
            model?.let(ctx.modelLoader::destroy)
            val loaded = ctx.modelLoader.load(context, item.modelAsset)
            model = loaded
            val bounds = loaded.asset.boundingBox
            val center = bounds.center
            val half = bounds.halfExtent
            val scale = 1f / (half.maxOrNull()!! * 2f).coerceAtLeast(.0001f)
            val transform = FloatArray(16)
            Matrix.setIdentityM(transform, 0)
            Matrix.scaleM(transform, 0, scale, scale, scale)
            Matrix.translateM(transform, 0, -center[0], -center[1], -center[2])
            loaded.setTransform(transform)
            var extent = 0.0
            for (i in 0..7) {
                val x = half[0] * scale * if (i and 1 == 0) -1 else 1
                val y = half[1] * scale * if (i and 2 == 0) -1 else 1
                val z = half[2] * scale * if (i and 4 == 0) -1 else 1
                val right = x * cos(yaw) - z * sin(yaw)
                val up = y * cos(pitch) - (x * sin(yaw) + z * cos(yaw)) * sin(pitch)
                extent = max(extent, max(abs(right), abs(up)))
            }
            halfFrame = extent / .82
            android.util.Log.i("ShopCapture", "${item.id}: center=${center.toList()} half=${half.toList()} scale=$scale frame=$halfFrame")
            camera()
            frames = 0
            renderedId = item.id
        }
        frames++
    }

    private fun camera() {
        val camera = ctx?.camera ?: return
        camera.setProjection(Camera.Projection.ORTHO, -halfFrame, halfFrame, -halfFrame, halfFrame, .1, 20.0)
        camera.lookAt(4 * sin(yaw) * cos(pitch), 4 * sin(pitch), 4 * cos(yaw) * cos(pitch), 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
    }
    override fun onResize(width: Int, height: Int) { camera() }
    override fun release() {
        val ctx = ctx ?: return
        model?.let(ctx.modelLoader::destroy)
        model = null
        ctx.scene.indirectLight = null
        environment?.let(ctx.engine::destroyIndirectLight)
        for (entity in listOf(light, fill)) {
            ctx.scene.removeEntity(entity)
            ctx.engine.destroyEntity(entity)
            EntityManager.get().destroy(entity)
        }
        this.ctx = null
    }
}
