package com.argaming.app.camera

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.argaming.app.core.GameSet

/**
 * Screen-space set pieces. Each set gets its own silhouette so the picker and the arena
 * agree, and so a can never be mistaken for a glass at a glance.
 */
fun DrawScope.drawTarget(set: GameSet, t: ScreenTarget) {
    val h = t.radius * 3.6f
    val w = t.radius * 2.0f
    val baseY = t.y + h * 0.5f

    // contact shadow
    drawOval(
        color = Color(0x40000000),
        topLeft = Offset(t.x - w * 0.62f, baseY - h * 0.04f),
        size = Size(w * 1.24f, h * 0.16f)
    )

    when (set) {
        GameSet.TUMBLERS -> drawTumbler(t.x, baseY, w, h)
        GameSet.PINS -> drawPin(t.x, baseY, w * 0.8f, h)
        GameSet.CANS -> drawCan(t.x, baseY, w * 0.78f, h * 0.92f)
        GameSet.BOTTLES -> drawBottle(t.x, baseY, w * 0.8f, h)
    }
}

private fun DrawScope.drawTumbler(cx: Float, baseY: Float, w: Float, h: Float) {
    val topW = w * 1.08f
    val body = Path().apply {
        moveTo(cx - w * 0.5f, baseY)
        lineTo(cx - topW * 0.5f, baseY - h)
        lineTo(cx + topW * 0.5f, baseY - h)
        lineTo(cx + w * 0.5f, baseY)
        close()
    }
    drawPath(
        body,
        Brush.horizontalGradient(
            listOf(
                Color(0xFF6E8899), Color(0xFFB9CDD8), Color(0xFFE9F3F8),
                Color(0xFFB9CDD8), Color(0xFF5F7887)
            )
        )
    )
    // inner shadow at the bottom, so it reads as glass with thickness
    drawPath(
        body,
        Brush.verticalGradient(
            listOf(Color(0x00000000), Color(0x00000000), Color(0x55000000)),
            startY = baseY - h, endY = baseY
        )
    )
    drawLine(
        Color(0xCCFFFFFF), Offset(cx - topW * 0.22f, baseY - h * 0.92f),
        Offset(cx - w * 0.20f, baseY - h * 0.06f), strokeWidth = w * 0.06f
    )
    drawOval(
        color = Color(0xFFF4FAFD),
        topLeft = Offset(cx - topW * 0.5f, baseY - h - h * 0.045f),
        size = Size(topW, h * 0.09f)
    )
    drawOval(
        color = Color(0x66FFFFFF),
        topLeft = Offset(cx - topW * 0.5f, baseY - h - h * 0.045f),
        size = Size(topW, h * 0.09f),
        style = Stroke(width = w * 0.03f)
    )
}

private fun DrawScope.drawPin(cx: Float, baseY: Float, w: Float, h: Float) {
    // bowling pin: wide bulb, waist, small head. Cubic curves keep it from looking like a rocket.
    val path = Path().apply {
        moveTo(cx - w * 0.42f, baseY)
        cubicTo(cx - w * 0.66f, baseY - h * 0.10f, cx - w * 0.52f, baseY - h * 0.30f, cx - w * 0.27f, baseY - h * 0.44f)
        cubicTo(cx - w * 0.15f, baseY - h * 0.52f, cx - w * 0.13f, baseY - h * 0.62f, cx - w * 0.15f, baseY - h * 0.70f)
        cubicTo(cx - w * 0.21f, baseY - h * 0.80f, cx - w * 0.19f, baseY - h * 0.90f, cx - w * 0.11f, baseY - h * 0.97f)
        lineTo(cx + w * 0.11f, baseY - h * 0.97f)
        cubicTo(cx + w * 0.19f, baseY - h * 0.90f, cx + w * 0.21f, baseY - h * 0.80f, cx + w * 0.15f, baseY - h * 0.70f)
        cubicTo(cx + w * 0.13f, baseY - h * 0.62f, cx + w * 0.15f, baseY - h * 0.52f, cx + w * 0.27f, baseY - h * 0.44f)
        cubicTo(cx + w * 0.52f, baseY - h * 0.30f, cx + w * 0.66f, baseY - h * 0.10f, cx + w * 0.42f, baseY)
        close()
    }
    drawPath(
        path,
        Brush.horizontalGradient(
            listOf(Color(0xFFA9B1B9), Color(0xFFFDFEFF), Color(0xFFE2E7EC), Color(0xFF98A1AA))
        )
    )
    // the two red neck bands every bowling pin has
    for (band in listOf(0.63f, 0.70f)) {
        val y = baseY - h * band
        drawLine(
            Color(0xFFD8392B), Offset(cx - w * 0.165f, y), Offset(cx + w * 0.165f, y),
            strokeWidth = h * 0.024f
        )
    }
    drawLine(
        Color(0x88FFFFFF), Offset(cx - w * 0.22f, baseY - h * 0.34f),
        Offset(cx - w * 0.16f, baseY - h * 0.68f), strokeWidth = w * 0.05f
    )
}

