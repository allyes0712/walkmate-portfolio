package com.example.chatagent.feature.game

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.garden.scene.GardenScene
import com.example.chatagent.capability.garden.scene.GardenProjection
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.platform.rendering3d.engine.*
import com.example.chatagent.platform.rendering3d.scene.*
import com.google.android.filament.*
import org.junit.Assert.*
import org.junit.Test

class GardenTouchNativeInstrumentedTest {
    private fun withEngine(block: (Application, FilamentContext) -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val app = ApplicationProvider.getApplicationContext<Application>()
            check(app.packageName.endsWith(".refactor"))
            Filament.init(); com.google.android.filament.gltfio.Gltfio.init()
            val engine = Engine.create()
            val scene = engine.createScene(); val view = engine.createView(); val renderer = engine.createRenderer()
            val cameraEntity = EntityManager.get().create(); val camera = engine.createCamera(cameraEntity)
            val loader = GlbModelLoader(engine, scene)
            try { block(app, FilamentContext(engine, renderer, scene, view, camera, loader)) }
            finally {
                loader.release(); engine.destroyView(view); engine.destroyScene(scene); engine.destroyRenderer(renderer)
                engine.destroyCameraComponent(cameraEntity); EntityManager.get().destroy(cameraEntity); engine.destroy()
            }
        }
    }

    @Test fun objectTapMovesOnlyVisualPoseAndTabletopPropFollowsThenReturns() = withEngine { app, ctx ->
        val plants = GardenPlantRenderer()
        val field = GardenField().place(0, GardenDecoration("StumpTable"), FieldPosition(-200f, -200f))
            .place(1, GardenDecoration("GardenLantern"), FieldPosition(-200f, -200f))
        assertEquals("The lantern must fit on the table before testing its visual reaction", 0, field.supports[1])
        plants.setDecorations(field.decorationPaths)
        plants.setSupports(field.supports.toIntArray())
        try {
            plants.setup(app, ctx)
            fun place() { for (i in 0..1) plants.place(i, field.positions[i].x, field.supportHeights[i], field.positions[i].z, 1f) }
            place()
            val before = (0..1).map { plants.worldTransform(it).clone() }
            val entity = plants.model(0).asset.entities.first { ctx.engine.renderableManager.hasComponent(it) }
            assertTrue(plants.tapEntity(entity))
            plants.advanceBreeze(.04f); place()
            val tableShift = plants.worldTransform(0)[12] - before[0][12]
            assertTrue(tableShift > 1f)
            assertEquals(tableShift, plants.worldTransform(1)[12] - before[1][12], .001f)
            repeat(14) { plants.advanceBreeze(.06f); place() }
            for (i in 0..1) assertArrayEquals(before[i], plants.worldTransform(i), .001f)
            assertFalse(plants.tapEntity(-1))
        } finally { plants.release() }
    }

    @Test fun homeRabbitTapJumpsAndLandsWithoutMovingItsSavedGarden() = withEngine { app, ctx ->
        val home = GardenScene().apply {
            setCamera(0.0, GardenProjection.FRONT_PITCH, GardenProjection.FRONT_ZOOM)
        }
        try {
            home.setup(app, ctx); home.onResize(1080, 1920); home.update(0f)
            val before = home.rabbitHeadScreenPosition!!
            assertTrue(home.tapRabbitAtScreen(before[0], before[1] + 10f))
            repeat(5) { home.update(.06f) }
            val jumping = home.rabbitHeadScreenPosition!!
            assertTrue(jumping[1] < before[1] - 5f)
            repeat(15) { home.update(.06f) }
            assertArrayEquals(before, home.rabbitHeadScreenPosition!!, .01f)
        } finally { home.release() }
    }
}
