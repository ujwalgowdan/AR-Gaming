package com.argaming.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argaming.app.core.GameSet

@Composable
fun StartScreen(onPlay: () -> Unit, onHowItWorks: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF15110C), Palette.Ink))
        )
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A2118)).border(1.5.dp, Palette.Amber, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("AR", color = Palette.Amber, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(14.dp))
                Label("AR Gaming", Palette.TextDim)
            }
            Spacer(Modifier.weight(1f))
            Text("Turn any surface", color = Palette.Text, fontSize = 54.sp, fontWeight = FontWeight.Bold)
            Text("into an arcade.", color = Palette.Text, fontSize = 54.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Text("Place a set on any flat surface, roll a real ball, and watch it break.",
                color = Palette.TextDim, fontSize = 19.sp)
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Play", Modifier.width(320.dp), onPlay)
                Spacer(Modifier.width(18.dp))
                GhostButton("How it works", Modifier.width(240.dp), onHowItWorks)
            }
            Spacer(Modifier.height(14.dp))
            Text("Needs ARCore. Any flat surface, and a ball of one clear colour.", color = Palette.TextFaint, fontSize = 14.sp)
        }
    }
}

@Composable
fun SetPickerScreen(selected: GameSet, onSelect: (GameSet) -> Unit, onBack: () -> Unit, onContinue: () -> Unit) {
    Row(Modifier.fillMaxSize().background(Palette.Ink).padding(horizontal = 44.dp, vertical = 24.dp)) {
        Column(Modifier.width(380.dp)) {
            Text("Back", color = Palette.TextDim, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onBack))
            Spacer(Modifier.height(18.dp))
            Text("Choose your set", color = Palette.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("Each set breaks its own way.", color = Palette.TextDim, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF241B10)).border(1.dp, Color(0xFF5A4423), RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(Palette.Amber))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Roll a bright orange ball", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("The camera finds it by colour.", color = Palette.TextDim, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton("Continue", Modifier.fillMaxWidth(), onContinue)
        }
        Spacer(Modifier.width(36.dp))
        Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val sets = GameSet.values().toList()
            for (row in sets.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (set in row) {
                        SetCard(set, set == selected, { onSelect(set) }, Modifier.weight(1f).height(150.dp))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** HUD drawn over the live camera. The camera surface itself is added by the AR view. */
@Composable
fun GameHud(
    set: GameSet,
    score: Int,
    left: Int,
    hint: String,
    canReplay: Boolean,
    onReplay: () -> Unit,
    onReset: () -> Unit,
    onExit: () -> Unit,
    diag: String = "",
    onToggleDiag: () -> Unit = {}
) {
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.align(Alignment.TopStart).padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xE61A1611))
                    .border(1.dp, Palette.Stroke, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Label("Score")
                Text("$score / ${set.count}", color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(
                Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xE61A1611))
                    .border(1.dp, Palette.Stroke, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Label("Left")
                Row {
                    repeat(left) {
                        Box(Modifier.padding(top = 6.dp, end = 6.dp).size(12.dp, 20.dp)
                            .border(1.5.dp, Palette.Glass, RoundedCornerShape(3.dp)))
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundAction("Reset", onReset)
            Spacer(Modifier.width(12.dp))
            RoundAction(if (canReplay) "0.5x" else "Exit", if (canReplay) onReplay else onExit)
        }
        Text(
            if (diag.isEmpty()) "i" else "x",
            color = Color(0x66BAA88E), fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 34.dp)
                .clip(RoundedCornerShape(6.dp)).background(Color(0x66000000))
                .clickable(onClick = onToggleDiag).padding(horizontal = 7.dp, vertical = 2.dp)
        )
        if (diag.isNotEmpty()) {
            Text(
                diag, color = Color(0xFF8A7A64), fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Text(
            hint, color = Palette.Text, fontSize = 16.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp)
                .clip(RoundedCornerShape(20.dp)).background(Color(0xCC12100C)).padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun RoundAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(74.dp).clip(RoundedCornerShape(37.dp)).background(Color(0xE61A1611))
            .border(1.dp, Palette.Stroke, RoundedCornerShape(37.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun RoundOverScreen(set: GameSet, score: Int, rolls: Int, best: Int, onPlayAgain: () -> Unit, onChangeSet: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xE60A0908)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(560.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xF21A1611))
                .border(1.dp, Palette.Stroke, RoundedCornerShape(28.dp)).padding(28.dp)
        ) {
            Label("Round over", Palette.Amber)
            Spacer(Modifier.height(6.dp))
            Text("$score of ${set.count}", color = Palette.Text, fontSize = 48.sp, fontWeight = FontWeight.Bold)
            Text("Cleared in $rolls rolls  ·  best $best", color = Palette.TextDim, fontSize = 15.sp)
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saved to your arenas", color = Palette.Text, fontSize = 14.sp)
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Play again", Modifier.fillMaxWidth(), onPlayAgain)
            Spacer(Modifier.height(10.dp))
            GhostButton("Change set", Modifier.fillMaxWidth(), onChangeSet)
        }
    }
}

@Composable
fun SavedTablesScreen(
    arenas: List<com.argaming.app.SavedArena>,
    onResume: (com.argaming.app.SavedArena) -> Unit,
    onNew: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Palette.Ink).padding(horizontal = 44.dp, vertical = 24.dp)) {
        Text("Your arenas", color = Palette.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Resume where you left off.", color = Palette.TextDim, fontSize = 16.sp)
        Spacer(Modifier.height(18.dp))
        if (arenas.isEmpty()) {
            Text("No saved arenas yet. Set one up and it will appear here.", color = Palette.TextFaint, fontSize = 15.sp)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (a in arenas) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(Palette.Surface)
                            .border(1.dp, Palette.Stroke, RoundedCornerShape(20.dp))
                            .clickable { onResume(a) }
                            .padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(a.label, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${a.setOrNull()?.title ?: a.setId}  ·  ${a.score} of ${a.count}  ·  ${a.rolls} rolls",
                                color = Palette.TextDim, fontSize = 14.sp
                            )
                        }
                        Text("Resume", color = Palette.Amber, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "A saved arena reopens its set and score. The surface has to be found again, because an anchor does not survive the app closing without a cloud anchor key.",
                color = Palette.TextFaint, fontSize = 13.sp
            )
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton("Set up a new arena", Modifier.width(320.dp), onNew)
    }
}

@Composable
fun CalibrationOverlay(
    status: String,
    detail: String,
    learned: Boolean,
    busy: Boolean,
    hasSavedBall: Boolean,
    onLearn: () -> Unit,
    onContinue: () -> Unit,
    onUseSaved: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Show the app your ball", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Hold the ball inside the ring, about a hand away, in good light.",
                color = Palette.TextDim, fontSize = 15.sp
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(status, color = if (learned) Palette.Amber else Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(detail, color = Palette.TextDim, fontSize = 14.sp)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(if (busy) "Reading the ball" else "Learn my ball", Modifier.width(240.dp)) {
                    if (!busy) onLearn()
                }
                if (hasSavedBall) {
                    Spacer(Modifier.width(12.dp))
                    GhostButton("Use last ball", Modifier.width(200.dp), onUseSaved)
                }
                if (learned) {
                    Spacer(Modifier.width(12.dp))
                    PrimaryButton("Continue", Modifier.width(200.dp), onContinue)
                }
            }
        }
    }
}
