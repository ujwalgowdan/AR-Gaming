package com.argaming.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argaming.app.core.GameSet

// ---- palette: warm photographic, amber only on the ball and the score ----
object Palette {
    val Ink = Color(0xFF0B0B10)
    val Wood = Color(0xFF2A1F16)
    val Surface = Color(0xFF1A1611)
    val SurfaceHi = Color(0xFF241D15)
    val Stroke = Color(0xFF4A3B2A)
    val Text = Color(0xFFFAF4EA)
    val TextDim = Color(0xFFBAA88E)
    val TextFaint = Color(0xFF8A7A64)
    val Amber = Color(0xFFFFB020)
    val AmberDeep = Color(0xFFC47F12)
    val Glass = Color(0xFFB6C8D2)
}

private val scheme = darkColorScheme(
    primary = Palette.Amber,
    onPrimary = Color(0xFF1A1206),
    background = Palette.Ink,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text
)

@Composable
fun ArGamingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme) { content() }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(64.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Palette.Amber)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color(0xFF1A1206), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(58.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.5.dp, Palette.Stroke, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Label(text: String, color: Color = Palette.TextFaint) {
    Text(text.uppercase(), color = color, fontSize = 11.sp, letterSpacing = 1.6.sp,
        fontWeight = FontWeight.SemiBold)
}

// ---- set glyphs, drawn rather than shipped as assets ----
@Composable
fun SetGlyph(set: GameSet, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.055f)
        val baseY = h * 0.92f
        when (set) {
            GameSet.TUMBLERS -> {
                val bw = w * 0.20f; val tw = w * 0.23f
                drawLine(tint, Offset(w * 0.5f - bw, baseY), Offset(w * 0.5f - tw, h * 0.22f), w * 0.05f)
                drawLine(tint, Offset(w * 0.5f + bw, baseY), Offset(w * 0.5f + tw, h * 0.22f), w * 0.05f)
                drawLine(tint, Offset(w * 0.5f - bw, baseY), Offset(w * 0.5f + bw, baseY), w * 0.05f)
                drawOval(tint, topLeft = Offset(w * 0.5f - tw, h * 0.18f),
                    size = Size(tw * 2, h * 0.10f), style = stroke)
            }
            GameSet.PINS -> {
                drawOval(tint, topLeft = Offset(w * 0.26f, h * 0.52f), size = Size(w * 0.48f, h * 0.42f), style = stroke)
                drawLine(tint, Offset(w * 0.34f, h * 0.56f), Offset(w * 0.42f, h * 0.34f), w * 0.05f)
                drawLine(tint, Offset(w * 0.66f, h * 0.56f), Offset(w * 0.58f, h * 0.34f), w * 0.05f)
                drawOval(tint, topLeft = Offset(w * 0.40f, h * 0.10f), size = Size(w * 0.20f, h * 0.20f), style = stroke)
            }
            GameSet.CANS -> {
                drawRoundRect(tint, topLeft = Offset(w * 0.30f, h * 0.24f), size = Size(w * 0.40f, h * 0.66f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = stroke)
                drawOval(tint, topLeft = Offset(w * 0.30f, h * 0.18f), size = Size(w * 0.40f, h * 0.14f), style = stroke)
            }
            GameSet.BOTTLES -> {
                val path = Path().apply {
                    moveTo(w * 0.32f, h * 0.92f); lineTo(w * 0.32f, h * 0.46f)
                    lineTo(w * 0.43f, h * 0.28f); lineTo(w * 0.43f, h * 0.12f)
                    lineTo(w * 0.57f, h * 0.12f); lineTo(w * 0.57f, h * 0.28f)
                    lineTo(w * 0.68f, h * 0.46f); lineTo(w * 0.68f, h * 0.92f); close()
                }
                drawPath(path, tint, style = stroke)
            }
        }
    }
}

@Composable
fun SetCard(set: GameSet, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (selected) Palette.SurfaceHi else Palette.Surface
    val border = if (selected) Palette.Amber else Palette.Stroke
    Row(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SetGlyph(set, if (selected) Palette.Text else Palette.TextDim, Modifier.size(64.dp, 84.dp))
        Spacer(Modifier.width(18.dp))
        Column {
            Text(set.title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(set.blurb, color = Palette.TextDim, fontSize = 14.sp)
        }
    }
}
