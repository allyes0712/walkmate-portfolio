package com.example.chatagent.feature.game

import com.example.chatagent.capability.garden.scene.GardenProjection
import com.example.chatagent.feature.game.presentation.GardenCameraView
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.platform.rendering3d.scene.GardenPlantLayout
import com.example.chatagent.platform.rendering3d.scene.HomeGardenCamera
import org.junit.Assert.*
import org.junit.Test

class MergeGardenProjectionTest {
    @Test fun chatFramingReducesForegroundWithoutChangingPoseOrScaleAndResetsForHome() {
        for ((width, height) in listOf(1080 to 1920, 1920 to 1080, 600 to 1200)) {
            val projection = GardenProjection().apply { resize(width, height); homeView() }
            val before = projection.project(0f, 0f, GardenPlantLayout.RABBIT_Z)
            val headBefore = projection.project(0f, 100f, GardenPlantLayout.RABBIT_Z)
            val eyeY = projection.eyeY()
            val halfHeight = projection.halfHeight()
            projection.setFramingOffsetY(.08)
            val after = projection.project(0f, 0f, GardenPlantLayout.RABBIT_Z)
            val headAfter = projection.project(0f, 100f, GardenPlantLayout.RABBIT_Z)
            assertEquals(height * .08f, after[1] - before[1], .001f)
            assertEquals(before[1] - headBefore[1], after[1] - headAfter[1], .001f)
            assertEquals(eyeY, projection.eyeY(), 0.0)
            assertEquals(halfHeight, projection.halfHeight(), 0.0)
            assertEquals(GardenProjection.FRONT_PITCH, projection.pitchDegrees(), 0.0)
            projection.setFramingOffsetY(0.0)
            assertArrayEquals(before, projection.project(0f, 0f, GardenPlantLayout.RABBIT_Z), .001f)
        }
    }

    @Test fun panningTranslatesTheViewWithoutRotatingAndGroundPickingStillMatches() {
        for (pitch in listOf(GardenProjection.DEFAULT_PITCH, GardenProjection.FRONT_PITCH)) {
            val projection = GardenProjection().apply { resize(1080, 2200); setView(25.0, pitch, .85) }
            val x = -100f; val z = -150f
            val before = projection.project(x, projection.groundHeight(x, z), z)
            val movement = projection.panGround(100f, 60f)
            projection.setPan(movement[0].toDouble(), movement[1].toDouble())
            val after = projection.project(x, projection.groundHeight(x, z), z)
            assertTrue(after[0] > before[0])
            assertTrue(after[1] > before[1])
            assertEquals(25.0, projection.yawDegrees(), .001)
            assertEquals(pitch, projection.pitchDegrees(), .001)
            val hit = requireNotNull(projection.ground(after[0], after[1]))
            assertEquals(x, hit[0], .1f)
            assertEquals(z, hit[1], .1f)
        }
    }

    @Test fun cameraPanningPreservesAnglesAndZoomAndPresetClearsTheOffset() {
        val start = com.example.chatagent.feature.game.presentation.GardenCameraView().orbit(25f, 5f).zoomBy(1.2f)
        val moved = start.panBy(100f, -200f)
        assertEquals(start, moved.copy(panX = 0f, panZ = 0f))
        assertEquals(100f, moved.panX, 0f)
        assertEquals(-200f, moved.panZ, 0f)
        assertEquals(moved, moved.panBy(Float.NaN, 0f))
        assertEquals(0f, moved.togglePreset().panX, 0f)
        assertEquals(0f, moved.togglePreset().panZ, 0f)
    }

