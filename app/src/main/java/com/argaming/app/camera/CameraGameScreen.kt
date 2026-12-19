package com.argaming.app.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.argaming.app.audio.SoundPlayer
import com.argaming.app.core.BallColorModel
import com.argaming.app.core.CalibrationResult
import com.argaming.app.core.GameSet
import com.argaming.app.ui.Palette
import com.argaming.app.ui.PrimaryButton
import kotlin.math.cos
import kotlin.math.sin

/**
 * Camera mode: no ARCore, no room tracking. The preview fills the screen, a tap puts the set
 * where the user tapped, and the ball is tracked by colour in the same camera frames.
 */
@Composable
fun CameraGameScreen(
    set: GameSet,
    savedModel: BallColorModel?,
    onExit: () -> Unit,
    onFinished: (score: Int, rolls: Int) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    fun hasCamera(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(hasCamera()) }
    var cameraFailed by remember { mutableStateOf(false) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { ok -> granted = ok }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    // re-check after a trip to Settings, so granting later does not need a restart
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) granted = hasCamera()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!granted || cameraFailed) {
        Column(
            Modifier.fillMaxSize().background(Palette.Ink).padding(48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                if (cameraFailed) "No usable camera on this phone" else "Camera access is needed",
                color = Palette.Text, fontSize = 24.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (cameraFailed) "The game needs a camera it can open."
                else "The game finds the surface and the ball through the camera.",
                color = Palette.TextDim, fontSize = 15.sp
            )
            Spacer(Modifier.height(18.dp))
            if (!cameraFailed) {
                PrimaryButton("Allow camera", Modifier.width(260.dp)) { launcher.launch(Manifest.permission.CAMERA) }
                Spacer(Modifier.height(10.dp))
            }
            PrimaryButton("Back", Modifier.width(260.dp)) { onExit() }
        }
        return
    }

    val engine = remember(set) { CameraGameEngine(set).apply { model = savedModel } }
    val stabilizer = remember { MotionStabilizer(context) }
    DisposableEffect(Unit) {
        stabilizer.start()
        onDispose { stabilizer.stop() }
    }
    var viewSize by remember { mutableStateOf(Size.Zero) }
    val sound = remember { SoundPlayer(context) }
    DisposableEffect(Unit) { onDispose { sound.release() } }

    var started by remember { mutableStateOf(savedModel != null) }
    var showRollHint by remember { mutableStateOf(false) }
    var diagOn by remember { mutableStateOf(false) }
    val store = remember { com.argaming.app.ArenaStore(context) }
    var best by remember { mutableStateOf(store.best(set)) }
    LaunchedEffect(engine.placed) {
        if (engine.placed) {
            showRollHint = true
            kotlinx.coroutines.delay(4500)
            showRollHint = false
        }
    }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).toFloat().coerceAtMost(0.05f)
                last = now
                engine.step(dt)
                if (viewSize.width > 0f) {
                    // roughly a 63 degree horizontal field of view on a phone main camera
                    val pixelsPerRadian = viewSize.width / CameraGameEngine.HORIZONTAL_FOV_RAD
                    engine.applyStabilisation(
                        stabilizer.yawDegrees, stabilizer.pitchDegrees, pixelsPerRadian
                    )
                }
            }
        }
    }

    var lastScore by remember { mutableStateOf(0) }
    LaunchedEffect(engine.score) {
        if (engine.score > lastScore) {
            sound.playBreak(variant = engine.score)
            lastScore = engine.score
        }
    }
    LaunchedEffect(engine.ballSeen) {
        if (engine.ballSeen) sound.startRoll() else sound.stopRoll(withImpact = false)
    }
    LaunchedEffect(engine.roundOver) {
        if (engine.roundOver) {
            store.recordBest(set, engine.score)
            best = store.best(set)
            onFinished(engine.score, engine.rolls)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    try {
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build()
                        preview.setSurfaceProvider(previewView.surfaceProvider)
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(ContextCompat.getMainExecutor(ctx)) { proxy ->
                            try {
                                if (proxy.planes.size < 3) return@setAnalyzer
                                val planes = proxy.planes
                                engine.onFrame(
                                    planeBytes(planes[0]), planes[0].rowStride, planes[0].pixelStride,
                                    planeBytes(planes[1]), planes[1].rowStride, planes[1].pixelStride,
                                    planeBytes(planes[2]), planes[2].rowStride, planes[2].pixelStride,
                                    proxy.width, proxy.height, proxy.imageInfo.rotationDegrees,
                                    previewView.width.toFloat().coerceAtLeast(1f),
                                    previewView.height.toFloat().coerceAtLeast(1f)
                                )
                            } catch (e: Exception) {
                                // skip this frame
                            } finally {
                                proxy.close()
                            }
                        }
                        provider.unbindAll()
                        var bound = false
                        for (selector in listOf(
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        )) {
                            if (provider.hasCamera(selector)) {
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                                bound = true
                                break
                            }
                        }
                        if (!bound) cameraFailed = true
                    } catch (e: Exception) {
                        cameraFailed = true
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        Box(
            Modifier.fillMaxSize().pointerInput(engine.placed) {
                viewSize = Size(size.width.toFloat(), size.height.toFloat())
                detectTapGestures { offset ->
                    if (!engine.placed) {
                        engine.place(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                        stabilizer.setReference()
                    }
                }
            }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                for (t in engine.targets) {
                    if (!t.down) {
                        drawTarget(set, t.copy(x = t.x + engine.offsetX, y = t.y + engine.offsetY))
                    }
                }
                if (engine.flash > 0f) {
                    drawCircle(
                        Color(1f, 0.98f, 0.92f, engine.flash * 0.35f),
                        engine.ballRadius * 4f + 40f * engine.flash,
                        Offset(engine.ballX, engine.ballY)
                    )
                }
                for (s in engine.shards) {
                    val a = (s.life / 1.1f).coerceIn(0f, 1f)
                    val speed = kotlin.math.hypot(s.vx, s.vy).coerceAtLeast(1f)
                    val dx = s.vx / speed
                    val dy = s.vy / speed
                    val len = 15f
                    val halfWidth = 5.5f
                    val tipX = s.x + dx * len
                    val tipY = s.y + dy * len
                    val b1x = s.x - dx * len * 0.45f - dy * halfWidth
                    val b1y = s.y - dy * len * 0.45f + dx * halfWidth
                    val b2x = s.x - dx * len * 0.45f + dy * halfWidth
                    val b2y = s.y - dy * len * 0.45f - dx * halfWidth
                    val path = Path().apply {
                        moveTo(tipX, tipY); lineTo(b1x, b1y); lineTo(b2x, b2y); close()
                    }
                    drawLine(
                        Color(0.9f, 0.97f, 1f, a * 0.3f),
                        Offset(s.x - dx * 26f, s.y - dy * 26f), Offset(s.x, s.y), strokeWidth = 2.5f
                    )
                    drawPath(
                        path,
                        Brush.linearGradient(
                            listOf(Color(1f, 1f, 1f, a), Color(0.70f, 0.85f, 0.95f, a * 0.8f)),
                            start = Offset(b1x, b1y), end = Offset(tipX, tipY)
                        )
                    )
                    drawPath(path, Color(1f, 1f, 1f, a * 0.85f), style = Stroke(width = 1.2f))
                }
                if (engine.popLife > 0f) {
                    val a = engine.popLife.coerceIn(0f, 1f)
                    drawCircle(
                        Color(1f, 0.78f, 0.25f, a * 0.18f),
                        radius = 34f + 26f * (1f - a), center = Offset(engine.popX, engine.popY)
                    )
                }
                if (engine.ballSeen && engine.ballRadius > 2f) {
                    drawCircle(Color(0x55FFB020), engine.ballRadius * 1.9f, Offset(engine.ballX, engine.ballY))
                    drawCircle(Color(0xFFFFB020), engine.ballRadius, Offset(engine.ballX, engine.ballY))
                    drawCircle(
                        Color(0xFFFFE2AC), engine.ballRadius * 0.26f,
                        Offset(engine.ballX - engine.ballRadius * 0.3f, engine.ballY - engine.ballRadius * 0.35f)
                    )
                }
            }
        }

        Row(Modifier.align(Alignment.TopStart).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xE61A1611))
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Text("SCORE", color = Palette.TextFaint, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Text("${engine.score}", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("of ${set.count}", color = Palette.TextFaint, fontSize = 10.sp)
            }
            Spacer(Modifier.width(8.dp))
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xE61A1611))
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Text("ROLLS", color = Palette.TextFaint, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Text("${engine.rolls}", color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(18.dp)) {
            if (engine.score > 0) {
                SmallButton("0.5x") { engine.replayHit(); sound.playBreak(slow = true) }
                Spacer(Modifier.width(8.dp))
            }
            SmallButton("Reset") { engine.reset() }
            Spacer(Modifier.width(8.dp))
            SmallButton("Exit") { onExit() }
        }

        Text(
            if (diagOn) {
                "sensor=${if (stabilizer.available) 1 else 0} yaw=${stabilizer.yawDegrees.toInt()}" +
                    " pitch=${stabilizer.pitchDegrees.toInt()} off=${engine.offsetX.toInt()}," +
                    "${engine.offsetY.toInt()} ball=${if (engine.ballSeen) 1 else 0}" +
                    " r=${engine.ballRadius.toInt()} mode=camera"
            } else if (stabilizer.available) {
                "Camera mode: the set is held by the phone's motion sensors, so it can drift a little when you move."
            } else {
                "Camera mode: no room tracking and no motion sensor, so the set stays fixed on screen."
            },
            color = Color(0xCCBAA88E), fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color(0x99000000))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )

        if (engine.placed && showRollHint) {
            Text(
                "Now roll the ball across the surface",
                color = Palette.Text, fontSize = 16.sp,
                modifier = Modifier.align(Alignment.Center).padding(bottom = 90.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Color(0xCC12100C))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
        Text(
            if (diagOn) "x" else "i",
            color = Color(0x66BAA88E), fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 28.dp)
                .clip(RoundedCornerShape(6.dp)).background(Color(0x66000000))
                .clickable { diagOn = !diagOn }.padding(horizontal = 7.dp, vertical = 2.dp)
        )
        if (!engine.placed) {
            Text(
                "Tap the screen to place your ${set.title.lowercase()}",
                color = Palette.Text, fontSize = 16.sp,
                modifier = Modifier.align(Alignment.Center).padding(bottom = 90.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Color(0xCC12100C))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }

        if (!started) {
            CalibrationPrompt(engine = engine, onContinue = { started = true })
        }

        if (engine.roundOver) {
            Column(
                Modifier.align(Alignment.Center).width(420.dp).clip(RoundedCornerShape(24.dp))
                    .background(Color(0xF21A1611)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("ROUND OVER", color = Palette.Amber, fontSize = 12.sp, letterSpacing = 2.sp)
                Spacer(Modifier.height(4.dp))
                Text(set.title, color = Palette.TextDim, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text("${engine.score} of ${set.count}", color = Palette.Text, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text(
                    "in ${engine.rolls} rolls" + if (best > 0) "  ·  best $best" else "",
                    color = Palette.TextDim, fontSize = 14.sp
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Play again", Modifier.fillMaxWidth()) { engine.reset() }
                Spacer(Modifier.height(8.dp))
                SmallButton("Change set") { onExit() }
            }
        }
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xE61A1611))
            .border(1.dp, Palette.Stroke, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp)
    ) { Text(label, color = Palette.Text, fontSize = 14.sp) }
}

@Composable
private fun CalibrationPrompt(engine: CameraGameEngine, onContinue: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Hold your ball in the ring and tap Learn") }
    Box(Modifier.fillMaxSize().background(Color(0x99000000))) {
        Canvas(Modifier.align(Alignment.Center).size(180.dp)) {
            drawCircle(Color(0x99FFB020), size.minDimension / 2f, style = Stroke(width = 4f))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Step 1 of 2: show the app your ball", color = Palette.Amber, fontSize = 13.sp, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(message, color = Palette.Text, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            PrimaryButton(if (busy) "Reading the ball" else "Learn my ball", Modifier.width(240.dp)) {
                if (!busy) {
                    busy = true
                    message = "Hold still"
                    engine.startCalibration()
                }
            }
            if (engine.model != null) {
                Spacer(Modifier.height(8.dp))
                SmallButton("Use this ball") { onContinue() }
            }
        }
        LaunchedEffect(engine.calibration) {
            when (val r = engine.calibration) {
                is CalibrationResult.Ok -> { busy = false; message = "Ball learned. Tap Use this ball, then tap the screen to place the set." }
                is CalibrationResult.Rejected -> {
                    busy = false
                    message = when (r.reason.name) {
                        "TOO_DARK" -> "Too dark. Better light."
                        "TOO_BRIGHT" -> "Too bright. Avoid direct light."
                        "NO_COLOUR" -> "That ball looks grey or white."
                        "TOO_CLOSE_TO_BACKGROUND" -> "Ball matches the background. Hold it against something else."
                        else -> "Fill the ring with the ball."
                    }
                }
                null -> {}
            }
        }
    }
}

private fun planeBytes(plane: ImageProxy.PlaneProxy): ByteArray {
    val buffer = plane.buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.rewind()
    buffer.get(bytes)
    return bytes
}
