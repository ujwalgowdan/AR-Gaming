package com.argaming.app.ar

import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import com.argaming.app.audio.SoundPlayer
import com.argaming.app.core.*
import com.argaming.app.core.Target
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What the Compose layer shows on top of the camera. */
data class ArenaHud(
    val state: ArenaState = ArenaState.SCANNING,
    val score: Int = 0,
    val left: Int = 0,
    val message: String = "Move the phone to find a flat surface",
    val ballSeen: Boolean = false,
    val diag: String = ""
)

enum class ArenaState { SCANNING, READY_TO_PLACE, TOO_SMALL, PLAYING, ROUND_OVER }

/**
 * Live AR arena: camera background, horizontal plane detection, tap to place the set,
 * ball tracked from the camera image, break on contact.
 */
class ArArenaView(context: Context, private val set: GameSet) : GLSurfaceView(context) {

    private var session: Session? = null
    private var installRequested = false
    private val renderer = ArenaRenderer(context, set,
        { hud -> post { onHud?.invoke(hud) } },
        { sc, rl -> post { onRoundOver?.invoke(sc, rl) } },
        { framesDrawn++ }) { black -> cameraLooksBlack = black }

    var onHud: ((ArenaHud) -> Unit)? = null
    @Volatile var framesDrawn = 0
    /** true when the camera feed is arriving but is effectively black */
    @Volatile var cameraLooksBlack = false
    var onRoundOver: ((score: Int, rolls: Int) -> Unit)? = null

    fun replayLastHit() = queueEvent { renderer.replayHit() }
    fun startBallCapture(onResult: (CalibrationResult) -> Unit) =
        queueEvent { renderer.startCapture { r -> post { onResult(r) } } }
    fun setBallModel(m: BallColorModel?) = queueEvent { renderer.ballModel = m }
    fun resetArena() = queueEvent { renderer.resetTargets() }

