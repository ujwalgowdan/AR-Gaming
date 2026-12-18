package com.argaming.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
                        Screen.ARENA -> ArenaPlaceholder(
                            set = set,
                            onExit = { screen = Screen.PICKER }
                        )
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

/** Temporary arena shell: the HUD is real, the camera view is not wired yet. */
@Composable
private fun ArenaPlaceholder(set: GameSet, onExit: () -> Unit) {
    var score by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(Palette.Wood)) {
        GameHud(
            set = set, score = score, left = set.count - score,
            hint = "Camera view not wired yet",
            canReplay = false, onReplay = {}, onReset = { score = 0 }, onExit = onExit
        )
    }
}
