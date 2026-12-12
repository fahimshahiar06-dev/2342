package com.ringlight.studio.engine

import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.EffectParams
import com.ringlight.studio.core.Keyframe
import com.ringlight.studio.core.RingFrame
import com.ringlight.studio.core.Transition
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A pure function of (virtual) time. Returning null means "finished".
 * Pure time-based sources keep animations jitter-free regardless of frame pacing.
 */
fun interface FrameSource {
    fun frameAt(tMs: Long): RingFrame?
}

private val BLACK = ColorMath.BLACK
private val RED = ColorMath.rgb(255, 0, 34)
private val BLUE = ColorMath.rgb(0, 64, 255)
private val WHITE = ColorMath.rgb(255, 255, 255)

/** Deterministic 0..1 hash (SplitMix/Murmur finalizer). */
internal fun hash01(n: Long, seed: Int = 0): Float {
    var x = n + seed.toLong() * -0x61c8864680b583ebL
    x = (x xor (x ushr 33)) * -0xae502812aa7333L
    x = (x xor (x ushr 33)) * -0x3b314601e57a13adL
    x = x xor (x ushr 33)
    return ((x ushr 11).toDouble() / (1L shl 53).toDouble()).toFloat()
}

/** Smooth 1D value noise in 0..1. */
internal fun noise(x: Double, seed: Int = 0): Float {
    val i = floor(x).toLong()
    val f = (x - i).toFloat()
    val u = f * f * (3f - 2f * f)
    val a = hash01(i, seed)
    val b = hash01(i + 1, seed)
    return a + (b - a) * u
}

private fun paletteAt(palette: List<Int>, pos: Float): Int {
    if (palette.isEmpty()) return BLACK
    if (palette.size == 1) return palette[0]
    val p = ((pos % 1f) + 1f) % 1f * palette.size
    val i = p.toInt() % palette.size
    val j = (i + 1) % palette.size
    return ColorMath.lerp(palette[i], palette[j], p - p.toInt())
}

private fun breathe(t: Long, periodMs: Double, lo: Float, hi: Float, phase: Double = 0.0): Float {
    val s = (sin(2 * PI * (t / periodMs) + phase) + 1.0) / 2.0
    return lo + (hi - lo) * s.toFloat()
}

/** Timeline of fixed segments, optionally looping. */
private class SequenceSource(private val segments: List<Pair<Int, RingFrame>>, private val loop: Boolean = true) : FrameSource {
    private val total = segments.sumOf { it.first }.toLong().coerceAtLeast(1)
    override fun frameAt(tMs: Long): RingFrame? {
        if (!loop && tMs >= total) return null
        var t = tMs % total
        for ((d, f) in segments) {
            if (t < d) return f
            t -= d
        }
        return segments.last().second
    }
}

object Patterns {

