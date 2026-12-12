package com.ringlight.studio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.hardware.DiagnosticsLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx(val file: String) {
    SIREN_CHIRP("siren_chirp"),
    THUNDER("thunder"),
    CRACKLE("crackle"),
    SCIFI_HUM("scifi_hum"),
    SCIFI_PULSE("scifi_pulse"),
    CHIME("chime"),
    UI_TAP("ui_tap"),
    UI_TOGGLE("ui_toggle"),
}

/**
 * Low-latency SFX via SoundPool. All sounds are synthesised procedurally on first launch
 * (no bundled/licensed audio) and cached as WAV. Drop your own WAV/OGG files named after
 * [Sfx.file] into the app's files/sfx_override folder to replace any of them.
 */
class SoundFxManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val log: DiagnosticsLog,
    scope: CoroutineScope,
) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()

    private val ids = ConcurrentHashMap<Sfx, Int>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()
    @Volatile private var loopStream = 0
    @Volatile private var loopSfx: Sfx? = null

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) loaded += sampleId }
        scope.launch(Dispatchers.IO) {
            try {
                val dir = File(context.filesDir, "sfx").apply { mkdirs() }
                val override = File(context.filesDir, "sfx_override")
                for (s in Sfx.entries) {
                    val custom = override.listFiles()?.firstOrNull { it.nameWithoutExtension == s.file }
                    val f = custom ?: File(dir, "${s.file}_v1.wav").also { if (!it.exists()) writeWav(it, synth(s)) }
                    ids[s] = pool.load(f.absolutePath, 1)
                }
                log.i(TAG, "${ids.size} sound effects ready")
            } catch (e: Exception) {
                log.e(TAG, "SFX init failed", e)
            }
        }
    }

    private val s get() = settings.settings.value

    /** Mode/effect sound. [modeKey] is used for per-mode mute. */
    fun play(sfx: Sfx, modeKey: String? = null, gain: Float = 1f, rate: Float = 1f) {
        val st = s
        if (!st.sfxEnabled) return
        if (modeKey != null && modeKey in st.sfxMutedModes) return
        val id = ids[sfx] ?: return
        if (id !in loaded) return
        val v = (st.sfxVolume * gain).coerceIn(0f, 1f)
        pool.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun ui(sfx: Sfx = Sfx.UI_TAP) {
        val st = s
        if (!st.uiSounds) return
        val id = ids[sfx] ?: return
        if (id !in loaded) return
        val v = (st.sfxVolume * 0.45f).coerceIn(0f, 1f)
        pool.play(id, v, v, 0, 0, 1f)
    }

    fun startLoop(sfx: Sfx, modeKey: String?) {
        if (loopSfx == sfx && loopStream != 0) return
        stopLoop()
        val st = s
        if (!st.sfxEnabled || (modeKey != null && modeKey in st.sfxMutedModes)) return
        val id = ids[sfx] ?: return
        if (id !in loaded) return
        val v = (st.sfxVolume * 0.35f).coerceIn(0f, 1f)
        loopStream = pool.play(id, v, v, 0, -1, 1f)
        loopSfx = sfx
    }

    fun stopLoop() {
        if (loopStream != 0) pool.stop(loopStream)
        loopStream = 0
        loopSfx = null
    }

    fun onVolumeChanged() {
        if (loopStream != 0) {
            val v = (s.sfxVolume * 0.35f).coerceIn(0f, 1f)
            if (s.sfxEnabled) pool.setVolume(loopStream, v, v) else stopLoop()
        }
    }

    // ---------------------------------------------------------------- synthesis

    private fun synth(s: Sfx): FloatArray = when (s) {
        Sfx.SIREN_CHIRP -> gen(0.62f) { t, _ ->
            val sweep = (sin(2 * PI * 3.2 * t - PI / 2) + 1) / 2          // up-down ×2
            val f = 620 + 820 * sweep
            phase += 2 * PI * f / SR
            val tone = sin(phase) + 0.33 * sin(3 * phase) + 0.2 * sin(5 * phase)
            (tone * 0.45 * env(t, 0.01, 0.62, 0.08)).toFloat()
        }
        Sfx.THUNDER -> {
            val rnd = Random(7); var brown = 0.0; var lp = 0.0
            gen(2.8f) { t, _ ->
                brown = (brown + rnd.nextDouble(-1.0, 1.0) * 0.08).coerceIn(-1.0, 1.0)
                lp += (brown - lp) * 0.08
                val crack = if (t < 0.18) rnd.nextDouble(-1.0, 1.0) * exp(-t * 22) * 0.8 else 0.0
                val rumble = 0.6 + 0.4 * sin(2 * PI * 1.7 * t) * sin(2 * PI * 0.6 * t)
                ((lp * 2.6 * rumble + crack) * exp(-t * 1.3) * min(1.0, t / 0.03)).toFloat()
            }
        }
        Sfx.CRACKLE -> {
            val rnd = Random(11); var hp = 0.0; var prev = 0.0; var burst = 0.0
            gen(0.4f) { t, _ ->
                if (rnd.nextDouble() < 0.004) burst = 1.0
                burst *= 0.993
                val w = rnd.nextDouble(-1.0, 1.0)
                hp = 0.85 * (hp + w - prev); prev = w
                (hp * burst * 0.9 * env(t, 0.002, 0.4, 0.05)).toFloat()
            }
        }
        Sfx.SCIFI_HUM -> gen(1.0f) { t, _ ->   // integer cycles in 1 s → seamless loop
            val vib = 1 + 0.15 * sin(2 * PI * 2 * t)
            ((0.5 * sin(2 * PI * 55 * t) + 0.3 * sin(2 * PI * 110 * t) * vib + 0.12 * sin(2 * PI * 165 * t) +
                0.05 * sin(2 * PI * 440 * t) * sin(2 * PI * 4 * t)) * 0.5).toFloat()
        }
        Sfx.SCIFI_PULSE -> gen(0.32f) { t, _ ->
            val f = 70 + 110 * exp(-t * 18)
            phase += 2 * PI * f / SR
            ((sin(phase) * 0.8 + (if (t < 0.004) 0.6 else 0.0)) * exp(-t * 11)).toFloat()
        }
        Sfx.CHIME -> gen(2.2f) { t, _ ->
            val f = 880.0
            ((sin(2 * PI * f * t) * exp(-t * 2.2) + 0.5 * sin(2 * PI * f * 2.76 * t) * exp(-t * 4.0) +
                0.25 * sin(2 * PI * f * 5.4 * t) * exp(-t * 7.0)) * 0.32 * min(1.0, t / 0.004)).toFloat()
        }
        Sfx.UI_TAP -> gen(0.035f) { t, _ -> (sin(2 * PI * 2200 * t) * exp(-t * 140) * 0.5).toFloat() }
        Sfx.UI_TOGGLE -> gen(0.12f) { t, _ ->
            val f = if (t < 0.05) 1500.0 else 2250.0
            val tt = if (t < 0.05) t else t - 0.05
            (sin(2 * PI * f * tt) * exp(-tt * 70) * 0.45).toFloat()
        }
    }

    private var phase = 0.0

    private inline fun gen(seconds: Float, f: (Double, Int) -> Float): FloatArray {
        phase = 0.0
        val n = (seconds * SR).toInt()
        val out = FloatArray(n)
        for (i in 0 until n) out[i] = f(i.toDouble() / SR, i)
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        if (peak > 0.95f) for (i in out.indices) out[i] = out[i] / peak * 0.95f
        return out
    }

    private fun env(t: Double, attack: Double, len: Double, release: Double): Double = when {
        t < attack -> t / attack
        t > len - release -> ((len - t) / release).coerceAtLeast(0.0)
        else -> 1.0
    }

    private fun writeWav(file: File, data: FloatArray) {
        val pcm = ByteBuffer.allocate(data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.forEach { pcm.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.size * 2); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(SR); putInt(SR * 2)
            putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.size * 2)
        }
        FileOutputStream(file).use { it.write(header.array()); it.write(pcm.array()) }
    }

    companion object {
        const val TAG = "SFX"
        private const val SR = 44100
    }
}
