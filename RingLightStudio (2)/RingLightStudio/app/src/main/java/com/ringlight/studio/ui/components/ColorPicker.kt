package com.ringlight.studio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.ui.theme.Mono
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * HSV wheel: angle = hue, radius = saturation. Brightness (value) comes from outside.
 * Haptic "stops" every 30° of hue.
 */
@Composable
fun HueSatWheel(hue: Float, sat: Float, value: Float, onChange: (h: Float, s: Float) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val cb by rememberUpdatedState(onChange)
    val lastStop = remember { mutableIntStateOf(-1) }
    val hues = remember { List(13) { Color.hsv((it * 30f) % 360f, 1f, 1f) } }
    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(Unit) {
                fun handle(p: Offset) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = min(size.width, size.height) / 2f
                    val d = p - c
                    val h = ((Math.toDegrees(atan2(d.y, d.x).toDouble()).toFloat()) + 360f) % 360f
                    val s = (hypot(d.x, d.y) / r).coerceIn(0f, 1f)
                    val stop = (h / 30f).toInt()
                    if (stop != lastStop.intValue) { lastStop.intValue = stop; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    cb(h, s)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    handle(down.position)
                    drag(down.id) { change -> handle(change.position); change.consume() }
                }
            }
    ) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(Brush.sweepGradient(hues, c), r, c)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), c, r), r, c)
        drawCircle(Color.Black.copy(alpha = 1f - value.coerceIn(0f, 1f)), r, c)
        val a = Math.toRadians(hue.toDouble())
        val p = c + Offset((cos(a) * sat * r).toFloat(), (sin(a) * sat * r).toFloat())
        drawCircle(Color(ColorMath.hsv(hue, sat, value)), 15.dp.toPx(), p)
        drawCircle(Color.White, 15.dp.toPx(), p, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.4f), 17.dp.toPx(), p, style = Stroke(1.dp.toPx()))
    }
}

/** Compact picker used by Visual Studio and Audio Vibe (wheel + value + hex + swatches). */
@Composable
fun CompactColorPicker(
    color: Int,
    onColor: (Int) -> Unit,
    swatches: List<Int>,
    onSaveSwatch: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hsv = remember(color) { ColorMath.toHsv(color) }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2].coerceAtLeast(0.05f)) }
    var hex by remember { mutableStateOf(ColorMath.toHex(color)) }
    LaunchedEffect(color) {
        val cur = ColorMath.hsv(hue, sat, v)
        if (cur != color) { val x = ColorMath.toHsv(color); hue = x[0]; sat = x[1]; v = x[2] }
        hex = ColorMath.toHex(color)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HueSatWheel(hue, sat, v, { h, s -> hue = h; sat = s; onColor(ColorMath.hsv(h, s, v)) },
            Modifier.fillMaxWidth(0.82f).align(Alignment.CenterHorizontally))
        LabeledSlider("Brightness", v, { v = it; onColor(ColorMath.hsv(hue, sat, it)) }, 0f..1f, "${(v * 100).toInt()}%")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = hex,
                onValueChange = { t -> hex = t.take(7); ColorMath.parseHex(t)?.let(onColor) },
                label = { Text("HEX") },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Mono),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(onClick = { onSaveSwatch(color) }) { Icon(Icons.Rounded.Add, "Save swatch") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(swatches) { s -> ColorDot(s, 30, s == color) { onColor(s) } }
        }
    }
}
