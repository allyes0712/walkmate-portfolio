package com.example.chatagent.feature.game

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.platform.rendering3d.engine.*
import com.example.chatagent.platform.rendering3d.scene.*
import com.google.android.filament.*
import org.junit.Assert.*
import org.junit.Test

class GardenLampInstrumentedTest {
    @Test fun nightLightsFollowElevatedScaledModelsAndReleaseOnRemoval() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val app = ApplicationProvider.getApplicationContext<Application>()
            check(app.packageName.endsWith(".refactor"))
            Filament.init(); com.google.android.filament.gltfio.Gltfio.init()
            val engine = Engine.create()
            val scene = engine.createScene()
            val view = engine.createView()
            val renderer = engine.createRenderer()
            val cameraEntity = EntityManager.get().create()
            val camera = engine.createCamera(cameraEntity)
            val loader = GlbModelLoader(engine, scene)
            val plants = GardenPlantRenderer()
            try {
                val field = GardenField().place(0, GardenDecoration("GardenLantern"), FieldPosition(-200f, -200f))
                    .place(1, GardenDecoration("FlowerLamp"), FieldPosition(200f, -200f))
                plants.setDecorations(field.decorationPaths)
                GardenSceneTime.setPreviewHour(12f)
                plants.setup(app, FilamentContext(engine, renderer, scene, view, camera, loader))
                for (i in 0..1) {
                    val spec = GardenLampSpec.forPath(field.decorationPaths[i])!!
                    val emitter = plants.model(i).asset.instance.materialInstances.single { it.name == spec.materialName }
                    assertTrue(emitter.material.hasParameter("emissiveFactor"))
                    plants.place(i, field.positions[i].x, 0f, -200f, 1f)
                }
                assertEquals(0, scene.lightCount)
                assertFalse(view.bloomOptions.enabled)
                GardenSceneTime.setPreviewHour(20f)
                plants.sync()
                plants.place(0, -200f, 90f, -200f, 1f)
                plants.place(1, 200f, 0f, -200f, 1f)
                assertEquals(2, scene.lightCount)
                assertTrue(view.bloomOptions.enabled)
                val lights = engine.lightManager
                fun instances() = scene.entities.filter { lights.hasComponent(it) }.map { lights.getInstance(it) }
                val lightEntities = scene.entities.filter { lights.hasComponent(it) }
                val lantern = instances().single { lights.getPosition(it, null)[0] < 0 }
                val first = lights.getPosition(lantern, null)
                assertTrue(first[1] > 100f)
                val intensity = lights.getIntensity(lantern)
                assertTrue(intensity > 0f)
                plants.setTransforms(FloatArray(40) { if (it == 0) 1.5f else 1f }, FloatArray(40) { -90f })
                plants.place(0, 300f, 140f, 100f, 1f)
                val moved = lights.getPosition(lantern, null)
                assertEquals(300f, moved[0], .01f); assertEquals(100f, moved[2], .01f)
                assertTrue(moved[1] > first[1] + 50f)
                assertEquals(intensity * 2.25f, lights.getIntensity(lantern), intensity * .001f)
                GardenSceneTime.setPreviewHour(12f)
                plants.sync(); plants.place(0, 300f, 140f, 100f, 1f); plants.place(1, 200f, 0f, -200f, 1f)
                assertEquals(0, scene.lightCount)
                assertFalse(view.bloomOptions.enabled)
                GardenSceneTime.setPreviewHour(20f)
                plants.sync(); plants.place(0, 300f, 140f, 100f, 1f); plants.place(1, 200f, 0f, -200f, 1f)
                plants.setDecorations(arrayOfNulls(40)); plants.sync()
                assertEquals(0, scene.lightCount)
                lightEntities.forEach { assertFalse(lights.hasComponent(it)) }
                assertFalse(view.bloomOptions.enabled)
            } finally {
                plants.release(); loader.release()
                engine.destroyView(view); engine.destroyScene(scene); engine.destroyRenderer(renderer)
                engine.destroyCameraComponent(cameraEntity); EntityManager.get().destroy(cameraEntity)
                engine.destroy(); GardenSceneTime.setPreviewHour(null)
            }
        }
    }
}
