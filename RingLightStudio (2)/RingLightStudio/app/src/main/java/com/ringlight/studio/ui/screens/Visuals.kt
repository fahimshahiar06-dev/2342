package com.ringlight.studio.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalPolice
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.Program

fun EffectId.icon(): ImageVector = when (this) {
    EffectId.POLICE_DOUBLE, EffectId.POLICE_SINGLE, EffectId.POLICE_PURSUIT -> Icons.Rounded.LocalPolice
    EffectId.FLICKER_HF, EffectId.STROBE -> Icons.Rounded.FlashOn
    EffectId.CANDLE -> Icons.Rounded.LocalFireDepartment
    EffectId.CAMPFIRE -> Icons.Rounded.Whatshot
    EffectId.LIGHTNING -> Icons.Rounded.Thunderstorm
    EffectId.CYBERPUNK -> Icons.Rounded.AutoAwesome
    EffectId.SUNSET -> Icons.Rounded.WbSunny
    EffectId.OCEAN -> Icons.Rounded.Waves
    EffectId.EMERALD -> Icons.Rounded.Forest
    EffectId.AURORA -> Icons.Rounded.Nightlight
    EffectId.ZEN -> Icons.Rounded.Bedtime
    EffectId.PARTY -> Icons.Rounded.Celebration
    EffectId.GAMING, EffectId.GAMING_PULSE -> Icons.Rounded.SportsEsports
}

/** Gradient for a card, with a phase offset (0..1) for animated sweeps. */
fun paletteBrush(colors: List<Int>, phase: Float): Brush {
    val cs = (colors + colors.first()).map { Color(it) }
    val w = 900f
    val dx = phase * w
    return Brush.linearGradient(cs, start = androidx.compose.ui.geometry.Offset(-dx, 0f), end = androidx.compose.ui.geometry.Offset(w - dx, w * 0.6f),
        tileMode = androidx.compose.ui.graphics.TileMode.Mirror)
}

fun Program.paletteColors(): List<Int> = when (this) {
    is Program.Effect -> id.palette
    is Program.Mood -> steps.map { it.color }.ifEmpty { listOf(0xFF333333.toInt()) }
    is Program.Script -> listOf(0xFF00E5FF.toInt(), 0xFF7A00FF.toInt())
    is Program.Solid -> listOf(color, color)
    is Program.AudioVibe -> listOf(0xFFFF0055.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD27A.toInt())
}
