package com.argaming.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun ballPatch(y: Int, u: Int, v: Int, n: Int = 200) = List(n) { YuvSample(y, u, v) }
private fun tablePatch(y: Int = 110, u: Int = 108, v: Int = 150, n: Int = 100) = List(n) { YuvSample(y, u, v) }

class CalibrationTest {

    @Test
    fun learns_the_ball_colour() {
        val r = BallCalibrator.calibrate(ballPatch(150, 80, 200), tablePatch())
        assertTrue(r is CalibrationResult.Ok)
        val m = (r as CalibrationResult.Ok).model
        assertTrue(m.matches(150, 80, 200))
        assertTrue(!m.matches(150, 120, 130))
    }

    @Test
    fun two_colour_ball_keeps_the_dominant_cluster_not_a_grey_average() {
        // 75% red, 25% white print
        val patch = List(300) { if (it < 225) YuvSample(150, 78, 205) else YuvSample(240, 128, 128) }
        val r = BallCalibrator.calibrate(patch, tablePatch())
        assertTrue(r is CalibrationResult.Ok)
        val m = (r as CalibrationResult.Ok).model
        assertTrue("meanV ${m.meanV}", m.meanV > 190f)
        assertTrue("meanU ${m.meanU}", m.meanU < 95f)
        assertTrue((r as CalibrationResult.Ok).dominantShare > 0.7f)
    }

    @Test
    fun a_dark_patch_is_rejected() {
        val r = BallCalibrator.calibrate(ballPatch(30, 80, 200), tablePatch())
        assertEquals(CalibrationReject.TOO_DARK, (r as CalibrationResult.Rejected).reason)
    }

    @Test
    fun a_blown_out_patch_is_rejected() {
        val r = BallCalibrator.calibrate(ballPatch(245, 90, 190), tablePatch())
        assertEquals(CalibrationReject.TOO_BRIGHT, (r as CalibrationResult.Rejected).reason)
    }

    @Test
    fun a_grey_or_white_ball_is_rejected_because_colour_cannot_separate_it() {
        val r = BallCalibrator.calibrate(ballPatch(200, 128, 129), tablePatch())
        assertEquals(CalibrationReject.NO_COLOUR, (r as CalibrationResult.Rejected).reason)
    }

    @Test
    fun a_ball_the_same_colour_as_the_table_is_rejected() {
        val r = BallCalibrator.calibrate(ballPatch(150, 100, 150), tablePatch(110, 100, 148))
        assertEquals(CalibrationReject.TOO_CLOSE_TO_BACKGROUND, (r as CalibrationResult.Rejected).reason)
    }

    @Test
    fun too_few_pixels_is_rejected() {
        val r = BallCalibrator.calibrate(ballPatch(150, 80, 200, n = 40), tablePatch())
        assertEquals(CalibrationReject.NOT_ENOUGH_PIXELS, (r as CalibrationResult.Rejected).reason)
    }

    @Test
    fun model_survives_a_save_and_load() {
        val m = BallColorModel(150f, 80f, 200f, 30f, 16f, 18f, 90f)
        val back = BallColorModel.decode(m.encode())
        assertNotNull(back)
        assertEquals(m, back)
        assertNull(BallColorModel.decode("nonsense"))
        assertNull(BallColorModel.decode(null))
    }

    @Test
    fun learned_model_drives_the_segmenter() {
        val m = (BallCalibrator.calibrate(ballPatch(150, 80, 200), tablePatch()) as CalibrationResult.Ok).model
        val w = 80; val h = 60
        val y = ByteArray(w * h) { 110 }
        val u = ByteArray(w * (h / 2)) { 108.toByte() }
        val v = ByteArray(w * (h / 2)) { 150.toByte() }
        for (py in 20 until 40) for (px in 30 until 50) {
            y[py * w + px] = 150.toByte()
            u[(py / 2) * w + (px / 2)] = 80.toByte()
            v[(py / 2) * w + (px / 2)] = 200.toByte()
        }
        val det = BlobSegmenter.detect(y, w, 1, u, w, 1, v, w, 1, w, h, BallThresholds(), step = 2, model = m)
        assertNotNull(det)
        assertTrue("u ${det!!.u}", kotlin.math.abs(det.u - 39f) < 3f)
    }
}