    @Test fun zoomPreservesPickingAndDraggingAcrossViews() {
        for (zoom in listOf(.35, 1.0, 2.5)) for (pitch in listOf(GardenProjection.FRONT_PITCH, 55.0)) {
            val projection = GardenProjection().apply { resize(1080, 1600); setView(0.0, pitch, zoom) }
            val x = if (pitch > 30) 650f else 100f
            val z = if (pitch > 30) -250f else -70f
            val screen = projection.project(x, projection.groundHeight(x, z), z)
            assertArrayEquals(floatArrayOf(x, z), projection.ground(screen[0], screen[1])!!, .03f)
            if (pitch > 30) {
                val destination = projection.project(x + 50f, projection.groundHeight(x + 50f, z - 30f), z - 30f)
                assertArrayEquals(floatArrayOf(x + 50f, z - 30f),
                    projection.dragGround(x, z, destination[0] - screen[0], destination[1] - screen[1]), .03f)
            }
        }
        val wide = GardenProjection().apply { resize(1080, 1600); setView(0.0, 55.0, .35) }
        val close = GardenProjection().apply { resize(1080, 1600); setView(0.0, 55.0, 2.5) }
        val point = wide.project(650f, wide.groundHeight(650f, -250f), -250f)
        assertTrue(wide.insideViewport(point[0], point[1]))
        val hidden = close.project(650f, close.groundHeight(650f, -250f), -250f)
        assertFalse(close.insideViewport(hidden[0], hidden[1]))
    }

    @Test fun zoomIsBoundedRejectsInvalidInputAndPresetsResetIt() {
        val initial = GardenCameraView()
        assertEquals(.35f, initial.zoomBy(.001f).zoom, .001f)
        assertEquals(2.5f, initial.zoomBy(100f).zoom, .001f)
        for (scale in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) assertEquals(initial, initial.zoomBy(scale))
        assertEquals(GardenProjection.DEFAULT_ZOOM.toFloat(), initial.zoomBy(2f).togglePreset().zoom, 0f)
        assertEquals(initial, initial.zoomBy(.5f).togglePreset().zoomBy(2f).togglePreset())
    }
    @Test fun defaultViewRoundTripsGardenPositionsAcrossAspectRatios() {
        for ((width, height) in listOf(1080 to 1200, 1080 to 600, 600 to 1200)) {
            val projection = GardenProjection().apply { resize(width, height) }
            for (index in 0 until com.example.chatagent.feature.game.domain.GardenField.CAPACITY) {
                val x = GardenPlantLayout.x(index)
                val z = GardenPlantLayout.z(index)
                val point = projection.project(x, projection.groundHeight(x, z), z)
                val world = projection.ground(point[0], point[1])!!
                assertEquals(x, world[0], .003f)
                assertEquals(z, world[1], .003f)
            }
        }
    }

    @Test fun sharedLayoutPreservesAuthoredSizesAtEveryLevel() {
        assertEquals(MergeGarden.SIDE, GardenPlantLayout.SIDE)
        assertEquals(com.example.chatagent.feature.game.domain.GardenField.CAPACITY, GardenPlantLayout.COUNT)
        val half = floatArrayOf(1.14f, 1.26f, 0.83f)
        assertEquals(100.3f, GardenPlantLayout.plantScale(5, half), 0f)
        assertEquals(100.3f, GardenPlantLayout.plantScale(6, half), 0f)
    }

    @Test fun overheadShowsWiderAreaAndKeepsRabbitVisibleAtDifferentAspectRatios() {
        for ((width, height) in listOf(1080 to 1920, 1920 to 1080, 600 to 1200)) {
            val home = GardenProjection().apply { resize(width, height); homeView() }
            val overhead = GardenProjection().apply { resize(width, height); defaultView() }
            assertTrue(overhead.halfWidth() > home.halfWidth())
            assertTrue(overhead.halfHeight() > home.halfHeight())
            assertEquals(Math.hypot(home.eyeY() - home.targetY(), home.eyeZ() - home.targetZ()),
                Math.hypot(overhead.eyeY() - overhead.targetY(), overhead.eyeZ() - overhead.targetZ()), .0001)
            val rabbit = overhead.project(0f, 0f, GardenPlantLayout.RABBIT_Z)
            val frontRabbit = home.project(0f, 0f, GardenPlantLayout.RABBIT_Z)
            assertEquals(height * .70f, frontRabbit[1], .001f)
            assertTrue(home.insideViewport(frontRabbit[0], frontRabbit[1]))
            assertTrue(overhead.insideViewport(rabbit[0], rabbit[1]))
            assertEquals(width / 2f, rabbit[0], .001f)
            assertTrue(kotlin.math.abs(rabbit[1] - height / 2f) <
                kotlin.math.abs(home.project(0f, 0f, GardenPlantLayout.RABBIT_Z)[1] - height / 2f))
            assertEquals(home.groundHeight(100f, -120f), overhead.groundHeight(100f, -120f), 0f)
            assertTrue(overhead.pitchDegrees() > home.pitchDegrees())
            assertTrue(overhead.eyeY() > home.eyeY())
        }
    }

