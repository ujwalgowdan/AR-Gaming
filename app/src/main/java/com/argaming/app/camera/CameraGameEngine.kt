package com.argaming.app.camera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.argaming.app.core.BallCalibrator
import com.argaming.app.core.BallColorModel
import com.argaming.app.core.BallThresholds
import com.argaming.app.core.BlobSegmenter
import com.argaming.app.core.CalibrationResult
import com.argaming.app.core.Detection
import com.argaming.app.core.GameSet
import com.argaming.app.core.YuvSample
import kotlin.math.hypot
import kotlin.random.Random

/** A target on screen, in view pixels. */
data class ScreenTarget(val x: Float, val y: Float, val radius: Float, var down: Boolean = false, var fall: Float = 0f)

data class ScreenShard(var x: Float, var y: Float, var vx: Float, var vy: Float, var rot: Float, var life: Float)

/**
 * The game without ARCore: everything lives in screen space, driven by the camera image.
 * The ball is found by colour in the analysis frames and mapped into view pixels.
 */
class CameraGameEngine(val set: GameSet) {

    companion object {
        /**
         * Assumed horizontal field of view of the phone's main camera, in radians.
         * Used only to turn a turn of the phone into a shift of the set. If the set moves too
         * much for a given turn, raise this; if too little, lower it.
         */
        const val HORIZONTAL_FOV_RAD = 1.10f
    }

    var targets by mutableStateOf<List<ScreenTarget>>(emptyList())
    var shards by mutableStateOf<List<ScreenShard>>(emptyList())
    var ballX by mutableStateOf(0f)
    var ballY by mutableStateOf(0f)
    var ballRadius by mutableStateOf(0f)
    var ballSeen by mutableStateOf(false)
    var score by mutableStateOf(0)
    var rolls by mutableStateOf(0)
    var placed by mutableStateOf(false)
    var roundOver by mutableStateOf(false)
    var flash by mutableStateOf(0f)
    var popX by mutableStateOf(0f)
    var popY by mutableStateOf(0f)
    var popLife by mutableStateOf(0f)
    /** true while the 0.5x replay is running, so shards move at half speed */
    var slowMotion by mutableStateOf(false)
    private var lastHit: ScreenTarget? = null
    var model: BallColorModel? = null

    /** screen-space shift applied to the whole set, from the motion sensors */
    var offsetX by mutableStateOf(0f)
    var offsetY by mutableStateOf(0f)

    private val thresholds = BallThresholds(
        minY = 55, maxY = 240, minU = 0, maxU = 132, minV = 138, maxV = 255,
        minRadiusPx = 4f, maxRadiusPx = 260f, minFill = 0.45f
    )
    private var lastBallAt = 0L
    private var lastSeenAt = 0L
    private var velX = 0f
    private var velY = 0f
    private var wasSeen = false
    private var lastHitX = 0f
    private var lastHitY = 0f

    // calibration
    private var sampling = 0
    private val patch = ArrayList<YuvSample>()
    private val ring = ArrayList<YuvSample>()
    var calibration: CalibrationResult? = null
    var samplingNow by mutableStateOf(false)

    fun startCalibration() {
        patch.clear(); ring.clear(); sampling = 25; samplingNow = true; calibration = null
    }

    /** yaw and pitch in degrees, plus the pixels per radian for this view */
    fun applyStabilisation(yawDeg: Float, pitchDeg: Float, pixelsPerRadian: Float) {
        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val pitchRad = Math.toRadians(pitchDeg.toDouble()).toFloat()
        offsetX = -yawRad * pixelsPerRadian
        offsetY = pitchRad * pixelsPerRadian
    }

    fun place(cx: Float, cy: Float, viewW: Float, viewH: Float) {
        val spread = minOf(viewW, viewH) * 0.16f
        val layout = set.layout()
        val scale = spread / 0.14f
        targets = layout.map { (x, z) ->
            ScreenTarget(cx + x * scale, cy - z * scale, minOf(viewW, viewH) * 0.035f)
        }
        placed = true
        offsetX = 0f
        offsetY = 0f
        roundOver = false
        score = 0
        rolls = 0
        shards = emptyList()
    }

    fun reset() {
        targets = targets.map { it.copy(down = false, fall = 0f) }
        shards = emptyList()
        score = 0
        rolls = 0
        roundOver = false
    }

    /** Re-runs the last break: shards again, plus a flash, for the 0.5x replay. */
    fun replayHit() {
        val t = lastHit ?: targets.firstOrNull { it.down } ?: return
        spawnShards(t)
        flash = 1f
        slowMotion = true
    }

