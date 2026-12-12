package com.ringlight.studio.engine

import com.ringlight.studio.core.AudioLevels
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.RingFrame
import com.ringlight.studio.core.VibeConfig
import com.ringlight.studio.core.VibeStyle
import kotlin.math.exp
import kotlin.math.max

/**
 * Turns analyzer levels into ring frames. Stateful (beat envelopes), one instance per run.
 * [paused] → dims to a faint idle glow (used for auto-pause when no media is playing).
 */
class VibeFrameSource(
    private val style: VibeStyle,
    private val levels: () -> AudioLevels,
    private val config: () -> VibeConfig,
    private val paused: () -> Boolean,
) : FrameSource {
    private var lastBeat = -1L
    private var beatAt = -10_000L
    private var paletteIdx = 0
    private var prevColor = ColorMath.BLACK

    override fun frameAt(tMs: Long): RingFrame {
        val cfg = config()
        if (paused()) {
            val idle = ColorMath.scale(cfg.midColor, 0.04f + 0.03f * kotlin.math.sin(tMs / 900.0).toFloat())
            return RingFrame.solid(idle)
        }
        val l = levels()
        if (l.beatCount != lastBeat) {
            if (lastBeat >= 0 && l.beatCount > lastBeat) {
                beatAt = tMs
                prevColor = palette(cfg)[paletteIdx]
                paletteIdx = (paletteIdx + 1) % palette(cfg).size
            }
            lastBeat = l.beatCount
        }
        val since = (tMs - beatAt).coerceAtLeast(0)
        val decay = 4f + 14f * (1f - cfg.smoothing)            // smoothing slows flash decay
        val flash = exp(-since / 1000f * decay)

        return when (style) {
            VibeStyle.BEAT_DROP -> {
                val base = ColorMath.lerp(cfg.bassColor, cfg.trebleColor, l.treble * 0.5f)
                val lvl = max(0.05f, max(flash, l.bass * 0.55f))
                RingFrame.solid(ColorMath.scale(base, lvl))
            }
            VibeStyle.SMOOTH_FLOW -> {
                RingFrame(mix(cfg, l.bass, l.mid, l.treble), mix(cfg, l.bass * 0.6f, l.mid, l.treble * 1.3f))
            }
            VibeStyle.CLUB_STROBE -> when {
                since < 55 -> RingFrame.solid(ColorMath.rgb(255, 255, 255))
                since < 110 -> RingFrame.OFF
                since < 170 -> RingFrame.solid(cfg.bassColor)
                else -> RingFrame.solid(ColorMath.scale(cfg.midColor, 0.05f + 0.25f * l.treble))
            }
            VibeStyle.COLOR_SHIFT -> {
                val target = palette(cfg)[paletteIdx]
                val col = ColorMath.lerp(prevColor, target, (since / 160f).coerceIn(0f, 1f))
                val lvl = (0.25f + 0.75f * max(l.bass, flash * 0.9f)).coerceIn(0f, 1f)
                RingFrame(ColorMath.scale(col, lvl), ColorMath.scale(col, (lvl * 0.8f + l.treble * 0.2f).coerceIn(0f, 1f)))
            }
            VibeStyle.SPECTRUM -> {
                val top = ColorMath.scale(cfg.bassColor, max(0.04f, max(l.bass, flash * 0.8f)))
                val hiShare = if (l.mid + l.treble > 0.001f) l.treble / (l.mid + l.treble) else 0f
                val bottom = ColorMath.scale(ColorMath.lerp(cfg.midColor, cfg.trebleColor, hiShare), max(0.04f, max(l.mid, l.treble)))
                RingFrame(top, bottom)
            }
        }
    }

    private fun palette(cfg: VibeConfig) = listOf(cfg.bassColor, cfg.midColor, cfg.trebleColor)

    private fun mix(cfg: VibeConfig, b: Float, m: Float, t: Float): Int {
        val sum = b + m + t
        if (sum < 0.02f) return ColorMath.BLACK
        val r = (ColorMath.red(cfg.bassColor) * b + ColorMath.red(cfg.midColor) * m + ColorMath.red(cfg.trebleColor) * t) / sum
        val g = (ColorMath.green(cfg.bassColor) * b + ColorMath.green(cfg.midColor) * m + ColorMath.green(cfg.trebleColor) * t) / sum
        val bl = (ColorMath.blue(cfg.bassColor) * b + ColorMath.blue(cfg.midColor) * m + ColorMath.blue(cfg.trebleColor) * t) / sum
        val lvl = (0.12f + 0.88f * max(b, max(m, t))).coerceIn(0f, 1f)
        return ColorMath.scale(ColorMath.rgb(r.toInt(), g.toInt(), bl.toInt()), lvl)
    }
}
