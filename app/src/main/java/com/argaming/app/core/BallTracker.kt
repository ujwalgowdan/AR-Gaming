package com.argaming.app.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Colour thresholds for finding the ball. Kept as data, not constants, so they can be
 * changed at runtime from the debug overlay while tuning on a real table.
 */
data class BallThresholds(
    val minY: Int = 60,
    val maxY: Int = 235,
    val minU: Int = 0,
    val maxU: Int = 118,
    val minV: Int = 158,
    val maxV: Int = 255,
    val minRadiusPx: Float = 5f,
    val maxRadiusPx: Float = 220f,
    val minFill: Float = 0.55f // blob area vs its bounding circle
)

/** One frame's worth of ball, in camera image pixels. */
data class Detection(
    val u: Float,
    val v: Float,
    val radiusPx: Float,
    val areaPx: Int,
    val fill: Float
)

enum class TrackState {
    /** nothing seen yet this session */
    NONE,
    /** seen in this frame */
    LIVE,
    /** not seen this frame, position carried forward from the last velocity */
    COASTING,
    /** not seen for longer than the coast window: do not score, do not draw */
    LOST
}

data class TrackedBall(
    val u: Float,
    val v: Float,
    val radiusPx: Float,
    val state: TrackState,
    val missedFrames: Int,
    val confidence: Float
) {
    /** Only a live or briefly coasting ball can score a hit. */
    val canScore: Boolean get() = state == TrackState.LIVE || state == TrackState.COASTING
}

/**
 * Finds the ball in a YUV_420_888 frame and keeps a stable track across frames.
 *
 * Frame by frame: threshold the luma and chroma planes on a subsampled grid, take the
 * centroid and the bounding box of the matching pixels, derive the apparent radius from
 * the box (more robust than area when the ball is partly behind a glass), and reject
 * anything that is not round enough or too small. If nothing matches, carry the last
 * position forward with the last velocity for a few frames, then declare the track lost.
 */
class BallTracker(
    var thresholds: BallThresholds = BallThresholds(),
    /** how many missed frames to coast before giving up */
    var coastFrames: Int = 8
) {
    private var lastU = 0f
    private var lastV = 0f
    private var lastR = 0f
    private var velU = 0f
    private var velV = 0f
    private var missed = 0
    private var seen = false

    fun reset() {
        seen = false; missed = 0; velU = 0f; velV = 0f; lastR = 0f
    }

    fun update(detection: Detection?): TrackedBall {
        if (detection != null) {
            if (seen && missed == 0) {
                velU = detection.u - lastU
                velV = detection.v - lastV
            } else if (seen) {
                // reacquired after a gap: keep velocity but damp it
                velU *= 0.5f; velV *= 0.5f
            }
            lastU = detection.u
            lastV = detection.v
            lastR = detection.radiusPx
            missed = 0
            seen = true
            return TrackedBall(lastU, lastV, lastR, TrackState.LIVE, 0, confidence(detection.fill, 0))
        }
        if (!seen) return TrackedBall(0f, 0f, 0f, TrackState.NONE, 0, 0f)
        missed++
        lastU += velU
        lastV += velV
        velU *= 0.82f
        velV *= 0.82f
        val state = if (missed <= coastFrames) TrackState.COASTING else TrackState.LOST
        return TrackedBall(lastU, lastV, lastR, state, missed, confidence(0f, missed))
    }

    private fun confidence(fill: Float, missedFrames: Int): Float {
        val base = when {
            missedFrames == 0 -> 0.55f + 0.45f * fill.coerceIn(0f, 1f)
            missedFrames <= coastFrames -> 0.5f * (1f - missedFrames.toFloat() / (coastFrames + 1))
            else -> 0f
        }
        return base.coerceIn(0f, 1f)
    }
}

/** Blob detection over the YUV planes. Pure byte arrays so it can be unit tested. */
object BlobSegmenter {

    fun detect(
        y: ByteArray, yRowStride: Int, yPixelStride: Int,
        u: ByteArray, uRowStride: Int, uPixelStride: Int,
        v: ByteArray, vRowStride: Int, vPixelStride: Int,
        width: Int, height: Int,
        thresholds: BallThresholds,
        step: Int = 4,
        model: BallColorModel? = null
    ): Detection? {
        var sumX = 0.0
        var sumY = 0.0
        var count = 0
        var minX = Int.MAX_VALUE; var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE; var maxY = Int.MIN_VALUE
        var yy = 0
        while (yy < height) {
            var xx = 0
            while (xx < width) {
                val yIdx = yy * yRowStride + xx * yPixelStride
                val uIdx = (yy / 2) * uRowStride + (xx / 2) * uPixelStride
                val vIdx = (yy / 2) * vRowStride + (xx / 2) * vPixelStride
                if (yIdx < y.size && uIdx < u.size && vIdx < v.size) {
                    val yv = y[yIdx].toInt() and 0xFF
                    val uv = u[uIdx].toInt() and 0xFF
                    val vv = v[vIdx].toInt() and 0xFF
                    val hit = if (model != null) model.matches(yv, uv, vv) else
                        vv in thresholds.minV..thresholds.maxV &&
                            uv in thresholds.minU..thresholds.maxU &&
                            yv in thresholds.minY..thresholds.maxY
                    if (hit) {
                        sumX += xx; sumY += yy; count++
                        if (xx < minX) minX = xx
                        if (xx > maxX) maxX = xx
                        if (yy < minY) minY = yy
                        if (yy > maxY) maxY = yy
                    }
                }
                xx += step
            }
            yy += step
        }
        if (count < 8) return null
        val boxW = (maxX - minX + step).toFloat()
        val boxH = (maxY - minY + step).toFloat()
        val radius = max(boxW, boxH) / 2f
        if (radius < thresholds.minRadiusPx || radius > thresholds.maxRadiusPx) return null
        val areaPx = count * step * step
        val circle = Math.PI.toFloat() * radius * radius
        val fill = if (circle > 0f) min(1f, areaPx / circle) else 0f
        if (fill < thresholds.minFill) return null
        val aspect = boxW / max(1f, boxH)
        if (aspect < 0.55f || aspect > 1.8f) return null
        return Detection((sumX / count).toFloat(), (sumY / count).toFloat(), radius, areaPx, fill)
    }
}