    init {
        preserveEGLContextOnPause = true
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onResume() {
        super.onResume()
        if (session == null) {
            try {
                val s = Session(context)
                val config = Config(s).apply {
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    focusMode = Config.FocusMode.AUTO
                    lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
                }
                s.configure(config)
                session = s
                renderer.session = s
            } catch (e: Exception) {
                installRequested = true
                renderer.unavailable = true
            }
        }
        try {
            session?.resume()
        } catch (e: Exception) {
            session = null
        }
    }

    override fun onPause() {
        super.onPause()
        session?.pause()
    }

    fun close() {
        session?.close()
        session = null
        renderer.release()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            renderer.queueTap(event.x, event.y)
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        close()
    }
}

private class ArenaRenderer(
    private val context: Context,
    private val set: GameSet,
    private val onHud: (ArenaHud) -> Unit,
    private val onRoundOver: (Int, Int) -> Unit,
    private val onFrameDrawn: () -> Unit,
    private val onLuma: (Boolean) -> Unit
) : GLSurfaceView.Renderer {

    var session: Session? = null

    private var program = 0
    private var bgProgram = 0
    private var cameraTexture = 0
    private var uMvp = 0
    private var uModel = 0
    private var uColor = 0
    private var uAlpha = 0
    private var uShine = 0
    private var bgTex = 0
    private var bgQuad = 0

    private var anchor: Anchor? = null
    private val targets = ArrayList<Target>()
    private val shards = ArrayList<Shard>()
    private val tracker = BallTracker(
        thresholds = BallThresholds(
            minY = 55, maxY = 240, minU = 0, maxU = 132, minV = 138, maxV = 255,
            minRadiusPx = 4f, maxRadiusPx = 260f, minFill = 0.45f
        ),
        coastFrames = 6
    )
    private val physics = Physics(ballRadius = 0.024f)
    private var sound: SoundPlayer? = null
    private var score = 0
    private var tapX = -1f
    private var tapY = -1f
    private val tapReady = AtomicBoolean(false)
    private var viewportW = 1
    private var viewportH = 1
    private var lastTime = 0L
    private var ballWorld = FloatArray(3)
    private var ballVisible = false
    private var message = "Move the phone to find a flat surface"
    private var state = ArenaState.SCANNING
    private var lastHudPost = 0L
    private var rolls = 0
    private var ballWasVisible = false
    private var lastSeenAt = 0L
    private var lastHitIndex = -1
    private var roundOverSent = false
    private var textureNameSet = false
    var unavailable = false
    var ballModel: BallColorModel? = null
    private var captureFrames = 0
    private val ballSamples = ArrayList<YuvSample>()
    private val bgSamples = ArrayList<YuvSample>()
    private var captureDone: ((CalibrationResult) -> Unit)? = null
    private var updateErrors = 0
    private var blackFrames = 0
    private var flashX = 0f
    private var flashY = 0f
    private var flashZ = 0f
    private var flashLife = 0f
    private var lastUpdateError = ""
    private var glError = 0
    private var bgLinkOk = false
    private var bgDraws = 0
    private var sessionPresent = false

    private fun noteLuma(black: Boolean) {
        blackFrames = if (black) blackFrames + 1 else 0
    }

    private fun diagLine(tracking: String): String {
        val tex = if (cameraTexture != 0) cameraTexture else -1
        return "sess=${if (sessionPresent) 1 else 0} track=$tracking tex=$tex gl=${if (bgLinkOk) 1 else 0}" +
            " draws=$bgDraws err=$glError upd=$updateErrors dark=${if (blackFrames > 2) 1 else 0}"
    }

    fun startCapture(onDone: (CalibrationResult) -> Unit) {
        ballSamples.clear(); bgSamples.clear()
        captureFrames = 25
        captureDone = onDone
    }

    // reusable matrices
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private val anchorMatrix = FloatArray(16)
    private val tmp = FloatArray(16)
    private val invAnchor = FloatArray(16)

    // meshes
    private var glassMesh: FloatArray = FloatArray(0)
    private class Part(val mesh: FloatArray, val r: Float, val g: Float, val b: Float, val a: Float, val shine: Float)
    private var parts: List<Part> = emptyList()
    private var ballMesh: FloatArray = FloatArray(0)
    private var shardMesh: FloatArray = FloatArray(0)
    private var vbo = 0
    private var vboCount = 0

    fun queueTap(x: Float, y: Float) {
        tapX = x; tapY = y; tapReady.set(true)
    }

    fun release() {
        anchor?.detach()
        anchor = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uMvp = GLES30.glGetUniformLocation(program, "uMvp")
        uModel = GLES30.glGetUniformLocation(program, "uModel")
        uColor = GLES30.glGetUniformLocation(program, "uColor")
        uAlpha = GLES30.glGetUniformLocation(program, "uAlpha")
        uShine = GLES30.glGetUniformLocation(program, "uShine")
        bgProgram = buildProgram(BG_VERTEX, BG_FRAGMENT)
        val linkStatus = IntArray(1)
        android.opengl.GLES20.glGetProgramiv(bgProgram, android.opengl.GLES20.GL_LINK_STATUS, linkStatus, 0)
        bgLinkOk = linkStatus[0] == android.opengl.GLES20.GL_TRUE
        bgTex = GLES30.glGetUniformLocation(bgProgram, "uTexture")

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        cameraTexture = tex[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        session?.setCameraTextureName(cameraTexture)

        val quad = floatArrayOf(
            -1f, -1f, 0f, 0f, 0f, 1f, -1f, 0f, 1f, 0f, -1f, 1f, 0f, 0f, 1f,
            -1f, 1f, 0f, 0f, 1f, 1f, -1f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 1f
        )
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        bgQuad = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bgQuad)
        val fb = FloatBuffer.allocate(quad.size)
        fb.put(quad); fb.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, fb, GLES30.GL_STATIC_DRAW)

        parts = buildParts()
        ballMesh = MeshBuilder.sphere(1f, 12, 18)
        shardMesh = MeshBuilder.lathe(listOf(0.004f to 0f, 0.03f to 0.02f), 4)
        uploadMesh(glassMesh)
        sound = SoundPlayer(context)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width
        viewportH = height
        GLES30.glViewport(0, 0, width, height)
        val rotation = try {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager)
                .defaultDisplay.rotation
        } catch (e: Exception) { 0 }
        lastRotation = rotation
        session?.setDisplayGeometry(rotation, width, height)
    }

    private var lastRotation = -1

    override fun onDrawFrame(gl: GL10?) {
        sessionPresent = session != null
        val rot = try {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager)
                .defaultDisplay.rotation
        } catch (e: Exception) { -1 }
        if (rot != -1 && rot != lastRotation && viewportW > 1 && viewportH > 1) {
            lastRotation = rot
            session?.setDisplayGeometry(rot, viewportW, viewportH)
        }
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        if (!textureNameSet && cameraTexture != 0) {
            s.setCameraTextureName(cameraTexture)
            textureNameSet = true
        }
        val frame: Frame = try {
            s.update()
        } catch (e: Exception) {
            updateErrors++
            lastUpdateError = e.message ?: e.javaClass.simpleName
            postHud(ArenaHud(state, score, set.count - score,
                "ARCore update failed: $lastUpdateError", false, diagLine("err")))
            return
        }
        if (unavailable) {
            postHud(ArenaHud(ArenaState.SCANNING, 0, 0, "ARCore is not available on this phone", false))
            return
        }
        val tracking = frame.camera.trackingState.name
        if (frame.camera.trackingState != TrackingState.TRACKING) {
            drawBackground(frame)
            postHud(ArenaHud(state, score, set.count - score,
                "Move the phone slowly to find a surface", false, diagLine(tracking)))
            return
        }

        drawBackground(frame)

        frame.camera.getProjectionMatrix(proj, 0, 0.05f, 50f)
        frame.camera.getViewMatrix(view, 0)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        handleTap(frame)
        updateBall(frame)

        val a = anchor
        if (a != null && a.trackingState == com.google.ar.core.TrackingState.TRACKING) {
            a.pose.toMatrix(anchorMatrix, 0)
            Matrix.invertM(invAnchor, 0, anchorMatrix, 0)
            drawTargets()
            drawBall()
            drawFlash()
            stepPhysics()
        }
        drawShards()

        if (state == ArenaState.PLAYING && targets.isNotEmpty() && targets.all { it.down } && !roundOverSent) {
            roundOverSent = true
            state = ArenaState.ROUND_OVER
            message = "Round over. $score of ${set.count} in $rolls rolls."
            onRoundOver(score, rolls)
        }

        val now = System.currentTimeMillis()
        if (now - lastHudPost > 200) {
            lastHudPost = now
            val left = targets.count { !it.down }
            postHud(ArenaHud(state, score, left, message, ballVisible,
                diagLine(if (anchor != null) "anchored" else "ok")))
        }
    }

    private fun postHud(h: ArenaHud) = onHud(h)

    // ---------- placement ----------
    private fun handleTap(frame: Frame) {
        if (!tapReady.compareAndSet(true, false)) return
        if (anchor != null) return
        val hits = frame.hitTest(tapX, tapY)
        for (hit in hits) {
            val trackable = hit.trackable
            if (trackable is Plane && trackable.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                trackable.isPoseInPolygon(hit.hitPose) &&
                trackable.trackingState == TrackingState.TRACKING
            ) {
                if (!SurfaceFit.fits(set, trackable.extentX, trackable.extentZ)) {
                    state = ArenaState.TOO_SMALL
                    message = "This surface is too small for ${set.title}. Tap a bigger spot."
                    return
                }
                val newAnchor = hit.createAnchor()
                anchor = newAnchor
                targets.clear()
                set.layout().forEach { (x, z) ->
                    targets.add(Target(x, z, set.targetRadius, set.targetHeight))
                }
                score = 0
                rolls = 0
                roundOverSent = false
                lastHitIndex = -1
                state = ArenaState.PLAYING
                message = "Roll the ball across the surface. Looking for a strongly coloured ball."
                return
            }
        }
        message = "No flat surface there yet. Keep moving the phone."
    }

    // ---------- ball ----------
    private fun updateBall(frame: Frame) {
        val image = try {
            frame.acquireCameraImage()
        } catch (e: Exception) {
            null
        } ?: return
        try {
            val y = image.planes[0]; val u = image.planes[1]; val v = image.planes[2]
            val yb = ByteArray(y.buffer.remaining()); y.buffer.get(yb)
            val ub = ByteArray(u.buffer.remaining()); u.buffer.get(ub)
            val vb = ByteArray(v.buffer.remaining()); v.buffer.get(vb)
            var sum = 0L
            var n = 0
            var i = 0
            while (i < yb.size) { sum += (yb[i].toInt() and 0xFF); n++; i += 64 }
            val meanLuma = if (n > 0) sum / n else 0L
            onLuma(meanLuma < 6)
            noteLuma(meanLuma < 6)
            if (captureFrames > 0) {
                samplePatch(yb, y.rowStride, y.pixelStride, ub, u.rowStride, u.pixelStride,
                    vb, v.rowStride, v.pixelStride, image.width, image.height)
                captureFrames--
                if (captureFrames == 0) {
                    val result = BallCalibrator.calibrate(ballSamples, bgSamples)
                    if (result is CalibrationResult.Ok) ballModel = result.model
                    captureDone?.invoke(result)
                    captureDone = null
                }
            }
            val det = BlobSegmenter.detect(
                yb, y.rowStride, y.pixelStride,
                ub, u.rowStride, u.pixelStride,
                vb, v.rowStride, v.pixelStride,
                image.width, image.height, tracker.thresholds, step = 4, model = ballModel
            )
            val tracked = tracker.update(det)
            ballVisible = tracked.canScore && tracked.radiusPx > 0f
            if (tracked.canScore) {
                val focal = frame.camera.imageIntrinsics.focalLength
                val principal = frame.camera.imageIntrinsics.principalPoint
                val distance = BallMath.distanceForPixelRadius(focal[0], BALL_DIAMETER_M, tracked.radiusPx)
                if (distance > 0.1f && distance < 6f) {
                    val dir = BallMath.rayInCameraSpace(
                        tracked.u, tracked.v, focal[0], focal[1], principal[0], principal[1]
                    )
                    val pose = frame.camera.pose
                    val w = BallMath.toWorld(pose.translation, pose.rotationQuaternion, dir, distance)
                    ballWorld[0] = w[0]; ballWorld[1] = w[1]; ballWorld[2] = w[2]
                } else {
                    ballVisible = false
                }
            }
            val nowMs = System.currentTimeMillis()
            if (tracked.canScore && !ballWasVisible && nowMs - lastSeenAt > 500) rolls++
            if (tracked.canScore) lastSeenAt = nowMs
            ballWasVisible = tracked.canScore
            if (tracked.state == TrackState.LOST) message = "Lost the ball. Keep it in view."
            else if (state == ArenaState.PLAYING && tracked.canScore) message = "Roll the ball across the surface. Looking for a strongly coloured ball."
        } finally {
            image.close()
        }
    }

    /** Centre patch plus a ring of the surface behind it, for calibration. */
    private fun samplePatch(
        y: ByteArray, yRow: Int, yPix: Int,
        u: ByteArray, uRow: Int, uPix: Int,
        v: ByteArray, vRow: Int, vPix: Int,
        width: Int, height: Int
    ) {
        val cx = width / 2
        val cy = height / 2
        val rInner = (minOf(width, height) * 0.10f)
        val rOuter = rInner * 1.7f
        var yy = (cy - rOuter * 2).toInt().coerceAtLeast(0)
        val yEnd = (cy + rOuter * 2).toInt().coerceAtMost(height - 1)
        while (yy <= yEnd) {
            var xx = (cx - rOuter * 2).toInt().coerceAtLeast(0)
            val xEnd = (cx + rOuter * 2).toInt().coerceAtMost(width - 1)
            while (xx <= xEnd) {
                val dx = (xx - cx).toFloat(); val dy = (yy - cy).toFloat()
                val d = kotlin.math.sqrt(dx * dx + dy * dy)
                val inBall = d <= rInner
                val inRing = d > rInner * 1.25f && d <= rOuter * 1.6f
                if (inBall || inRing) {
                    val yi = yy * yRow + xx * yPix
                    val ui = (yy / 2) * uRow + (xx / 2) * uPix
                    val vi = (yy / 2) * vRow + (xx / 2) * vPix
                    if (yi < y.size && ui < u.size && vi < v.size) {
                        val s = YuvSample(
                            y[yi].toInt() and 0xFF, u[ui].toInt() and 0xFF, v[vi].toInt() and 0xFF
                        )
                        if (inBall) ballSamples.add(s) else bgSamples.add(s)
                    }
                }
                xx += 3
            }
            yy += 3
        }
    }

    private fun stepPhysics() {
        if (!ballVisible) return
        val local = floatArrayOf(ballWorld[0], ballWorld[1], ballWorld[2], 1f)
        val out = FloatArray(4)
        Matrix.multiplyMV(out, 0, invAnchor, 0, local, 0)
        val hits = physics.step(targets, out[0], out[2], 0f, 0f)
        if (hits.isEmpty()) return
        for (h in hits) {
            val t = targets[h.index]
            physics.apply(t, set.style, 1f, 0f)
            score++
            spawnShards(t)
            lastHitIndex = h.index
            sound?.playBreak(variant = score)
        }
    }

    fun replayHit() {
        val idx = lastHitIndex
        if (idx in targets.indices) {
            spawnShards(targets[idx])
            sound?.playBreak(slow = true)
        }
    }

    fun resetTargets() {
        targets.forEach { it.reset() }
        shards.clear()
        score = 0
        rolls = 0
        roundOverSent = false
        lastHitIndex = -1
        state = if (anchor != null) ArenaState.PLAYING else ArenaState.SCANNING
        message = "Roll the ball across the surface. Looking for a strongly coloured ball."
    }

    private fun spawnShards(t: Target) {
        shards.clear()
        val n = 20
        repeat(n) { i ->
            val a = (i / n.toFloat()) * Math.PI.toFloat() * 2f
            val speed = 0.45f + (i % 5) * 0.12f
            shards.add(
                Shard(
                    x = t.x, y = t.height * (0.25f + (i % 4) * 0.16f), z = t.z,
                    vx = cos(a) * speed, vy = 0.55f + (i % 3) * 0.25f,
                    vz = sin(a) * speed,
                    life = 1.1f + (i % 4) * 0.08f, spin = a,
                    size = 0.7f + (i % 5) * 0.18f,
                    tint = 0.85f + (i % 3) * 0.06f
                )
            )
        }
        flashX = t.x; flashY = t.height * 0.5f; flashZ = t.z; flashLife = 0.25f
    }

    private fun drawShards() {
        if (shards.isEmpty()) return
        val now = System.currentTimeMillis()
        val dt = if (lastTime == 0L) 0.016f else ((now - lastTime) / 1000f).coerceAtMost(0.05f)
        lastTime = now
        GLES30.glUseProgram(program)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val it = shards.iterator()
        while (it.hasNext()) {
            val sh = it.next()
            sh.life -= dt
            if (sh.life <= 0f) { it.remove(); continue }
            sh.vy -= 1.6f * dt
            sh.x += sh.vx * dt; sh.y += sh.vy * dt; sh.z += sh.vz * dt
            if (sh.y < 0f) { sh.y = 0f; sh.vy = 0f; sh.vx *= 0.6f; sh.vz *= 0.6f }
            sh.spin += dt * 6f
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, sh.x, sh.y, sh.z)
            Matrix.rotateM(model, 0, Math.toDegrees(sh.spin.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(model, 0, sh.size, sh.size, sh.size)
            Matrix.multiplyMM(tmp, 0, anchorMatrix, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, vp, 0, tmp, 0)
            drawMesh(shardMesh, mvp, tmp, 0.85f * sh.tint, 0.93f, 1f, (sh.life / 1.2f).coerceIn(0f, 1f), 1.2f)
        }
    }

    // ---------- drawing ----------
    private fun drawBackground(frame: Frame) {
        val ndc = floatArrayOf(
            -1f, -1f, 1f, -1f, -1f, 1f,
            -1f, 1f, 1f, -1f, 1f, 1f
        )
        val tex = FloatArray(12)
        try {
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, ndc,
                Coordinates2d.TEXTURE_NORMALIZED, tex
            )
        } catch (e: Exception) {
            return
        }
        val verts = floatArrayOf(
            -1f, -1f, 0f, tex[0], tex[1],
            1f, -1f, 0f, tex[2], tex[3],
            -1f, 1f, 0f, tex[4], tex[5],
            -1f, 1f, 0f, tex[4], tex[5],
            1f, -1f, 0f, tex[2], tex[3],
            1f, 1f, 0f, tex[10], tex[11]
        )
        val fb = FloatBuffer.allocate(verts.size)
        fb.put(verts); fb.position(0)
        GLES30.glUseProgram(bgProgram)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES30.glUniform1i(bgTex, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bgQuad)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, fb, GLES30.GL_DYNAMIC_DRAW)
        val posLoc = GLES30.glGetAttribLocation(bgProgram, "aPosition")
        val texLoc = GLES30.glGetAttribLocation(bgProgram, "aTexCoord")
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glEnableVertexAttribArray(texLoc)
        GLES30.glVertexAttribPointer(texLoc, 2, GLES30.GL_FLOAT, false, 20, 12)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(texLoc)
        GLES30.glDepthMask(true)
        bgDraws++
        onFrameDrawn()
        glError = GLES30.glGetError()
    }

    private fun drawTargets() {
        GLES30.glUseProgram(program)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        for (t in targets) {
            if (t.down) continue
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, t.x, 0f, t.z)
            if (t.topple > 0f) {
                Matrix.rotateM(model, 0, t.topple * 82f, sin(t.toppleDir), 0f, cos(t.toppleDir))
                Matrix.translateM(model, 0, 0f, 0f, -t.topple * 0.02f)
            }
            Matrix.multiplyMM(tmp, 0, anchorMatrix, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, vp, 0, tmp, 0)
            for (part in parts) {
                drawMesh(part.mesh, mvp, tmp, part.r, part.g, part.b, part.a, part.shine)
            }
        }
    }

    private fun drawFlash() {
        if (flashLife <= 0f) return
        flashLife -= 0.016f
        val a = (flashLife / 0.25f).coerceIn(0f, 1f)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, flashX, flashY, flashZ)
        val sc = 0.06f + 0.05f * (1f - a)
        Matrix.scaleM(model, 0, sc, sc, sc)
        Matrix.multiplyMM(tmp, 0, anchorMatrix, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, vp, 0, tmp, 0)
        drawMesh(ballMesh, mvp, tmp, 1f, 1f, 1f, a * 0.9f, 0f)
    }

    private fun drawBall() {
        if (!ballVisible) return
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, ballWorld[0], ballWorld[1], ballWorld[2])
        Matrix.scaleM(model, 0, BALL_DIAMETER_M / 2f, BALL_DIAMETER_M / 2f, BALL_DIAMETER_M / 2f)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        drawMesh(ballMesh, mvp, model, 1f, 0.55f, 0.12f, 1f, 0.35f)
    }

    private fun drawMesh(mesh: FloatArray, mvpM: FloatArray, modelM: FloatArray, r: Float, g: Float, b: Float, a: Float, shine: Float) {
        if (mesh.isEmpty()) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val fb = FloatBuffer.allocate(mesh.size)
        fb.put(mesh); fb.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.size * 4, fb, GLES30.GL_STREAM_DRAW)
        val posLoc = GLES30.glGetAttribLocation(program, "aPosition")
        val norLoc = GLES30.glGetAttribLocation(program, "aNormal")
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(norLoc)
        GLES30.glVertexAttribPointer(norLoc, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpM, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelM, 0)
        GLES30.glUniform3f(uColor, r, g, b)
        GLES30.glUniform1f(uAlpha, a)
        GLES30.glUniform1f(uShine, shine)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.size / 6)
        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(norLoc)
    }

    private fun uploadMesh(mesh: FloatArray) {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val fb = FloatBuffer.allocate(mesh.size)
        fb.put(mesh); fb.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.size * 4, fb, GLES30.GL_STATIC_DRAW)
        vboCount = mesh.size / 6
    }

    private fun buildParts(): List<Part> {
        val r = set.targetRadius
        val h = set.targetHeight
        return when (set) {
            GameSet.TUMBLERS -> listOf(
                Part(
                    MeshBuilder.lathe(
                        listOf(
                            0f to 0f, r * 0.96f to 0f, r to h * 0.06f, r * 1.06f to h * 0.92f,
                            r * 1.02f to h, r * 0.88f to h, r * 0.88f to h * 0.10f, 0f to h * 0.10f
                        ), 20
                    ), 0.82f, 0.90f, 0.96f, 0.55f, 1f
                )
            )
            GameSet.PINS -> listOf(
                Part(
                    MeshBuilder.lathe(
                        listOf(
                            0f to 0f, r * 0.95f to 0f, r * 1.0f to h * 0.10f, r * 0.72f to h * 0.30f,
                            r * 0.40f to h * 0.55f, r * 0.34f to h * 0.70f, r * 0.42f to h * 0.86f,
                            r * 0.40f to h, 0f to h
                        ), 18, closeTop = true
                    ), 0.95f, 0.96f, 0.97f, 1f, 0.6f
                ),
                Part(MeshBuilder.lathe(listOf(r * 0.36f to h * 0.60f, r * 0.35f to h * 0.65f), 18), 0.85f, 0.22f, 0.16f, 1f, 0.3f),
                Part(MeshBuilder.lathe(listOf(r * 0.38f to h * 0.68f, r * 0.37f to h * 0.73f), 18), 0.85f, 0.22f, 0.16f, 1f, 0.3f)
            )
            GameSet.CANS -> listOf(
                Part(MeshBuilder.lathe(listOf(0f to 0f, r to 0f, r to h, 0f to h), 20, closeTop = true), 0.80f, 0.84f, 0.88f, 1f, 0.85f),
                Part(MeshBuilder.lathe(listOf(r * 1.02f to h * 0.28f, r * 1.02f to h * 0.62f), 20), 0.88f, 0.34f, 0.18f, 1f, 0.4f)
            )
            GameSet.BOTTLES -> listOf(
                Part(
                    MeshBuilder.lathe(
                        listOf(
                            0f to 0f, r * 0.95f to 0f, r to h * 0.06f, r to h * 0.55f,
                            r * 0.55f to h * 0.72f, r * 0.34f to h * 0.80f, r * 0.32f to h,
                            r * 0.20f to h, 0f to h
                        ), 20, closeTop = true
                    ), 0.36f, 0.62f, 0.42f, 0.62f, 1f
                )
            )
        }
    }

    private fun glassMesh(): FloatArray {
        val r = set.targetRadius
        val h = set.targetHeight
        return MeshBuilder.lathe(
            listOf(
                0f to 0f,
                r * 0.96f to 0f,
                r to h * 0.06f,
                r * 1.06f to h * 0.92f,
                r * 1.02f to h,
                r * 0.88f to h,
                r * 0.88f to h * 0.10f,
                0f to h * 0.10f
            ),
            20
        )
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        return s
    }

    private class Shard(
        var x: Float, var y: Float, var z: Float,
        var vx: Float, var vy: Float, var vz: Float,
        var life: Float, var spin: Float,
        var size: Float = 1f,
        var tint: Float = 1f
    )

    companion object {
        const val BALL_DIAMETER_M = 0.05f

        private const val VERTEX_SHADER = """
            #version 300 es
            uniform mat4 uMvp;
            uniform mat4 uModel;
            in vec3 aPosition;
            in vec3 aNormal;
            out vec3 vNormal;
            out vec3 vWorld;
            void main() {
                vNormal = mat3(uModel) * aNormal;
                vWorld = (uModel * vec4(aPosition, 1.0)).xyz;
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            #version 300 es
            precision mediump float;
            uniform vec3 uColor;
            uniform float uAlpha;
            uniform float uShine;
            in vec3 vNormal;
            in vec3 vWorld;
            out vec4 fragColor;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 lightDir = normalize(vec3(0.4, 0.9, 0.35));
                float diff = max(dot(n, lightDir), 0.0);
                vec3 viewDir = normalize(vec3(0.0, 1.0, 0.6));
                vec3 h = normalize(lightDir + viewDir);
                float spec = pow(max(dot(n, h), 0.0), 48.0) * uShine;
                float fres = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0);
                vec3 ambient = vec3(0.42, 0.40, 0.38);
                vec3 color = uColor * (ambient + diff * 0.75) + vec3(spec) + vec3(fres * 0.35);
                fragColor = vec4(color, uAlpha + fres * 0.25);
            }
        """

        private const val BG_VERTEX = """
            #version 300 es
            in vec3 aPosition;
            in vec2 aTexCoord;
            out vec2 vTex;
            void main() {
                vTex = aTexCoord;
                gl_Position = vec4(aPosition, 1.0);
            }
        """

        private const val BG_FRAGMENT = """
            #version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            in vec2 vTex;
            out vec4 fragColor;
            void main() {
                fragColor = texture(uTexture, vTex);
            }
        """
    }
}
