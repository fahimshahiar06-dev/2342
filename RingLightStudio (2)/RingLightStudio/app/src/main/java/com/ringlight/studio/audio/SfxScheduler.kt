package com.ringlight.studio.audio

import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.EffectParams
import com.ringlight.studio.core.Program
import com.ringlight.studio.engine.hash01

/**
 * Decides which SFX to fire for the running program, evaluated each engine frame against the same
 * virtual clock the light pattern uses – so thunder lands on the lightning strike, the chirp on the
 * police cycle, the glitch crackle on the Cyberpunk glitch.
 */
class SfxScheduler(private val sfx: SoundFxManager) {
    private var program: Program? = null
    private var lastT = 0L
    private var nextCueAt = 0L

    fun begin(p: Program) {
        program = p
        lastT = 0L
        nextCueAt = 0L
        val e = p as? Program.Effect
        when (e?.id) {
            EffectId.CYBERPUNK, EffectId.GAMING -> sfx.startLoop(Sfx.SCIFI_HUM, e.id.name)
            else -> sfx.stopLoop()
        }
        if (e != null) startCue(e.id)?.let { sfx.play(it, e.id.name, 0.8f) }
        if (p is Program.Mood) sfx.play(Sfx.CHIME, "CUSTOM_MOOD", 0.6f)
    }

    fun end() {
        sfx.stopLoop()
        program = null
    }

    fun tick(t: Long) {
        val e = program as? Program.Effect ?: return
        val key = e.id.name
        val prev = lastT
        lastT = t
        if (t <= prev) return
        when (e.id) {
            EffectId.POLICE_DOUBLE, EffectId.POLICE_SINGLE, EffectId.POLICE_PURSUIT -> {
                val cycle = policeCycle(e.id, e.params).coerceAtLeast(1)
                val every = (2200L / cycle + 1) * cycle            // whole cycles, ≥ ~2.2 s
                if (crossed(prev, t, every)) sfx.play(Sfx.SIREN_CHIRP, key, 0.7f)
            }
            EffectId.LIGHTNING -> {
                val threshold = 0.975f - 0.07f * e.params.intensity
                for (b in (prev / 140 + 1)..(t / 140)) {
                    if (hash01(b, 8) > threshold && hash01(b - 1, 8) <= threshold) {
                        sfx.play(Sfx.THUNDER, key, 0.9f, 0.85f + 0.3f * hash01(b, 99)); break
                    }
                }
            }
            EffectId.CYBERPUNK -> {
                for (b in (prev / 90 + 1)..(t / 90)) {
                    if (hash01(b, 31) > 0.985f - 0.03f * e.params.intensity) { sfx.play(Sfx.CRACKLE, key, 0.6f); break }
                }
            }
            EffectId.FLICKER_HF, EffectId.CAMPFIRE, EffectId.CANDLE, EffectId.STROBE -> {
                if (t >= nextCueAt) {
                    if (nextCueAt > 0) sfx.play(Sfx.CRACKLE, key, if (e.id == EffectId.CANDLE) 0.3f else 0.55f)
                    nextCueAt = t + 1500 + (hash01(t, 3) * 2500).toLong()
                }
            }
            EffectId.GAMING_PULSE -> if (crossed(prev, t, 900)) sfx.play(Sfx.SCIFI_PULSE, key, 0.7f)
            EffectId.PARTY -> if (crossed(prev, t, 2000)) sfx.play(Sfx.SCIFI_PULSE, key, 0.45f, 1.4f)
            EffectId.ZEN -> if (crossed(prev, t, 8000)) sfx.play(Sfx.CHIME, key, 0.4f, 0.75f)
            EffectId.SUNSET, EffectId.OCEAN, EffectId.EMERALD, EffectId.AURORA ->
                if (crossed(prev, t, 12000)) sfx.play(Sfx.CHIME, key, 0.35f, 0.9f)
            EffectId.GAMING -> Unit
        }
    }

    private fun crossed(prev: Long, t: Long, period: Long) = prev / period != t / period

    private fun startCue(id: EffectId): Sfx? = when (id.category) {
        com.ringlight.studio.core.EffectCategory.EMERGENCY -> Sfx.SIREN_CHIRP
        com.ringlight.studio.core.EffectCategory.FLICKER -> if (id == EffectId.LIGHTNING) Sfx.THUNDER else Sfx.CRACKLE
        com.ringlight.studio.core.EffectCategory.GAMING -> Sfx.SCIFI_PULSE
        com.ringlight.studio.core.EffectCategory.AMBIENT -> if (id == EffectId.CYBERPUNK) Sfx.SCIFI_PULSE else Sfx.CHIME
        com.ringlight.studio.core.EffectCategory.CUSTOM -> null
    }

    private fun policeCycle(id: EffectId, p: EffectParams): Long {
        val f = p.flashMs.coerceIn(20, 1000).toLong(); val g = p.gapMs.coerceIn(0, 3000).toLong()
        return when (id) {
            EffectId.POLICE_DOUBLE -> 2 * (2 * f + (f * 0.8).toLong().coerceAtLeast(20) + g)
            EffectId.POLICE_SINGLE -> 2 * (f + g)
            else -> 15 * f.coerceAtLeast(25) + g
        }
    }
}