    fun forEffect(id: EffectId, p: EffectParams): FrameSource {
        val flash = p.flashMs.coerceIn(20, 1000)
        val gap = p.gapMs.coerceIn(0, 3000)
        return when (id) {
            EffectId.POLICE_DOUBLE -> {
                val inner = (flash * 0.8f).toInt().coerceAtLeast(20)
                SequenceSource(
                    listOf(
                        flash to RingFrame(RED, BLACK), inner to RingFrame.OFF,
                        flash to RingFrame(RED, BLACK), gap to RingFrame.OFF,
                        flash to RingFrame(BLACK, BLUE), inner to RingFrame.OFF,
                        flash to RingFrame(BLACK, BLUE), gap to RingFrame.OFF,
                    ).filter { it.first > 0 }
                )
            }
            EffectId.POLICE_SINGLE -> SequenceSource(
                listOf(
                    flash to RingFrame(RED, RED), gap to RingFrame.OFF,
                    flash to RingFrame(BLUE, BLUE), gap to RingFrame.OFF,
                ).filter { it.first > 0 }
            )
            EffectId.POLICE_PURSUIT -> {
                val q = flash.coerceAtLeast(25)
                val seg = ArrayList<Pair<Int, RingFrame>>()
                repeat(3) { seg += q to RingFrame(RED, BLUE); seg += q to RingFrame.OFF }
                repeat(3) { seg += q to RingFrame(BLUE, RED); seg += q to RingFrame.OFF }
                seg += q to RingFrame.solid(WHITE); seg += q to RingFrame.OFF
                seg += q to RingFrame.solid(WHITE)
                if (gap > 0) seg += gap to RingFrame.OFF
                SequenceSource(seg)
            }

            EffectId.FLICKER_HF -> FrameSource { t ->
                val hz = p.hz.coerceIn(1f, 40f)
                fun ring(seed: Int): Int {
                    val bucket = (t * hz / 1000.0).toLong()
                    val r = hash01(bucket, seed)
                    val on = r > 0.25f + 0.5f * (1f - p.intensity)
                    val lvl = if (on) 0.55f + 0.45f * hash01(bucket, seed + 7) else 0.04f
                    return ColorMath.scale(ColorMath.rgb(232, 244, 255), lvl)
                }
                RingFrame(ring(1), ring(2))
            }
            EffectId.CANDLE -> FrameSource { t ->
                fun ring(seed: Int): Int {
                    val n = 0.6f * noise(t / 140.0, seed) + 0.4f * noise(t / 47.0, seed + 11)
                    val depth = 0.25f + 0.5f * p.intensity
                    val lvl = (1f - depth) + depth * n
                    val col = ColorMath.lerp(ColorMath.rgb(255, 110, 20), ColorMath.rgb(255, 196, 102), n)
                    return ColorMath.scale(col, lvl)
                }
                RingFrame(ring(3), ring(4))
            }
            EffectId.CAMPFIRE -> FrameSource { t ->
                fun ring(seed: Int): Int {
                    val base = 0.5f * noise(t / 90.0, seed) + 0.3f * noise(t / 31.0, seed + 5) + 0.2f * noise(t / 13.0, seed + 9)
                    val crack = if (hash01(t / 60, seed + 21) > 0.96f) 0.35f else 0f
                    val lvl = (0.25f + 0.75f * base * (0.6f + 0.4f * p.intensity) + crack).coerceIn(0f, 1f)
                    val col = if (base < 0.5f) ColorMath.lerp(ColorMath.rgb(179, 18, 0), ColorMath.rgb(255, 90, 0), base * 2f)
                    else ColorMath.lerp(ColorMath.rgb(255, 90, 0), ColorMath.rgb(255, 194, 51), (base - 0.5f) * 2f)
                    return ColorMath.scale(col, lvl)
                }
                RingFrame(ring(5), ring(6))
            }
            EffectId.LIGHTNING -> FrameSource { t ->
                val ambient = ColorMath.scale(ColorMath.rgb(40, 60, 160), breathe(t, 6000.0, 0.06f, 0.16f))
                val bolt = ColorMath.rgb(221, 230, 255)
                fun ring(seed: Int, shift: Long): Int {
                    val bucketLen = 140L
                    val tt = t + shift
                    val bucket = tt / bucketLen
                    val within = tt % bucketLen
                    val threshold = 0.975f - 0.07f * p.intensity
                    if (hash01(bucket, seed) <= threshold) return ambient
                    val lvl = when {
                        within < 35 -> 1f
                        within < 55 -> 0.05f
                        within < 85 -> 0.75f
                        within < 110 -> 0.3f
                        else -> 0.1f
                    }
                    return ColorMath.lerp(ambient, bolt, lvl)
                }
                RingFrame(ring(8, 0), ring(8, 40))
            }
            EffectId.STROBE -> FrameSource { t ->
                val period = 1000.0 / p.hz.coerceIn(0.5f, 25f)
                val on = (t % period) < period * p.duty.coerceIn(0.05f, 0.95f)
                if (on) RingFrame.solid(WHITE) else RingFrame.OFF
            }

            EffectId.CYBERPUNK -> FrameSource { t ->
                val pos = t / 6000f
                var top = paletteAt(id.palette, pos)
                var bottom = paletteAt(id.palette, pos + 0.5f)
                val g = hash01(t / 90, 31)
                if (g > 0.985f - 0.03f * p.intensity) {
                    val tmp = top; top = bottom; bottom = tmp
                } else if (g < 0.006f * (0.5f + p.intensity)) {
                    top = WHITE
                }
                val lvl = breathe(t, 2400.0, 0.75f, 1f)
                RingFrame(ColorMath.scale(top, lvl), ColorMath.scale(bottom, lvl))
            }
            EffectId.SUNSET -> FrameSource { t ->
                val pos = t / 14000f
                val lvl = breathe(t, 5000.0, 0.65f, 1f)
                RingFrame(
                    ColorMath.scale(paletteAt(id.palette, pos), lvl),
                    ColorMath.scale(paletteAt(id.palette, pos + 0.15f), lvl),
                )
            }
            EffectId.OCEAN -> FrameSource { t ->
                val pos = t / 9000f
                RingFrame(
                    ColorMath.scale(paletteAt(id.palette, pos), breathe(t, 3200.0, 0.35f, 1f)),
                    ColorMath.scale(paletteAt(id.palette, pos + 0.2f), breathe(t, 3200.0, 0.35f, 1f, PI * 0.6)),
                )
            }
            EffectId.EMERALD -> FrameSource { t ->
                val pos = t / 16000f
                RingFrame(
                    ColorMath.scale(paletteAt(id.palette, pos), breathe(t, 4200.0, 0.3f, 1f)),
                    ColorMath.scale(paletteAt(id.palette, pos + 0.33f), breathe(t, 4200.0, 0.3f, 1f, PI / 3)),
                )
            }
            EffectId.AURORA -> FrameSource { t ->
                val top = paletteAt(id.palette, noise(t / 2600.0, 41) * 1.6f)
                val bottom = paletteAt(id.palette, noise(t / 2600.0, 42) * 1.6f + 0.3f)
                RingFrame(
                    ColorMath.scale(top, 0.35f + 0.65f * noise(t / 1500.0, 43)),
                    ColorMath.scale(bottom, 0.35f + 0.65f * noise(t / 1500.0, 44)),
                )
            }
            EffectId.ZEN -> FrameSource { t ->
                val hi = 0.15f + 0.5f * p.intensity
                val lvl = breathe(t, 8000.0, 0.02f, hi, -PI / 2)
                val col = ColorMath.lerp(id.palette[1], id.palette[0], lvl / hi)
                RingFrame.solid(ColorMath.scale(col, lvl / hi * hi))
            }
            EffectId.PARTY -> FrameSource { t ->
                val beat = 500L
                val n = t / beat
                val phase = (t % beat) / beat.toFloat()
                val env = exp(-phase * 3.2f)
                val top = id.palette[(hash01(n, 51) * id.palette.size).toInt().coerceIn(0, id.palette.size - 1)]
                val bottom = id.palette[(hash01(n, 52) * id.palette.size).toInt().coerceIn(0, id.palette.size - 1)]
                RingFrame(ColorMath.scale(top, max(0.08f, env)), ColorMath.scale(bottom, max(0.08f, env)))
            }

            EffectId.GAMING -> FrameSource { t ->
                val h = (t % 3000L) / 3000f * 360f
                RingFrame(ColorMath.hsv(h, 1f, 1f), ColorMath.hsv(h + 180f, 1f, 1f))
            }
            EffectId.GAMING_PULSE -> FrameSource { t ->
                val period = 900.0
                val ph = (t % period.toLong()) / period
                val env = if (ph < 0.15) ph / 0.15 else exp(-(ph - 0.15) * 4.0)
                val lo = 0.05f + 0.25f * (1f - p.intensity)
                val lvl = lo + (1f - lo) * env.toFloat()
                RingFrame.solid(ColorMath.scale(id.palette[0], lvl))
            }
        }
    }

