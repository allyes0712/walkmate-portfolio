package com.example.chatagent.feature.game.shop

import android.graphics.Bitmap
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.feature.game.scene.GardenCharacterPreviewScene
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.Gltfio
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Opt-in exporter for static character thumbnails, using the actual character models. */
class GardenCharacterPreviewCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun captureCharacter() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("captureCharacterPreviews") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".refactor"))
        val id = checkNotNull(arguments.getString("captureCharacterId"))
        check(id == "rabbit" || id == "guinea")
        compose.runOnUiThread { Filament.init(); Gltfio.init() }
        compose.setContent {
            FilamentView(Modifier.size(with(LocalDensity.current) { 512.toDp() }),
                enableTouch = false, enableLongPress = false, forwardTouchesToUnderlyingView = false,
                sceneFactory = { GardenCharacterPreviewScene(id) })
        }
        var bitmap: Bitmap? = null
        compose.waitUntil(timeoutMillis = 60_000) {
            bitmap?.recycle()
            compose.runOnUiThread { bitmap = findTexture(compose.activity.window.decorView)?.bitmap }
            val candidate = bitmap
            var visible = 0
            if (candidate != null) {
                for (y in 0 until candidate.height step 4) for (x in 0 until candidate.width step 4) {
                    if ((candidate.getPixel(x, y) ushr 24) > 32) visible++
                }
            }
            visible > 100
        }
        val output = File(context.filesDir, "character-previews").apply { mkdirs() }
        File(output, "$id.png").outputStream().use {
            checkNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap?.recycle()
    }

    private fun findTexture(view: View): TextureView? {
        if (view is TextureView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findTexture(view.getChildAt(i))?.let { return it }
        }
        return null
    }
}