private fun DrawScope.drawCan(cx: Float, baseY: Float, w: Float, h: Float) {
    val rect = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = cx - w * 0.5f, top = baseY - h, right = cx + w * 0.5f, bottom = baseY,
                radiusX = w * 0.12f, radiusY = w * 0.12f
            )
        )
    }
    drawPath(
        rect,
        Brush.horizontalGradient(
            listOf(Color(0xFF7C8791), Color(0xFFE8EEF3), Color(0xFFB4BEC7), Color(0xFF6B757E))
        )
    )
    // label band
    drawRect(
        color = Color(0xFFE0562F),
        topLeft = Offset(cx - w * 0.5f, baseY - h * 0.66f),
        size = Size(w, h * 0.28f)
    )
    drawOval(
        color = Color(0xFFEDF2F6),
        topLeft = Offset(cx - w * 0.5f, baseY - h - h * 0.045f),
        size = Size(w, h * 0.09f)
    )
    drawLine(
        Color(0x88FFFFFF), Offset(cx - w * 0.28f, baseY - h * 0.9f),
        Offset(cx - w * 0.26f, baseY - h * 0.08f), strokeWidth = w * 0.06f
    )
}

private fun DrawScope.drawBottle(cx: Float, baseY: Float, w: Float, h: Float) {
    val path = Path().apply {
        moveTo(cx - w * 0.46f, baseY)
        lineTo(cx - w * 0.46f, baseY - h * 0.62f)
        cubicTo(cx - w * 0.44f, baseY - h * 0.74f, cx - w * 0.16f, baseY - h * 0.76f, cx - w * 0.15f, baseY - h * 0.86f)
        lineTo(cx - w * 0.15f, baseY - h)
        lineTo(cx + w * 0.15f, baseY - h)
        lineTo(cx + w * 0.15f, baseY - h * 0.86f)
        cubicTo(cx + w * 0.16f, baseY - h * 0.76f, cx + w * 0.44f, baseY - h * 0.74f, cx + w * 0.46f, baseY - h * 0.62f)
        lineTo(cx + w * 0.46f, baseY)
        close()
    }
    drawPath(
        path,
        Brush.horizontalGradient(
            listOf(Color(0xFF2F5A3A), Color(0xFF79B08A), Color(0xFF4E7F5C), Color(0xFF23422B))
        )
    )
    drawLine(
        Color(0xAAE8FFF0), Offset(cx - w * 0.28f, baseY - h * 0.55f),
        Offset(cx - w * 0.26f, baseY - h * 0.08f), strokeWidth = w * 0.06f
    )
    drawRect(
        color = Color(0xFFC9B37A),
        topLeft = Offset(cx - w * 0.17f, baseY - h * 1.0f),
        size = Size(w * 0.34f, h * 0.08f)
    )
}
