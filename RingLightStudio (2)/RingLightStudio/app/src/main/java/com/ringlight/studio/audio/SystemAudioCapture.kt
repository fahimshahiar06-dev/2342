package com.ringlight.studio.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjection
import androidx.core.content.ContextCompat
import com.ringlight.studio.hardware.DiagnosticsLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Captures whatever any app is playing (TikTok, Reels, YouTube, Spotify…).
 *  • Playback capture: AudioPlaybackCaptureConfiguration over a MediaProjection (Android 10+).
 *    Apps that opt out of capture (allowAudioPlaybackCapture=false / DRM) are silent here.
 *  • Visualizer fallback: global output mix (session 0). Deprecated by Google but still
 *    implemented on many ROMs incl. HyperOS; needs RECORD_AUDIO.
 */
class SystemAudioCapture(
    private val context: Context,
    private val analyzer: AudioAnalyzer,
    private val log: DiagnosticsLog,
) {
    enum class Mode { NONE, PLAYBACK_CAPTURE, VISUALIZER }

    data class State(val mode: Mode = Mode.NONE, val active: Boolean = false, val error: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var record: AudioRecord? = null
    @Volatile private var reader: Thread? = null
    @Volatile private var visualizer: Visualizer? = null

    fun hasMicPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startPlaybackCapture(projection: MediaProjection): Boolean {
        stop()
        if (!hasMicPermission()) return fail(Mode.PLAYBACK_CAPTURE, "Microphone/audio permission not granted")
        return try {
            val cfg = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val sr = 44100
            val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
            val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord.Builder()
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(maxOf(minBuf, 8192) * 2)
                .setAudioPlaybackCaptureConfig(cfg)
                .build()
            if (rec.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("AudioRecord not initialized")
            analyzer.sampleRate = sr
            analyzer.reset()
            rec.startRecording()
            record = rec
            reader = Thread({
                val buf = ShortArray(2048)
                while (record === rec) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) analyzer.feedPcm16(buf, n, 2) else if (n < 0) break
                }
            }, "vibe-capture").apply { start() }
            _state.value = State(Mode.PLAYBACK_CAPTURE, true)
            log.i(TAG, "playback capture started")
            true
        } catch (e: Exception) {
            log.e(TAG, "playback capture failed", e)
            fail(Mode.PLAYBACK_CAPTURE, e.message ?: "Playback capture failed")
        }
    }

    fun startVisualizer(): Boolean {
        stop()
        if (!hasMicPermission()) return fail(Mode.VISUALIZER, "Microphone/audio permission not granted")
        return try {
            val v = Visualizer(0)
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            analyzer.reset()
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) analyzer.feedVisualizerFft(fft, samplingRate)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.enabled = true
            visualizer = v
            _state.value = State(Mode.VISUALIZER, true)
            log.i(TAG, "visualizer (session 0) started")
            true
        } catch (e: Throwable) {
            log.e(TAG, "visualizer failed", e)
            fail(Mode.VISUALIZER, "Visualizer unavailable on this ROM: ${e.message}")
        }
    }

    fun stop() {
        val r = record
        record = null
        if (r != null) {
            runCatching { r.stop() }
            reader?.let { runCatching { it.join(500) } }
            runCatching { r.release() }
        }
        reader = null
        visualizer?.let { v -> runCatching { v.enabled = false }; runCatching { v.release() } }
        visualizer = null
        if (_state.value.active) log.i(TAG, "capture stopped")
        _state.value = State()
        analyzer.reset()
    }

    private fun fail(mode: Mode, msg: String): Boolean {
        _state.value = State(mode, false, msg)
        return false
    }

    companion object { const val TAG = "Capture" }
}