    fun forKeyframes(steps: List<Keyframe>, loop: Boolean): FrameSource {
        if (steps.isEmpty()) return FrameSource { RingFrame.OFF }
        val norm = steps.map { it.copy(holdMs = it.holdMs.coerceIn(50, 5000), gapMs = it.gapMs.coerceIn(0, 5000)) }
        val total = norm.sumOf { (it.holdMs + it.gapMs).toLong() }.coerceAtLeast(1)
        return FrameSource { tMs ->
            if (!loop && tMs >= total) return@FrameSource null
            var t = tMs % total
            for ((i, s) in norm.withIndex()) {
                if (t < s.holdMs) {
                    val prevIdx = if (i == 0) norm.lastIndex else i - 1
                    val prev = norm[prevIdx]
                    val prevColor = if (prev.gapMs > 0 || (!loop && i == 0)) BLACK else prev.color
                    val u = t.toFloat()
                    val color = when (s.transition) {
                        Transition.HARD_CUT -> s.color
                        Transition.PULSE -> ColorMath.scale(s.color, sin(PI * u / s.holdMs).toFloat())
                        Transition.SMOOTH_FADE -> {
                            val fade = min(s.holdMs * 0.5f, 700f)
                            if (u < fade) ColorMath.lerp(prevColor, s.color, u / fade) else s.color
                        }
                    }
                    return@FrameSource RingFrame.solid(color)
                }
                t -= s.holdMs
                if (t < s.gapMs) return@FrameSource RingFrame.OFF
                t -= s.gapMs
            }
            RingFrame.OFF
        }
    }

    fun solid(color: Int) = FrameSource { RingFrame.solid(color) }
}
