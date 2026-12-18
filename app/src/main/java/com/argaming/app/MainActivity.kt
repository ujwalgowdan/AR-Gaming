package com.argaming.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.sp as spUnit
import androidx.compose.ui.viewinterop.AndroidView
import com.argaming.app.ar.ArArenaView
import com.argaming.app.ar.ArenaHud
import com.argaming.app.core.BallColorModel
import com.argaming.app.core.CalibrationResult
import com.argaming.app.core.GameSet
import com.google.ar.core.ArCoreApk
import com.argaming.app.ui.*

private enum class Screen { START, PICKER, CALIBRATE, ARENA, CAMERA, SAVED }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The AR view is a GLSurfaceView, whose surface sits behind the activity window.
        // A transparent window and no opaque Compose background let the camera through.
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        setContent {
            ArGamingTheme {
                var screen by remember { mutableStateOf(Screen.START) }
                val ar = rememberArAvailability()
                val arOk = ar == "SUPPORTED_INSTALLED"
                var set by remember { mutableStateOf(GameSet.TUMBLERS) }
                val store = remember { ArenaStore(applicationContext) }
                val ballPrefs = remember { getSharedPreferences("ball", MODE_PRIVATE) }
                var ballModel by remember {
                    mutableStateOf(BallColorModel.decode(ballPrefs.getString("model", null)))
                }
                var arenas by remember { mutableStateOf(store.load()) }
                Box(Modifier.fillMaxSize()) {
                    when (screen) {
                        Screen.START -> StartScreen(
                            onPlay = { screen = Screen.PICKER },
                            onHowItWorks = { screen = Screen.SAVED }
                        )
                        Screen.PICKER -> SetPickerScreen(
                            selected = set,
                            onSelect = { set = it },
                            onBack = { screen = Screen.START },
                            onContinue = { screen = if (arOk) Screen.CALIBRATE else Screen.CAMERA }
                        )
                        Screen.CALIBRATE -> CalibrationScreen(
                            set = set,
                            saved = ballModel,
                            onLearned = { m -> ballModel = m; screen = Screen.ARENA },
                            onBack = { screen = Screen.PICKER },
                            onArSilent = { screen = Screen.CAMERA }
                        )
                        Screen.CAMERA -> com.argaming.app.camera.CameraGameScreen(
                            set = set,
                            savedModel = ballModel,
                            onExit = { screen = Screen.PICKER },
                            onFinished = { sc, rl ->
                                store.save(set, sc, rl)
                                arenas = store.load()
                            }
                        )
                        Screen.ARENA -> ArenaScreen(
                            set = set,
                            model = ballModel,
                            onExit = { screen = Screen.PICKER },
                            onRoundOver = { sc, rl ->
                                store.save(set, sc, rl)
                                arenas = store.load()
                            },
                            onArSilent = { screen = Screen.CAMERA }
                        )
                        Screen.SAVED -> SavedTablesScreen(
                            arenas = arenas,
                            onResume = { a ->
                                a.setOrNull()?.let { set = it }
                                screen = Screen.ARENA
                            },
                            onNew = { screen = Screen.PICKER }
                        )
                    }
                }
            }
        }
    }
}

private fun arAvailability(context: android.content.Context): String =
    try { ArCoreApk.getInstance().checkAvailability(context).name } catch (e: Exception) { "CHECK_FAILED" }

/** Re-reads ARCore availability on every resume, so installing ARCore from the Play Store
 *  switches the app over without a reinstall. */
@Composable
private fun rememberArAvailability(): String {
    val context = LocalContext.current
    var ar by remember { mutableStateOf(arAvailability(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) ar = arAvailability(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return ar
}

@Composable
private fun ArenaScreen(
    set: GameSet,
    model: BallColorModel?,
    onExit: () -> Unit,
    onRoundOver: (Int, Int) -> Unit,
    onArSilent: () -> Unit
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        asked = true
    }
    LaunchedEffect(Unit) {
        if (!granted && !asked) launcher.launch(Manifest.permission.CAMERA)
    }
    val arenaOwner = LocalLifecycleOwner.current
    DisposableEffect(arenaOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        arenaOwner.lifecycle.addObserver(observer)
        onDispose { arenaOwner.lifecycle.removeObserver(observer) }
    }

    var hud by remember { mutableStateOf(ArenaHud()) }
    var view by remember { mutableStateOf<ArArenaView?>(null) }
    val ar = rememberArAvailability()
    val arOk = ar == "SUPPORTED_INSTALLED"
    LaunchedEffect(ar) { if (arOk) view?.onResume() }
    LaunchedEffect(arOk) {
        if (arOk) {
            kotlinx.coroutines.delay(3000)
            if ((view?.framesDrawn ?: 0) == 0 || view?.cameraLooksBlack == true) {
                view?.close()
                view = null
                onArSilent()
            }
        }
    }
    var diagOn by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { view?.close() } }

    Box(Modifier.fillMaxSize()) {
        if (granted && !arOk) {
            CameraFallbackPreview(
                note = if (ar == "SUPPORTED_NOT_INSTALLED")
                    "Install Google Play Services for AR from the Play Store, then come back here. The app switches over by itself."
                else "ARCore reports $ar, so placement and ball tracking cannot run on this device.",
                showInstall = ar == "SUPPORTED_NOT_INSTALLED"
            )
        } else if (granted) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ArArenaView(ctx, set).also {
                        it.onHud = { h -> hud = h }
                        it.onRoundOver = { sc, rl -> onRoundOver(sc, rl) }
                        it.setBallModel(model)
                        view = it
                    }
                }
            )
            if (hud.state != com.argaming.app.ar.ArenaState.PLAYING) {
                Canvas(Modifier.align(Alignment.Center).size(120.dp)) {
                    val r = size.minDimension / 2f
                    drawCircle(
                        color = androidx.compose.ui.graphics.Color(0xCCFFB020),
                        radius = r, style = Stroke(width = 3f)
                    )
                    drawCircle(
                        color = androidx.compose.ui.graphics.Color(0xCCFFFFFF),
                        radius = 4f, center = Offset(size.width / 2f, size.height / 2f)
                    )
                }
            }
            GameHud(
                set = set,
                score = hud.score,
                left = hud.left,
                hint = hud.message,
                canReplay = hud.score > 0,
                onReplay = { view?.replayLastHit() },
                onReset = { view?.resetArena() },
                onExit = onExit,
                diag = if (diagOn) hud.diag else "",
                onToggleDiag = { diagOn = !diagOn }
            )
            if (hud.state == com.argaming.app.ar.ArenaState.ROUND_OVER) {
                RoundOverScreen(
                    set = set,
                    score = hud.score,
                    rolls = 1,
                    best = hud.score,
                    onPlayAgain = { view?.resetArena() },
                    onChangeSet = { view?.close(); view = null; onExit() }
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().background(Palette.Ink).padding(48.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Camera access is needed", color = Palette.Text, fontSize = 26.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    "The game looks through the camera to find the surface and the ball.",
                    color = Palette.TextDim, fontSize = 16.sp
                )
                Spacer(Modifier.height(24.dp))
                PrimaryButton("Allow camera", Modifier.fillMaxWidth(0.5f)) {
                    launcher.launch(Manifest.permission.CAMERA)
                }
                Spacer(Modifier.height(12.dp))
                GhostButton("Back", Modifier.fillMaxWidth(0.5f), onExit)
            }
        }
    }
}


