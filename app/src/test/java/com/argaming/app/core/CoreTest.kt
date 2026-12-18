package com.argaming.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class MeshBuilderTest {

    @Test
    fun lathe_vertex_count_matches_profile() {
        val profile = listOf(0.04f to 0f, 0.05f to 0.06f, 0.048f to 0.11f)
        val mesh = MeshBuilder.lathe(profile, segments = 24)
        val quads = (profile.size - 1) * 24
        assertEquals(quads * 6, MeshBuilder.vertexCount(mesh))
        assertEquals(MeshBuilder.vertexCount(mesh) * MeshBuilder.STRIDE, mesh.size)
    }

    @Test
    fun lathe_normals_are_unit_length() {
        val mesh = MeshBuilder.lathe(listOf(0.04f to 0f, 0.05f to 0.1f), segments = 12)
        var i = 0
        while (i < mesh.size) {
            val len = sqrt(mesh[i + 3] * mesh[i + 3] + mesh[i + 4] * mesh[i + 4] + mesh[i + 5] * mesh[i + 5])
            assertTrue("normal length $len at $i", abs(len - 1f) < 0.01f)
            i += MeshBuilder.STRIDE
        }
    }

    @Test
    fun closed_cylinder_adds_a_cap() {
        val open = MeshBuilder.lathe(listOf(0.05f to 0f, 0.05f to 0.1f), 16)
        val closed = MeshBuilder.cylinder(0.05f, 0.1f, 16)
        assertEquals(MeshBuilder.vertexCount(open) + 16 * 3, MeshBuilder.vertexCount(closed))
    }

    @Test
    fun sphere_vertices_sit_on_the_radius() {
        val mesh = MeshBuilder.sphere(0.025f, rings = 8, segments = 12)
        var i = 0
        while (i < mesh.size) {
            val r = sqrt(mesh[i] * mesh[i] + mesh[i + 1] * mesh[i + 1] + mesh[i + 2] * mesh[i + 2])
            assertTrue("radius $r", abs(r - 0.025f) < 0.0005f)
            i += MeshBuilder.STRIDE
        }
    }
}

class PhysicsTest {

    @Test
    fun ball_touching_a_target_registers_a_hit() {
        val physics = Physics(ballRadius = 0.025f)
        val targets = listOf(Target(0f, 0f, 0.042f, 0.115f))
        // 0.05 m away is inside 0.025 + 0.042
        assertTrue(physics.step(targets, 0.05f, 0f, 0.8f, 0f).isNotEmpty())
    }

    @Test
    fun ball_passing_wide_does_not_hit() {
        val physics = Physics(ballRadius = 0.025f)
        val targets = listOf(Target(0f, 0f, 0.042f, 0.115f))
        assertTrue(physics.step(targets, 0.30f, 0f, 0.8f, 0f).isEmpty())
    }

    @Test
    fun a_knocked_target_stays_down_and_animates_once() {
        val physics = Physics()
        val t = Target(0f, 0f, 0.042f, 0.115f)
        physics.apply(t, BreakStyle.TOPPLE, 1f, 0f)
        assertTrue(t.down)
        assertEquals(0f, t.topple, 0.0001f)
        physics.animate(listOf(t), 0.5f)
        assertTrue(t.topple > 0f)
        assertFalse(physics.step(listOf(t), 0f, 0f, 1f, 0f).isNotEmpty())
    }

    @Test
    fun speed_damps_after_a_hit() {
        val physics = Physics()
        assertTrue(physics.dampedSpeed(1f, 0) < 1f)
        assertTrue(physics.dampedSpeed(1f, 3) < physics.dampedSpeed(1f, 0))
    }
}

class BallMathTest {

    @Test
    fun distance_from_apparent_radius() {
        // a 50 mm ball, 500 px focal length, 25 px radius -> 0.5 m away
        assertEquals(0.5f, BallMath.distanceForPixelRadius(500f, 0.05f, 25f), 0.001f)
        assertTrue(BallMath.distanceForPixelRadius(500f, 0.05f, 0f) < 0f)
    }

    @Test
    fun pixel_ray_points_down_the_camera_axis() {
        val dir = BallMath.rayInCameraSpace(320f, 240f, 500f, 500f, 320f, 240f)
        assertEquals(0f, dir[0], 0.0001f)
        assertEquals(0f, dir[1], 0.0001f)
        assertEquals(-1f, dir[2], 0.0001f)
    }

    @Test
    fun a_table_point_projects_back_to_the_same_pixel() {
        val camPos = floatArrayOf(0f, 1.2f, 0f)
        // identity rotation, camera looking down -z
        val camRot = floatArrayOf(0f, 0f, 0f, 1f)
        val point = floatArrayOf(0.1f, 0.9f, -0.6f)
        val px = BallMath.projectToPixel(point, camPos, camRot, 500f, 500f, 320f, 240f)
        val dir = BallMath.rayInCameraSpace(px[0], px[1], 500f, 500f, 320f, 240f)
        val dist = kotlin.math.sqrt(
            (point[0] - camPos[0]) * (point[0] - camPos[0]) +
            (point[1] - camPos[1]) * (point[1] - camPos[1]) +
            (point[2] - camPos[2]) * (point[2] - camPos[2])
        )
        val world = BallMath.toWorld(camPos, camRot, dir, dist)
        assertTrue(abs(world[0] - point[0]) < 0.001f)
        assertTrue(abs(world[1] - point[1]) < 0.001f)
        assertTrue(abs(world[2] - point[2]) < 0.001f)
    }

    @Test
    fun smoothing_moves_towards_the_new_value() {
        var v = 0f
        repeat(10) { v = BallMath.smooth(v, 1f, 0.016f) }
        assertTrue(v > 0.7f)
        assertTrue(v < 1f)
    }
}

class GameSetTest {

    @Test
    fun every_set_places_as_many_targets_as_it_promises() {
        for (set in GameSet.values()) {
            assertEquals("layout size for ${set.id}", set.count, set.layout().size)
        }
    }

    @Test
    fun every_set_has_physical_size() {
        for (set in GameSet.values()) {
            assertTrue(set.targetRadius > 0.01f)
            assertTrue(set.targetHeight > set.targetRadius)
        }
    }
}

class SurfaceFitTest {
    @Test
    fun a_small_surface_is_rejected_and_a_big_one_accepted() {
        val need = SurfaceFit.requiredRadius(GameSet.PINS)
        assertTrue(need > 0.2f)
        assertTrue(SurfaceFit.fits(GameSet.PINS, 1.0f, 1.0f))
        assertTrue(!SurfaceFit.fits(GameSet.PINS, need * 0.5f, need * 0.5f))
    }

    @Test
    fun pins_need_more_room_than_tumblers() {
        assertTrue(SurfaceFit.requiredRadius(GameSet.PINS) > SurfaceFit.requiredRadius(GameSet.TUMBLERS))
    }
}
