package com.ringlight.studio.ui.screens

import android.content.ClipData
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.ui.components.ColorDot
import com.ringlight.studio.ui.components.HueSatWheel
import com.ringlight.studio.ui.components.LabeledSlider
import com.ringlight.studio.ui.components.RingPreview
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.theme.Mono
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.Handoff
import com.ringlight.studio.ui.viewmodel.MainViewModel
import kotlin.random.Random

/** Accepts #RGB, #RRGGBB, RRGGBB, rgb(r,g,b), "r,g,b", hsv(h,s,v) (s/v as 0..1 or 0..100), or a color name. */
fun parseColorInput(input: String): Int? {
    val s = input.trim().lowercase()
    if (s.isEmpty()) return null
    ColorMath.parseAny(s)?.let { return it }
    val m = Regex("^(rgb|hsv|hsb)?\\s*\\(?\\s*(-?[0-9.]+)\\s*[, ]\\s*(-?[0-9.]+)\\s*[, ]\\s*(-?[0-9.]+)\\s*\\)?$").find(s) ?: return null
    val kind = m.groupValues[1]
    val a = m.groupValues[2].toFloatOrNull() ?: return null
    val b = m.groupValues[3].toFloatOrNull() ?: return null
    val c = m.groupValues[4].toFloatOrNull() ?: return null
    return if (kind == "hsv" || kind == "hsb") {
        fun n(x: Float) = if (x > 1f) x / 100f else x
        ColorMath.hsv(a, n(b), n(c))
    } else ColorMath.rgb(a.toInt(), b.toInt(), c.toInt())
}

@Composable
fun ColorLabScreen(main: MainViewModel, contentPadding: PaddingValues, onBack: () -> Unit, onToStudio: () -> Unit, onToCode: () -> Unit) {
    val settings by main.settings.collectAsStateWithLifecycle()
    val frame by main.preview.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    BackHandler(onBack = onBack)

    var color by remember { mutableStateOf(0xFF00E5FF.toInt()) }
    var live by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf(false) }

    val hsv = ColorMath.toHsv(color)
    var hue by remember { mutableStateOf(hsv[0]) }
    var sat by remember { mutableStateOf(hsv[1]) }
    var value by remember { mutableStateOf(hsv[2]) }

    fun setColor(c: Int, fromHsv: Boolean = false) {
        color = c
        if (!fromHsv) { val h = ColorMath.toHsv(c); if (h[1] > 0.001f && h[2] > 0.001f) hue = h[0]; sat = h[1]; value = h[2] }
        if (live) main.liveColor(c)
    }
    LaunchedEffect(live) { if (live) main.liveColor(color) }

    val r = ColorMath.red(color); val g = ColorMath.green(color); val b = ColorMath.blue(color)

    Column(
        Modifier.verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Color Lab", style = MaterialTheme.typography.headlineMedium)
                Text("Unlimited tester · 16.7M colors", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
            }
            RingPreview(frame, Modifier.width(60.dp))
        }

        Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(20.dp)).background(Color(color)), contentAlignment = Alignment.Center) {
            Text(ColorMath.toHex(color), color = if (ColorMath.intensity(color) > 0.6f) Color.Black else Color.White, fontFamily = Mono, style = MaterialTheme.typography.titleLarge)
        }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Live on ring")
                    Text("Every change goes to the LEDs instantly", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                Switch(live, { live = it; if (!it) main.update { s -> s } })
            }
            HueSatWheel(hue, sat, value, { h, s -> hue = h; sat = s; setColor(ColorMath.hsv(h, s, value), true) }, Modifier.fillMaxWidth(0.8f).align(Alignment.CenterHorizontally))
            LabeledSlider("Hue", hue, { hue = it; setColor(ColorMath.hsv(it, sat, value), true) }, 0f..359.9f, "${hue.toInt()}°", Neon.Violet, 36)
            LabeledSlider("Saturation", sat, { sat = it; setColor(ColorMath.hsv(hue, it, value), true) }, 0f..1f, "${(sat * 100).toInt()}%", Neon.Cyan)
            LabeledSlider("Brightness", value, { value = it; setColor(ColorMath.hsv(hue, sat, it), true) }, 0f..1f, "${(value * 100).toInt()}%", Neon.Amber)
        }

        SectionCard(title = "RGB fine-tune") {
            LabeledSlider("Red", r.toFloat(), { setColor(ColorMath.rgb(it.toInt(), g, b)) }, 0f..255f, "$r", Color(0xFFFF5252), 32)
            LabeledSlider("Green", g.toFloat(), { setColor(ColorMath.rgb(r, it.toInt(), b)) }, 0f..255f, "$g", Color(0xFF69F0AE), 32)
            LabeledSlider("Blue", b.toFloat(), { setColor(ColorMath.rgb(r, g, it.toInt())) }, 0f..255f, "$b", Color(0xFF448AFF), 32)
        }

        SectionCard(title = "Code input & converter") {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; val c = parseColorInput(it); inputError = it.isNotBlank() && c == null; if (c != null) setColor(c) },
                label = { Text("HEX · rgb(255,80,0) · hsv(200,80,100) · name") },
                isError = inputError, singleLine = true, textStyle = TextStyle(fontFamily = Mono), modifier = Modifier.fillMaxWidth(),
            )
            Text("HEX   ${ColorMath.toHex(color)}", fontFamily = Mono)
            Text("RGB   rgb($r, $g, $b)", fontFamily = Mono)
            Text("HSV   hsv(${hue.toInt()}, ${(sat * 100).toInt()}, ${(value * 100).toInt()})", fontFamily = Mono)
            FilledTonalButton(onClick = {
                val c = ColorMath.hsv(Random.nextFloat() * 360f, 0.55f + Random.nextFloat() * 0.45f, 0.85f + Random.nextFloat() * 0.15f)
                input = ColorMath.toHex(c); inputError = false; setColor(c)
            }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Casino, null); Spacer(Modifier.width(6.dp)); Text("Surprise me") }
        }

        SectionCard(title = "Quick actions") {
            Button(onClick = { main.liveColor(color) }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Neon.Cyan)) {
                Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Apply to ring now")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { main.addSwatch(color); Toast.makeText(ctx, "Saved to swatches", Toast.LENGTH_SHORT).show() }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.Save, null); Text(" Save") }
                FilledTonalButton(onClick = { clipboard.setText(AnnotatedString(ColorMath.toHex(color))); Toast.makeText(ctx, "Copied ${ColorMath.toHex(color)}", Toast.LENGTH_SHORT).show() }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.ContentCopy, null); Text(" Copy") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { Handoff.colorForStudio.value = color; onToStudio() }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.Palette, null); Text(" To Mood") }
                FilledTonalButton(onClick = { Handoff.codeInsert.value = "ring.hex(\"${ColorMath.toHex(color)}\")\n"; onToCode() }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.Code, null); Text(" To Code") }
            }
        }

        SectionCard(title = "Unlimited swatches · tap to load, long-press area to clear below") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(settings.swatches) { s -> ColorDot(s, 40, s == color) { setColor(s) } }
            }
            if (settings.swatches.size > 1) {
                FilledTonalButton(onClick = { main.removeSwatch(color) }) { Text("Remove current from swatches") }
            }
        }
    }
}
