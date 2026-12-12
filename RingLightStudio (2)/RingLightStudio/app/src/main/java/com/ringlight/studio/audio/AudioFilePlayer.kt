package com.ringlight.studio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import com.ringlight.studio.hardware.DiagnosticsLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.ByteOrder

/**
 * Built-in mini player for Audio Vibe. Decodes any format the device supports (MP3, WAV, FLAC,
 * M4A/AAC, OGG/Opus) with MediaCodec, plays PCM via AudioTrack, and feeds the exact samples to the
 * analyzer *when they are heard* (delayed by the AudioTrack buffer), so the ring is beat-accurate.
 */
class AudioFilePlayer(
    private val context: Context,
    private val analyzer: AudioAnalyzer,
    private val log: DiagnosticsLog,
) {
    data class State(
        val uri: String? = null,
        val title: String? = null,
        val durationMs: Long = 0,
        val positionMs: Long = 0,
        val playing: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var thread: Thread? = null
    @Volatile private var quit = false
    @Volatile private var wantPlay = false
    @Volatile private var seekTo = -1L

    fun load(uri: Uri, autoPlay: Boolean = true) {
        stopThread()
        val title = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Audio"
        _state.value = State(uri = uri.toString(), title = title, loading = true)
        quit = false
        wantPlay = autoPlay
        seekTo = -1
        analyzer.reset()
        thread = Thread({ decodeLoop(uri) }, "audio-vibe-decoder").apply { start() }
    }

    fun play() { if (_state.value.uri != null) wantPlay = true }
    fun pause() { wantPlay = false }
    fun toggle() { if (wantPlay) pause() else play() }
    fun seek(ms: Long) { seekTo = ms.coerceAtLeast(0) }

    fun release() {
        stopThread()
        _state.value = State()
    }

    private fun stopThread() {
        quit = true
        thread?.let { runCatching { it.join(1500) } }
        thread = null
    }

    private fun decodeLoop(uri: Uri) {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            val ex = MediaExtractor().also { extractor = it }
            ex.setDataSource(context, uri, null)
            val idx = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalStateException("No audio track in file")
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            val durationMs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) / 1000 else 0L
            val dec = MediaCodec.createDecoderByType(mime).also { codec = it }
            dec.configure(fmt, null, null, 0)
            dec.start()

            var sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            var at = buildTrack(sampleRate, channels).also { track = it }
            analyzer.sampleRate = sampleRate
            _state.update { it.copy(durationMs = durationMs, loading = false, error = null) }
            log.i(TAG, "loaded $mime, ${sampleRate}Hz × $channels ch, ${durationMs / 1000}s")

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var framesWritten = 0L
            var baseMs = 0L
            val pending = ArrayDeque<Pair<Long, ShortArray>>()   // (startFrame, pcm) waiting to be heard
            var lastUi = 0L

            while (!quit) {
                val seek = seekTo
                if (seek >= 0) {
                    seekTo = -1
                    ex.seekTo(seek * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    dec.flush()
                    at.pause(); at.flush()
                    pending.clear(); framesWritten = 0; inputDone = false
                    baseMs = maxOf(0L, ex.sampleTime / 1000)
                    analyzer.reset()
                    _state.update { it.copy(positionMs = baseMs) }
                }
                if (!wantPlay) {
                    if (at.playState == AudioTrack.PLAYSTATE_PLAYING) at.pause()
                    if (_state.value.playing) _state.update { it.copy(playing = false) }
                    Thread.sleep(20)
                    continue
                }
                if (at.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    at.play()
                    _state.update { it.copy(playing = true) }
                }

                if (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val buf = dec.getInputBuffer(inIdx)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIdx, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(info, 5_000)
                when {
                    outIdx >= 0 -> {
                        val out = dec.getOutputBuffer(outIdx)!!
                        out.position(info.offset); out.limit(info.offset + info.size)
                        val pcm: ShortArray = if (floatPcm) {
                            val fb = out.order(ByteOrder.nativeOrder()).asFloatBuffer()
                            ShortArray(fb.remaining()) { (fb.get().coerceIn(-1f, 1f) * 32767).toInt().toShort() }
                        } else {
                            val sb = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                            ShortArray(sb.remaining()).also { sb.get(it) }
                        }
                        dec.releaseOutputBuffer(outIdx, false)
                        if (pcm.isNotEmpty()) {
                            pending.addLast(framesWritten to pcm)
                            var off = 0
                            while (off < pcm.size && !quit && seekTo < 0) {
                                val w = at.write(pcm, off, pcm.size - off)
                                if (w <= 0) break
                                off += w
                                feedHeard(at, pending, channels)
                            }
                            framesWritten += pcm.size / channels
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            // Drain what's buffered, then rewind & pause.
                            while (!quit && at.playbackHeadPosition < framesWritten && wantPlay && seekTo < 0) {
                                feedHeard(at, pending, channels); Thread.sleep(10)
                            }
                            wantPlay = false
                            seekTo = 0
                            log.i(TAG, "track ended")
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = dec.outputFormat
                        val sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        if (sr != sampleRate || ch != channels) {
                            sampleRate = sr; channels = ch
                            at.release()
                            at = buildTrack(sr, ch).also { track = it }
                            analyzer.sampleRate = sr
                            framesWritten = 0; pending.clear()
                            baseMs = _state.value.positionMs
                        }
                    }
                }
                feedHeard(at, pending, channels)
                val now = System.currentTimeMillis()
                if (now - lastUi > 100) {
                    lastUi = now
                    val pos = baseMs + at.playbackHeadPosition.toLong() * 1000 / sampleRate
                    _state.update { it.copy(positionMs = pos) }
                }
            }
        } catch (e: InterruptedException) {
            // quitting
        } catch (e: Exception) {
            log.e(TAG, "playback failed", e)
            _state.update { it.copy(loading = false, playing = false, error = e.message ?: "Cannot play this file") }
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
            _state.update { it.copy(playing = false) }
        }
    }

    private fun feedHeard(at: AudioTrack, pending: ArrayDeque<Pair<Long, ShortArray>>, channels: Int) {
        val head = at.playbackHeadPosition.toLong()
        while (pending.isNotEmpty() && pending.first().first <= head) {
            val (_, pcm) = pending.removeFirst()
            analyzer.feedPcm16(pcm, pcm.size, channels)
        }
    }

    private fun buildTrack(sampleRate: Int, channels: Int): AudioTrack {
        val mask = if (channels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        require(channels <= 2) { "Only mono/stereo files are supported (file has $channels channels)" }
        val min = AudioTrack.getMinBufferSize(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(sampleRate).setChannelMask(mask)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
            )
            .setBufferSizeInBytes(min * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    companion object { const val TAG = "AudioVibe" }
}
