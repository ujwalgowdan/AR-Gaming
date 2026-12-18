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
import com.argaming.app.core.GameSet
import com.argaming.app.ui.*

private enum class Screen { START, PICKER, ARENA, SAVED }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ArGamingTheme {
                var screen by remember { mutableStateOf(Screen.START) }
                var set by remember { mutableStateOf(GameSet.TUMBLERS) }
                val store = remember { ArenaStore(applicationContext) }
                var arenas by remember { mutableStateOf(store.load()) }
                Box(Modifier.fillMaxSize().background(Palette.Ink)) {
                    when (screen) {
                        Screen.START -> StartScreen(
                            onPlay = { screen = Screen.PICKER },
                            onHowItWorks = { screen = Screen.SAVED }
                        )
                        Screen.PICKER -> SetPickerScreen(
                            selected = set,
                            onSelect = { set = it },
                            onBack = { screen = Screen.START },
                            onContinue = { screen = Screen.ARENA }
                        )
                        Screen.ARENA -> ArenaScreen(
                            set = set,
                            onExit = { screen = Screen.PICKER },
                            onRoundOver = { sc, rl ->
                                store.save(set, sc, rl)
                                arenas = store.load()
                            }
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

@Composable
private fun ArenaScreen(set: GameSet, onExit: () -> Unit, onRoundOver: (Int, Int) -> Unit) {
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

    var hud by remember { mutableStateOf(ArenaHud()) }
    var view by remember { mutableStateOf<ArArenaView?>(null) }

    Box(Modifier.fillMaxSize()) {
        if (granted) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ArArenaView(ctx, set).also {
                        it.onHud = { h -> hud = h }
                        it.onRoundOver = { sc, rl -> onRoundOver(sc, rl) }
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
                onExit = onExit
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