@Composable
private fun CalibrationScreen(
    set: GameSet,
    saved: BallColorModel?,
    onLearned: (BallColorModel) -> Unit,
    onBack: () -> Unit,
    onArSilent: () -> Unit
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    var status by remember { mutableStateOf("Hold the ball in the ring") }
    var detail by remember { mutableStateOf("") }
    var learned by remember { mutableStateOf<BallColorModel?>(null) }
    var busy by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<ArArenaView?>(null) }
    val calOwner = LocalLifecycleOwner.current
    DisposableEffect(calOwner, view) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> view?.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> view?.onPause()
                else -> {}
            }
        }
        calOwner.lifecycle.addObserver(observer)
        onDispose {
            calOwner.lifecycle.removeObserver(observer)
            view?.close()
        }
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3000)
        if ((view?.framesDrawn ?: 0) == 0 || view?.cameraLooksBlack == true) {
            view?.close()
            view = null
            onArSilent()
        }
    }
    val ar = rememberArAvailability()
    val arOk = ar == "SUPPORTED_INSTALLED"
    LaunchedEffect(ar) { if (arOk) view?.onResume() }
    LaunchedEffect(arOk) {
        if (arOk) {
            kotlinx.coroutines.delay(3000)
            if ((view?.framesDrawn ?: 0) == 0 || view?.cameraLooksBlack == true) {
                view?.close()
                view = null
                onArSilent()
            }
        }
    }
    var diagOn by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { view?.close() } }

    Box(Modifier.fillMaxSize()) {
        if (granted && !arOk) {
            CameraFallbackPreview(
                note = if (ar == "SUPPORTED_NOT_INSTALLED")
                    "Install Google Play Services for AR from the Play Store, then come back here. The app switches over by itself."
                else "ARCore reports $ar, so placement and ball tracking cannot run on this device.",
                showInstall = ar == "SUPPORTED_NOT_INSTALLED"
            )
        } else if (granted) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ArArenaView(ctx, set).also { view = it }
                }
            )
            Canvas(Modifier.align(Alignment.Center).size(200.dp)) {
                drawCircle(
                    color = androidx.compose.ui.graphics.Color(0x99FFB020),
                    radius = size.minDimension / 2f,
                    style = Stroke(width = 4f)
                )
            }
            CalibrationOverlay(
                status = status,
                detail = detail,
                learned = learned != null,
                busy = busy,
                hasSavedBall = saved != null,
                onLearn = {
                    busy = true
                    status = "Reading the ball"
                    detail = "Hold still for a second"
                    view?.startBallCapture { result ->
                        busy = false
                        when (result) {
                            is CalibrationResult.Ok -> {
                                learned = result.model
                                status = "Ball learned"
                                detail = "Colour locked. Tap Continue."
                                context.getSharedPreferences("ball", android.content.Context.MODE_PRIVATE)
                                    .edit().putString("model", result.model.encode()).apply()
                            }
                            is CalibrationResult.Rejected -> {
                                status = "Could not read that ball"
                                detail = when (result.reason.name) {
                                    "TOO_DARK" -> "Too dark. Move to better light."
                                    "TOO_BRIGHT" -> "Too bright. Avoid direct light on the ball."
                                    "NO_COLOUR" -> "That ball looks grey or white. Use one with a clear colour."
                                    "TOO_CLOSE_TO_BACKGROUND" -> "The ball matches the surface behind it. Hold it against something else."
                                    else -> "Move closer and fill the ring with the ball."
                                }
                            }
                        }
                    }
                },
                onContinue = { learned?.let(onLearned) },
                onUseSaved = { saved?.let(onLearned) }
            )
        } else {
            Column(
                Modifier.fillMaxSize().background(Palette.Ink).padding(48.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Camera access is needed", color = Palette.Text, fontSize = 26.sp)
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Allow camera", Modifier.fillMaxWidth(0.4f)) {
                    launcher.launch(Manifest.permission.CAMERA)
                }
                Spacer(Modifier.height(12.dp))
                GhostButton("Back", Modifier.fillMaxWidth(0.4f), onBack)
            }
        }
    }
}
