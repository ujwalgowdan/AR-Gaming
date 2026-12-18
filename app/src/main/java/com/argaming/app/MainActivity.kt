package com.argaming.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
                        Screen.ARENA -> ArenaScreen(set = set, onExit = { screen = Screen.PICKER })
                        Screen.SAVED -> SavedTablesScreen(
                            onResume = { screen = Screen.ARENA },
                            onNew = { screen = Screen.PICKER }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaScreen(set: GameSet, onExit: () -> Unit) {
    var hud by remember { mutableStateOf(ArenaHud()) }
    var view by remember { mutableStateOf<ArArenaView?>(null) }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                ArArenaView(ctx, set).also {
                    it.onHud = { h -> hud = h }
                    view = it
                }
            }
        )
        GameHud(
            set = set,
            score = hud.score,
            left = hud.left,
            hint = hud.message,
            canReplay = false,
            onReplay = {},
            onReset = { view?.close(); view = null; onExit() },
            onExit = onExit
        )
    }
}
