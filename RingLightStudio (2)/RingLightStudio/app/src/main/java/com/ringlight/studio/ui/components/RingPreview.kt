package com.ringlight.studio.ui.components

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.RingFrame

/**
 * Canvas model of the Redmi Turbo 4 Pro rear camera island: a vertical metal plate with two large
 * lenses (50 MP main on top, 8 MP ultrawide below), each wrapped in an RGB light ring, plus flash.
 */
@Composable
fun RingPreview(frame: RingFrame, modifier: Modifier = Modifier) {
    val glow = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    }
    val blurCache = remember { HashMap<Int, BlurMaskFilter>() }
    Canvas(modifier.aspectRatio(0.62f)) {
        val w = size.width; val h = size.height
        val plateW = w * 0.78f; val plateH = h * 0.94f
        val plateTL = Offset((w - plateW) / 2, (h - plateH) / 2)
        val r = plateW * 0.36f
        val cx = plateTL.x + plateW * 0.5f
        val topC = Offset(cx, plateTL.y + plateH * 0.27f)
        val botC = Offset(cx, plateTL.y + plateH * 0.67f)

        // ambient spill onto the phone back
        spill(topC, r, frame.top); spill(botC, r, frame.bottom)

        // metal plate
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFF2B2D33), Color(0xFF15161A), Color(0xFF26282E)), plateTL, plateTL + Offset(plateW, plateH)),
            topLeft = plateTL, size = Size(plateW, plateH), cornerRadius = CornerRadius(plateW * 0.42f),
        )
        drawRoundRect(Color(0x33FFFFFF), plateTL, Size(plateW, plateH), CornerRadius(plateW * 0.42f), style = Stroke(1.2f))

        lens(topC, r, frame.top, glow, blurCache)
        lens(botC, r * 0.86f, frame.bottom, glow, blurCache)

        // flash + mic
        val fl = Offset(cx + plateW * 0.0f, plateTL.y + plateH * 0.915f)
        drawCircle(Color(0xFF3A3A30), r * 0.13f, fl)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF6D8), Color(0xFF8C8670)), fl, r * 0.11f), r * 0.11f, fl)
    }
}

private fun DrawScope.spill(c: Offset, r: Float, color: Int) {
    val k = ColorMath.intensity(color)
    if (k < 0.02f) return
    drawCircle(
        Brush.radialGradient(listOf(Color(color).copy(alpha = 0.38f * k), Color.Transparent), c, r * 2.3f),
        r * 2.3f, c,
    )
}

private fun DrawScope.lens(c: Offset, r: Float, color: Int, glow: android.graphics.Paint, cache: HashMap<Int, BlurMaskFilter>) {
    val k = ColorMath.intensity(color)
    val ringR = r * 0.93f
    val ringW = r * 0.1f

    // outer bezel
    drawCircle(Brush.sweepGradient(listOf(Color(0xFF6B6E76), Color(0xFF2A2C31), Color(0xFF8A8D95), Color(0xFF2A2C31), Color(0xFF6B6E76)), c), r * 1.06f, c)
    drawCircle(Color(0xFF0A0A0C), r * 0.99f, c)

    // LED ring: dark diffuser when off, glowing when on
    if (k > 0.01f) {
        val blur = (r * 0.28f).toInt().coerceAtLeast(1)
        val mf = cache.getOrPut(blur) { BlurMaskFilter(blur.toFloat(), BlurMaskFilter.Blur.NORMAL) }
        drawIntoCanvas { canvas ->
            glow.maskFilter = mf
            glow.strokeWidth = ringW * 2.6f
            glow.color = Color(color).copy(alpha = (0.35f + 0.65f * k)).toArgb()
            canvas.nativeCanvas.drawCircle(c.x, c.y, ringR, glow)
            glow.maskFilter = null
        }
        drawCircle(Color(color), ringR, c, style = Stroke(ringW))
        drawCircle(Color.White.copy(alpha = 0.35f * k), ringR, c, style = Stroke(ringW * 0.3f))
    } else {
        drawCircle(Color(0xFF1B1C20), ringR, c, style = Stroke(ringW))
    }

    // lens glass stack
    val glassR = r * 0.8f
    drawCircle(Brush.radialGradient(listOf(Color(0xFF1A2230), Color(0xFF05070A)), c, glassR), glassR, c)
    drawCircle(Color(0xFF2E3440), glassR, c, style = Stroke(r * 0.03f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFF203048), Color(0xFF080B12)), c, glassR * 0.55f), glassR * 0.55f, c)
    drawCircle(Color(0xFF0A1830), glassR * 0.26f, c)
    if (k > 0.01f) drawCircle(Color(color).copy(alpha = 0.18f * k), glassR * 0.5f, c, style = Stroke(r * 0.04f))
    // specular highlight
    drawArc(Color.White.copy(alpha = 0.18f), 200f, 70f, false, c - Offset(glassR * 0.7f, glassR * 0.7f), Size(glassR * 1.4f, glassR * 1.4f), style = Stroke(r * 0.05f))
    drawCircle(Color.White.copy(alpha = 0.22f), r * 0.07f, c + Offset(-glassR * 0.3f, -glassR * 0.32f))
}