    @Test fun frontPresetLowersCameraAndPreservesGroundPicking() {
        val projection = GardenProjection().apply { resize(1080, 1920); homeView() }
        assertEquals(0.0, projection.eyeX(), .0001)
        assertEquals(GardenProjection.FRONT_PITCH, projection.pitchDegrees(), .0001)
        assertEquals(HomeGardenCamera.EYE_HEIGHT.toDouble(), projection.eyeY(), .0001)
        assertTrue(projection.eyeY() < 100.0)
        assertTrue(projection.pitchDegrees() < 3.0)
        assertEquals(185.0 / GardenProjection.FRONT_ZOOM, projection.halfWidth(), .0001)
        val screen = projection.project(101.25f, projection.groundHeight(101.25f, -120.5f), -120.5f)
        val world = projection.ground(screen[0], screen[1])!!
        assertEquals(101.25f, world[0], .003f)
        assertEquals(-120.5f, world[1], .003f)
    }

    @Test fun cameraLimitsKeepGroundPickingStableAndDepthFollowsRotation() {
        val projection = GardenProjection()
        projection.setView(-90.0, -100.0)
        assertEquals(270.0, projection.yawDegrees(), 0.0)
        assertEquals(GardenProjection.MIN_PITCH, projection.pitchDegrees(), 0.0)
        projection.setView(180.0, 100.0)
        assertEquals(80.0, projection.pitchDegrees(), 0.0)
        assertTrue(projection.depth(0f, 1f, -100f) > projection.depth(0f, 1f, 100f))
        projection.setView(0.0, 60.0)
        assertTrue(projection.depth(0f, 1f, 100f) > projection.depth(0f, 1f, -100f))
        projection.setView(Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(60.0, projection.pitchDegrees(), 0.0)
    }

    @Test fun sphericalGroundPickingFollowsOrbitAndRejectsSky() {
        val projection = GardenProjection().apply { resize(1080, 1400); homeView() }
        assertNull(projection.ground(540f, 0f))
        assertEquals(0f, projection.groundHeight(0f, GardenPlantLayout.RABBIT_Z), .001f)
        assertTrue(projection.groundHeight(0f, 0f) > projection.groundHeight(200f, 200f))
        for ((width, height) in listOf(1080 to 1400, 1400 to 600)) {
            projection.resize(width, height)
            for (yaw in listOf(0.0, 45.0, 90.0, 180.0, 270.0)) {
                for (pitch in listOf(12.0, 30.0, 55.0, 80.0)) {
                    projection.setView(yaw, pitch)
                    val x = (120 * Math.sin(Math.toRadians(yaw))).toFloat()
                    val z = (120 * Math.cos(Math.toRadians(yaw))).toFloat()
                    val screen = projection.project(x, projection.groundHeight(x, z), z)
                    val world = projection.ground(screen[0], screen[1])!!
                    assertEquals(x, world[0], .003f)
                    assertEquals(z, world[1], .003f)
                }
            }
        }
    }

    @Test fun toggleAlternatesPresetsAndResetsManualOrbit() {
        val initial = GardenCameraView()
        assertTrue(initial.homePreset)
        assertEquals(GardenProjection.FRONT_PITCH.toFloat(), initial.pitch, .001f)
        assertEquals(com.example.chatagent.platform.rendering3d.scene.HomeGardenCamera.HOME_ZOOM, initial.zoom, .0001f)
        val overhead = initial.orbit(35f, 5f).togglePreset()
        assertFalse(overhead.homePreset)
        assertEquals(0f, overhead.yaw, 0f)
        assertEquals(GardenProjection.DEFAULT_PITCH.toFloat(), overhead.pitch, .001f)
        assertEquals(initial, overhead.orbit(-45f, 10f).togglePreset())
        assertEquals(overhead, initial.togglePreset())
    }
    @Test fun frontDragMovesBackAndForwardWithoutGroundRayJumps() {
        val projection = GardenProjection().apply { resize(1080, 1920); homeView() }
        val back = projection.dragGround(-100f, -80f, 0f, -100f)
        assertEquals(-100f, back[0], .001f)
        assertEquals((-80 - 100 * 370.0 / 1080 / .5 / GardenProjection.FRONT_ZOOM).toFloat(), back[1], .001f)
        val restored = projection.dragGround(back[0], back[1], 0f, 100f)
        assertArrayEquals(floatArrayOf(-100f, -80f), restored, .001f)
        // A silhouette can extend into sky; relative dragging remains finite and continuous.
        assertTrue(projection.dragGround(-100f, -80f, 0f, -600f).all { it.isFinite() })
        assertArrayEquals(floatArrayOf(-100f, -80f), projection.dragGround(-100f, -80f, 0f, 0f), .001f)
    }

    @Test fun frontDragFollowsCameraYawWithABoundedGainAtTheLowestPitch() {
        val projection = GardenProjection().apply { resize(1080, 1920); setView(90.0, 12.0) }
        val back = projection.dragGround(0f, -80f, 0f, -100f)
        assertEquals((-100 * 370.0 / 1080 / .5 / GardenProjection.DEFAULT_ZOOM).toFloat(), back[0], .001f)
        assertEquals(-80f, back[1], .001f)
        val right = projection.dragGround(0f, -80f, 100f, 0f)
        assertEquals(0f, right[0], .001f)
        assertTrue(right[1] < -80f)
    }

    @Test fun overheadDragKeepsGroundAlignedAfterGrabbingAboveTheBase() {
        val projection = GardenProjection().apply { resize(1080, 1600) }
        val origin = projection.project(-100f, projection.groundHeight(-100f, -150f), -150f)
        val destination = projection.project(110f, projection.groundHeight(110f, -200f), -200f)
        // The same delta applies regardless of where on the object's visible shape it was grabbed.
        val world = projection.dragGround(-100f, -150f, destination[0] - origin[0], destination[1] - origin[1])
        assertArrayEquals(floatArrayOf(110f, -200f), world, .003f)
    }

    @Test fun perspectiveMakesIdenticalObjectsSmallerWithDistanceInBothPresets() {
        for (home in listOf(true, false)) {
            val projection = GardenProjection().apply { resize(1080, 1920); if (home) homeView() }
            fun projectedWidth(z: Float): Float {
                val y = projection.groundHeight(0f, z) + 50f
                return projection.project(30f, y, z)[0] - projection.project(-30f, y, z)[0]
            }
            assertTrue(projectedWidth(-900f) < projectedWidth(-100f) * .65f)
            assertTrue(projectedWidth(-100f) < projectedWidth(100f))
        }
    }

    @Test fun perspectiveGroundPickingRoundTripsFarFieldAndRejectsPointsBehindCamera() {
        val projection = GardenProjection().apply { resize(1080, 1920); homeView() }
        // A face-height view can see only the near side of the sphere; use the overhead view
        // to round-trip distant ground that is occluded below the front view's horizon.
        projection.defaultView()
        for (z in listOf(-500f, -900f, -1250f)) {
            val screen = projection.project(100f, projection.groundHeight(100f, z), z)
            val world = projection.ground(screen[0], screen[1])!!
            assertArrayEquals(floatArrayOf(100f, z), world, .03f)
        }
        projection.homeView()
        assertTrue(projection.project(0f, 350f, 900f).all { it.isNaN() })
    }

    @Test fun screenAnchorStaysFixedAcrossOrbitPanAndZoom() {
        val projection = GardenProjection()
        projection.resize(1080, 2200)
        for (yaw in listOf(0.0, 70.0, 230.0)) for (pitch in listOf(2.0, 55.0, 80.0)) {
            for (zoom in listOf(.35, .9, 2.5)) {
                projection.setView(yaw, pitch, zoom)
                projection.setPan(800.0, -900.0)
                val world = projection.pointAtCameraDepth(860f, 2050f, 100.0)
                val screen = projection.project(world[0], world[1], world[2])
                assertEquals(860f, screen[0], .02f)
                assertEquals(2050f, screen[1], .02f)
            }
        }
    }
}
