package com.argaming.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

private const val W = 160
private const val H = 120

private fun planes(orangeAt: Pair<Int, Int>?, radius: Int = 12): Array<ByteArray> {
    // matches a real YUV_420_888 frame: full size luma, half size chroma, row stride = width
    val y = ByteArray(W * H) { 90 }
    val u = ByteArray(W * (H / 2)) { (128).toByte() }
    val v = ByteArray(W * (H / 2)) { (128).toByte() }
    if (orangeAt != null) {
        for (py in 0 until H) for (px in 0 until W) {
            val dx = px - orangeAt.first; val dy = py - orangeAt.second
            if (dx * dx + dy * dy <= radius * radius) {
                y[py * W + px] = 140.toByte()
                u[(py / 2) * W + (px / 2)] = 78.toByte()
                v[(py / 2) * W + (px / 2)] = 205.toByte()
            }
        }
    }
    return arrayOf(y, u, v)
}

class BlobSegmenterTest {

    @Test
    fun finds_an_orange_disc_and_its_radius() {
        val (y, u, v) = planes(80 to 60)
        val det = BlobSegmenter.detect(y, W, 1, u, W, 1, v, W, 1, W, H, BallThresholds(), step = 2)
        assertNotNull(det)
        assertTrue("centroid u ${det!!.u}", abs(det.u - 80f) < 3f)
        assertTrue("centroid v ${det.v}", abs(det.v - 60f) < 3f)
        assertTrue("radius ${det.radiusPx}", det.radiusPx in 8f..16f)
    }

    @Test
    fun nothing_orange_returns_null() {
        val (y, u, v) = planes(null)
        assertNull(BlobSegmenter.detect(y, W, 1, u, W, 1, v, W, 1, W, H, BallThresholds(), step = 2))
    }

    @Test
    fun a_different_colour_is_not_the_ball() {
        val (y, u, v) = planes(80 to 60)
        // tighten the thresholds past the ball's colour: the tracker must lose it
        val strict = BallThresholds(minV = 250)
        assertNull(BlobSegmenter.detect(y, W, 1, u, W, 1, v, W, 1, W, H, strict, step = 2))
    }

    @Test
    fun a_tiny_speck_is_rejected() {
        val (y, u, v) = planes(80 to 60, radius = 2)
        assertNull(BlobSegmenter.detect(y, W, 1, u, W, 1, v, W, 1, W, H, BallThresholds(), step = 1))
    }
}

class BallTrackerTest {

    private fun det(u: Float, v: Float) = Detection(u, v, 10f, 300, 0.9f)

    @Test
    fun live_then_coasting_then_lost() {
        val t = BallTracker(coastFrames = 3)
        assertEquals(TrackState.NONE, t.update(null).state)
        assertEquals(TrackState.LIVE, t.update(det(50f, 50f)).state)
        assertEquals(TrackState.LIVE, t.update(det(60f, 50f)).state)
        val c1 = t.update(null)
        assertEquals(TrackState.COASTING, c1.state)
        assertTrue("carried forward with velocity", c1.u > 60f)
        assertTrue(c1.canScore)
        t.update(null); t.update(null)
        val lost = t.update(null)
        assertEquals(TrackState.LOST, lost.state)
        assertFalse(lost.canScore)
        assertEquals(0f, lost.confidence, 0.001f)
    }

    @Test
    fun reacquisition_returns_to_live() {
        val t = BallTracker(coastFrames = 3)
        t.update(det(50f, 50f)); t.update(null); t.update(null)
        val back = t.update(det(70f, 52f))
        assertEquals(TrackState.LIVE, back.state)
        assertEquals(0, back.missedFrames)
    }

    @Test
    fun confidence_drops_while_coasting() {
        val t = BallTracker(coastFrames = 6)
        val live = t.update(det(10f, 10f))
        val coast = t.update(null)
        assertTrue(live.confidence > coast.confidence)
    }

    @Test
    fun thresholds_are_mutable_at_runtime() {
        val t = BallTracker()
        t.thresholds = t.thresholds.copy(minV = 200)
        assertEquals(200, t.thresholds.minV)
    }
}
