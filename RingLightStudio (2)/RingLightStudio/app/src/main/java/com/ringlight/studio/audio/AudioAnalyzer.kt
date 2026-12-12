package com.ringlight.studio.audio

import com.ringlight.studio.core.AudioLevels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time FFT analyzer. Feed mono float PCM (−1..1) from any source; it publishes smoothed
 * bass (20–150 Hz), mid (150–2 kHz) and treble (2–12 kHz) energy, beat onsets and visualizer bars.
 * Thread-safe for one producer thread.
 */
class AudioAnalyzer {
    private val _levels = MutableStateFlow(AudioLevels())
    val levels: StateFlow<AudioLevels> = _levels.asStateFlow()

    @Volatile var sensitivity = 0.6f
    @Volatile var smoothing = 0.5f

    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val ring = FloatArray(N)
    private var ringPos = 0
    private var filled = 0
    private var sinceHop = 0

    // adaptive normalisation + smoothing state
    private var bassS = 0f; private var midS = 0f; private var trebS = 0f
    private var bassPeak = 1e-3f; private var midPeak = 1e-3f; private var trebPeak = 1e-3f
    private val bassHistory = FloatArray(43)   // ~1 s of hops at 44.1 kHz / 1024
    private var histPos = 0
    private var lastBeatAt = 0L
    private var beatCount = 0L
    private val bars = FloatArray(BARS)

    @Volatile var sampleRate = 44100

    fun reset() {
        filled = 0; ringPos = 0; sinceHop = 0
        bassS = 0f; midS = 0f; trebS = 0f
        bassHistory.fill(0f); bars.fill(0f)
        _levels.value = AudioLevels()
    }

    /** Mono samples. */
    fun feed(samples: FloatArray, count: Int = samples.size) {
        for (i in 0 until count) {
            ring[ringPos] = samples[i]
            ringPos = (ringPos + 1) and (N - 1)
            if (filled < N) filled++
            if (++sinceHop >= HOP && filled == N) {
                sinceHop = 0
                analyze()
            }
        }
    }

    /** Interleaved 16-bit PCM. */
    fun feedPcm16(pcm: ShortArray, count: Int, channels: Int) {
        val frames = count / channels
        val mono = FloatArray(frames)
        for (f in 0 until frames) {
            var s = 0f
            for (c in 0 until channels) s += pcm[f * channels + c]
            mono[f] = s / channels / 32768f
        }
        feed(mono, frames)
    }

    /** Magnitude bytes from android.media.audiofx.Visualizer.getFft(). */
    fun feedVisualizerFft(fft: ByteArray, captureRate: Int) {
        val n = fft.size / 2
        val mags = FloatArray(n)
        mags[0] = kotlin.math.abs(fft[0].toFloat())
        for (k in 1 until n) {
            val r = fft[2 * k].toFloat(); val i = fft[2 * k + 1].toFloat()
            mags[k] = sqrt(r * r + i * i)
        }
        publish(mags, (captureRate / 1000f) / 2f / n)   // captureRate is in mHz
    }

    private fun analyze() {
        for (i in 0 until N) {
            re[i] = ring[(ringPos + i) and (N - 1)] * window[i]
            im[i] = 0f
        }
        fft(re, im)
        val mags = FloatArray(N / 2) { sqrt(re[it] * re[it] + im[it] * im[it]) }
        publish(mags, sampleRate.toFloat() / N)
    }

    private fun publish(mags: FloatArray, hzPerBin: Float) {
        fun band(lo: Float, hi: Float): Float {
            val a = max(1, (lo / hzPerBin).toInt())
            val b = min(mags.size - 1, (hi / hzPerBin).toInt())
            if (b < a) return 0f
            var s = 0f
            for (k in a..b) s += mags[k] * mags[k]
            return sqrt(s / (b - a + 1))
        }
        val bass = band(20f, 150f); val mid = band(150f, 2000f); val treb = band(2000f, 12000f)

        // Slowly decaying peaks give automatic gain control for quiet/loud tracks.
        bassPeak = max(bass, bassPeak * 0.997f).coerceAtLeast(1e-3f)
        midPeak = max(mid, midPeak * 0.997f).coerceAtLeast(1e-3f)
        trebPeak = max(treb, trebPeak * 0.997f).coerceAtLeast(1e-3f)

        val release = 0.55f + 0.42f * smoothing        // per-hop decay factor
        fun env(prev: Float, x: Float) = if (x > prev) prev + (x - prev) * 0.75f else prev * release + x * (1 - release)
        bassS = env(bassS, bass / bassPeak)
        midS = env(midS, mid / midPeak)
        trebS = env(trebS, treb / trebPeak)

        // Beat: instantaneous bass vs. recent average.
        val avg = bassHistory.average().toFloat()
        bassHistory[histPos] = bass; histPos = (histPos + 1) % bassHistory.size
        val threshold = 1.9f - 0.9f * sensitivity
        val now = System.nanoTime() / 1_000_000L
        val beat = bass > avg * threshold && bass / bassPeak > 0.35f && now - lastBeatAt > 140
        if (beat) { lastBeatAt = now; beatCount++ }

        // Log-spaced visualizer bars.
        for (b in 0 until BARS) {
            val f0 = 40f * Math.pow(12000.0 / 40.0, b / BARS.toDouble()).toFloat()
            val f1 = 40f * Math.pow(12000.0 / 40.0, (b + 1) / BARS.toDouble()).toFloat()
            val v = band(f0, f1)
            val db = (ln(1f + 40f * v / max(midPeak, bassPeak)) / ln(41f)).coerceIn(0f, 1f)
            bars[b] = if (db > bars[b]) db else bars[b] * release + db * (1 - release)
        }
        _levels.value = AudioLevels(
            bassS.coerceIn(0f, 1f), midS.coerceIn(0f, 1f), trebS.coerceIn(0f, 1f),
            beat, beatCount, bars.copyOf(),
        )
    }

    companion object {
        const val N = 1024
        const val HOP = 512
        const val BARS = 32

        /** In-place iterative radix-2 FFT. */
        fun fft(re: FloatArray, im: FloatArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) {
                    var t = re[i]; re[i] = re[j]; re[j] = t
                    t = im[i]; im[i] = im[j]; im[j] = t
                }
            }
            var len = 2
            while (len <= n) {
                val ang = -2 * PI / len
                val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
                var i = 0
                while (i < n) {
                    var cr = 1f; var ci = 0f
                    for (k in 0 until len / 2) {
                        val a = i + k; val b = a + len / 2
                        val xr = re[b] * cr - im[b] * ci
                        val xi = re[b] * ci + im[b] * cr
                        re[b] = re[a] - xr; im[b] = im[a] - xi
                        re[a] += xr; im[a] += xi
                        val ncr = cr * wr - ci * wi
                        ci = cr * wi + ci * wr; cr = ncr
                    }
                    i += len
                }
                len = len shl 1
            }
        }
    }
}