    /** Called for every analysis frame. */
    fun onFrame(
        y: ByteArray, yRow: Int, yPix: Int,
        u: ByteArray, uRow: Int, uPix: Int,
        v: ByteArray, vRow: Int, vPix: Int,
        imageW: Int, imageH: Int, rotationDegrees: Int, viewW: Float, viewH: Float
    ) {
        if (sampling > 0) {
            samplePatch(y, yRow, yPix, u, uRow, uPix, v, vRow, vPix, imageW, imageH)
            sampling--
            if (sampling == 0) {
                val result = BallCalibrator.calibrate(patch, ring)
                calibration = result
                samplingNow = false
                if (result is CalibrationResult.Ok) model = result.model
            }
            return
        }
        val det: Detection = BlobSegmenter.detect(
            y, yRow, yPix, u, uRow, uPix, v, vRow, vPix, imageW, imageH, thresholds, step = 4, model = model
        ) ?: run {
            // short coast so a dropped frame does not blink the overlay off
            val since = System.currentTimeMillis() - lastSeenAt
            if (since < 160 && ballSeen) {
                ballX += velX
                ballY += velY
                velX *= 0.85f
                velY *= 0.85f
            } else {
                ballSeen = false
                wasSeen = false
            }
            return
        }
        // rotate the detection into the same space the preview is drawn in, then map to view pixels
        val dispW = if (rotationDegrees % 180 == 0) imageW else imageH
        val dispH = if (rotationDegrees % 180 == 0) imageH else imageW
        val ux: Float
        val uy: Float
        when (rotationDegrees) {
            90 -> { ux = imageH - det.v; uy = det.u }
            180 -> { ux = imageW - det.u; uy = imageH - det.v }
            270 -> { ux = det.v; uy = imageW - det.u }
            else -> { ux = det.u; uy = det.v }
        }
        val scale = maxOf(viewW / dispW, viewH / dispH)
        val offX = (viewW - dispW * scale) / 2f
        val offY = (viewH - dispH * scale) / 2f
        val newX = ux * scale + offX
        val newY = uy * scale + offY
        if (ballSeen) {
            velX = (newX - ballX) * 0.6f + velX * 0.4f
            velY = (newY - ballY) * 0.6f + velY * 0.4f
        }
        ballX = newX
        ballY = newY
        ballRadius = det.radiusPx * scale
        ballSeen = true
        lastSeenAt = System.currentTimeMillis()

        val now = System.currentTimeMillis()
        if (!wasSeen && now - lastBallAt > 500) rolls++
        if (wasSeen) lastBallAt = now
        wasSeen = true

        checkHits()
    }

    private fun checkHits() {
        if (!placed || roundOver) return
        var hitAny = false
        val updated = targets.map { t ->
            if (!t.down && hypot(ballX - (t.x + offsetX), ballY - (t.y + offsetY)) < ballRadius + t.radius * 1.4f) {
                hitAny = true
                lastHitX = t.x; lastHitY = t.y
                lastHit = t
                flash = 1f
                popX = t.x + offsetX; popY = t.y + offsetY - t.radius * 2f
                popLife = 1f
                score++
                spawnShards(t)
                t.copy(down = true, fall = 0f)
            } else t
        }
        if (hitAny) {
            targets = updated
            if (targets.all { it.down }) roundOver = true
        }
    }

    fun spawnShards(t: ScreenTarget) {
        val r = Random(System.nanoTime())
        shards = (0 until 12).map {
            val a = r.nextFloat() * 6.28f
            ScreenShard(
                x = t.x, y = t.y,
                vx = kotlin.math.cos(a) * 220f, vy = kotlin.math.sin(a) * 220f - 120f,
                rot = r.nextFloat() * 6.28f, life = 1.1f
            )
        }
    }

    fun step(dt: Float) {
        val shardDt = if (slowMotion) dt * 0.5f else dt
        if (slowMotion && shards.isEmpty()) slowMotion = false
        if (flash > 0f) flash = (flash - dt * 2.4f).coerceAtLeast(0f)
        if (popLife > 0f) {
            popLife = (popLife - dt * 1.1f).coerceAtLeast(0f)
            popY -= dt * 60f
        }
        if (shards.isNotEmpty()) {
            shards = shards.mapNotNull { s ->
                val life = s.life - shardDt
                if (life <= 0f) null
                else s.copy(
                    x = s.x + s.vx * shardDt, y = s.y + s.vy * shardDt + 260f * shardDt,
                    vy = s.vy + 900f * shardDt, rot = s.rot + shardDt * 6f, life = life
                )
            }
        }
    }

    private fun samplePatch(
        y: ByteArray, yRow: Int, yPix: Int,
        u: ByteArray, uRow: Int, uPix: Int,
        v: ByteArray, vRow: Int, vPix: Int,
        imageW: Int, imageH: Int
    ) {
        val cx = imageW / 2
        val cy = imageH / 2
        val rIn = minOf(imageW, imageH) * 0.10f
        val rOut = rIn * 1.7f
        var yy = (cy - rOut * 2).toInt().coerceAtLeast(0)
        while (yy <= (cy + rOut * 2).toInt().coerceAtMost(imageH - 1)) {
            var xx = (cx - rOut * 2).toInt().coerceAtLeast(0)
            while (xx <= (cx + rOut * 2).toInt().coerceAtMost(imageW - 1)) {
                val dx = (xx - cx).toFloat(); val dy = (yy - cy).toFloat()
                val d = hypot(dx, dy)
                val inBall = d <= rIn
                val inRing = d > rIn * 1.25f && d <= rOut * 1.6f
                if (inBall || inRing) {
                    val yi = yy * yRow + xx * yPix
                    val ui = (yy / 2) * uRow + (xx / 2) * uPix
                    val vi = (yy / 2) * vRow + (xx / 2) * vPix
                    if (yi < y.size && ui < u.size && vi < v.size) {
                        val s = YuvSample(y[yi].toInt() and 0xFF, u[ui].toInt() and 0xFF, v[vi].toInt() and 0xFF)
                        if (inBall) patch.add(s) else ring.add(s)
                    }
                }
                xx += 3
            }
            yy += 3
        }
    }
}
