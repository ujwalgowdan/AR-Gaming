package com.argaming.app.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The colour of the user's own ball, learned once from a short look at it.
 * YUV is the camera's own space, so the model can be compared to pixels directly.
 */
data class BallColorModel(
    val meanY: Float,
    val meanU: Float,
    val meanV: Float,
    val tolY: Float,
    val tolU: Float,
    val tolV: Float,
    val saturation: Float
) {
    fun matches(y: Int, u: Int, v: Int): Boolean =
        abs(y - meanY) <= tolY && abs(u - meanU) <= tolU && abs(v - meanV) <= tolV

    /** straight-line distance in chroma space, used to compare ball against table */
    fun chromaDistance(u: Float, v: Float): Float =
        sqrt((u - meanU) * (u - meanU) + (v - meanV) * (v - meanV))

    /** flat text form for SharedPreferences */
    fun encode(): String = listOf(meanY, meanU, meanV, tolY, tolU, tolV, saturation)
        .joinToString(",") { it.toString() }

    /** thresholds for the blob segmenter, in the same YUV space */
    fun toThresholds(): BallThresholds = BallThresholds(
        minY = (meanY - tolY).toInt().coerceIn(0, 255),
        maxY = (meanY + tolY).toInt().coerceIn(0, 255),
        minU = (meanU - tolU).toInt().coerceIn(0, 255),
        maxU = (meanU + tolU).toInt().coerceIn(0, 255),
        minV = (meanV - tolV).toInt().coerceIn(0, 255),
        maxV = (meanV + tolV).toInt().coerceIn(0, 255)
    )

    companion object {
        fun decode(text: String?): BallColorModel? {
            if (text.isNullOrBlank()) return null
            val p = text.split(",").mapNotNull { it.toFloatOrNull() }
            if (p.size != 7) return null
            return BallColorModel(p[0], p[1], p[2], p[3], p[4], p[5], p[6])
        }
    }
}

data class YuvSample(val y: Int, val u: Int, val v: Int)

enum class CalibrationReject {
    NOT_ENOUGH_PIXELS, TOO_DARK, TOO_BRIGHT, NO_COLOUR, TOO_CLOSE_TO_BACKGROUND
}

sealed class CalibrationResult {
    data class Ok(val model: BallColorModel, val dominantShare: Float) : CalibrationResult()
    data class Rejected(val reason: CalibrationReject, val detail: String) : CalibrationResult()
}

/**
 * Turns a patch of the held ball into a colour model.
 *
 * A ball is often more than one colour (a logo, a stripe, a highlight), so this clusters
 * the patch and keeps the largest cluster instead of averaging everything to grey. The
 * patch is then checked against the surface behind it: if the ball's colour is too close
 * to the table's, calibration fails here rather than failing mid game.
 */
object BallCalibrator {

    fun calibrate(patch: List<YuvSample>, background: List<YuvSample>, clusters: Int = 3): CalibrationResult {
        if (patch.size < 120) {
            return CalibrationResult.Rejected(CalibrationReject.NOT_ENOUGH_PIXELS, "only ${patch.size} pixels sampled")
        }
        val groups = kMeans(patch, clusters)
        val dominant = groups.maxByOrNull { it.size } ?: groups.first()
        val share = dominant.size.toFloat() / patch.size

        val meanY = dominant.avgY()
        val meanU = dominant.avgU()
        val meanV = dominant.avgV()

        if (meanY < 48f) return CalibrationResult.Rejected(CalibrationReject.TOO_DARK, "luma ${meanY.toInt()}")
        if (meanY > 232f) return CalibrationResult.Rejected(CalibrationReject.TOO_BRIGHT, "luma ${meanY.toInt()}")

        val saturation = abs(meanU - 128f) + abs(meanV - 128f)
        if (saturation < 22f) {
            return CalibrationResult.Rejected(
                CalibrationReject.NO_COLOUR,
                "almost no colour difference from grey (${saturation.toInt()})"
            )
        }

        if (background.size >= 60) {
            val bgU = background.map { it.u }.average().toFloat()
            val bgV = background.map { it.v }.average().toFloat()
            val d = sqrt((meanU - bgU) * (meanU - bgU) + (meanV - bgV) * (meanV - bgV))
            if (d < 18f) {
                return CalibrationResult.Rejected(
                    CalibrationReject.TOO_CLOSE_TO_BACKGROUND,
                    "ball and table differ by ${d.toInt()} in chroma"
                )
            }
        }

        val model = BallColorModel(
            meanY = meanY,
            meanU = meanU,
            meanV = meanV,
            tolY = max(24f, dominant.stdY() * 2.6f),
            tolU = max(14f, dominant.stdU() * 2.6f),
            tolV = max(14f, dominant.stdV() * 2.6f),
            saturation = saturation
        )
        return CalibrationResult.Ok(model, share)
    }

    /** Simple deterministic k-means over YUV. Good enough for one patch. */
    private fun kMeans(points: List<YuvSample>, k: Int): List<List<YuvSample>> {
        if (points.isEmpty()) return emptyList()
        val kk = k.coerceAtMost(points.size)
        // spread the seeds through the patch instead of taking the first k pixels
        val seeds = MutableList(kk) { i ->
            val p = points[(i * points.size / kk).coerceIn(0, points.size - 1)]
            floatArrayOf(p.y.toFloat(), p.u.toFloat(), p.v.toFloat())
        }
        var assignment = IntArray(points.size)
        repeat(8) {
            for (i in points.indices) {
                val p = points[i]
                var best = 0
                var bestD = Float.MAX_VALUE
                for (c in seeds.indices) {
                    val dy = p.y - seeds[c][0]; val du = p.u - seeds[c][1]; val dv = p.v - seeds[c][2]
                    val d = dy * dy + du * du * 2f + dv * dv * 2f // chroma weighted: it carries the colour
                    if (d < bestD) { bestD = d; best = c }
                }
                assignment[i] = best
            }
            for (c in seeds.indices) {
                var sy = 0f; var su = 0f; var sv = 0f; var n = 0
                for (i in points.indices) if (assignment[i] == c) {
                    sy += points[i].y; su += points[i].u; sv += points[i].v; n++
                }
                if (n > 0) seeds[c] = floatArrayOf(sy / n, su / n, sv / n)
            }
        }
        val groups = ArrayList<MutableList<YuvSample>>(kk)
        repeat(kk) { groups.add(ArrayList()) }
        for (i in points.indices) groups[assignment[i]].add(points[i])
        return groups.filter { it.isNotEmpty() }
    }

    private fun List<YuvSample>.avgY() = map { it.y }.average().toFloat()
    private fun List<YuvSample>.avgU() = map { it.u }.average().toFloat()
    private fun List<YuvSample>.avgV() = map { it.v }.average().toFloat()
    private fun List<YuvSample>.stdY(): Float {
        val m = avgY(); return sqrt(map { (it.y - m) * (it.y - m) }.average().toFloat())
    }
    private fun List<YuvSample>.stdU(): Float {
        val m = avgU(); return sqrt(map { (it.u - m) * (it.u - m) }.average().toFloat())
    }
    private fun List<YuvSample>.stdV(): Float {
        val m = avgV(); return sqrt(map { (it.v - m) * (it.v - m) }.average().toFloat())
    }
}
