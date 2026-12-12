package com.ringlight.studio.engine

import android.os.SystemClock
import com.ringlight.studio.audio.AudioAnalyzer
import com.ringlight.studio.audio.MediaWatcher
import com.ringlight.studio.audio.SfxScheduler
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.EffectParams
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.RingFrame
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.hardware.LedHardwareController
import com.ringlight.studio.script.ScriptRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Runs exactly one Program at a time. Every switch goes through collectLatest, so the previous
 * program is cancelled, its SFX stopped, and the LEDs are cleared before the next one starts.
 */
class LightPatternEngine(
    private val controller: LedHardwareController,
    private val scripts: ScriptRunner,
    private val settings: SettingsRepository,
    private val analyzer: AudioAnalyzer,
    private val media: MediaWatcher,
    private val sfx: SfxScheduler,
    private val log: DiagnosticsLog,
    private val scope: CoroutineScope,
) {
    private data class Request(val program: Program?, val seq: Long)

    private val request = MutableStateFlow(Request(null, 0))
    private val _current = MutableStateFlow<Program?>(null)
    /** Currently running program (null = off). */
    val current: StateFlow<Program?> = _current.asStateFlow()

    private val liveParams = MutableStateFlow(EffectParams())
    private val liveSolid = MutableStateFlow(ColorMath.BLACK)
    private val pythonDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "python-ring").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private var flashJob: Job? = null

    fun start() {
        scope.launch {
            request.collectLatest { req ->
                val p = req.program
                _current.value = p
                if (p == null) {
                    controller.submit(RingFrame.OFF)
                    return@collectLatest
                }
                log.i(TAG, "▶ ${p.displayName}")
                sfx.begin(p)
                try {
                    execute(p)
                    // finished naturally (non-looping mood, script returned, test timeout)
                    if (request.value.seq == req.seq) request.value = Request(null, req.seq + 1)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    log.e(TAG, "program '${p.displayName}' crashed", t)
                    if (request.value.seq == req.seq) request.value = Request(null, req.seq + 1)
                } finally {
                    withContext(NonCancellable) {
                        sfx.end()
                        controller.submit(RingFrame.OFF)
                    }
                }
            }
        }
    }

    fun play(program: Program) {
        if (program is Program.Effect) liveParams.value = program.params
        if (program is Program.Solid) liveSolid.value = program.color
        request.value = Request(program, request.value.seq + 1)
        if (program !is Program.Solid) {
            scope.launch { settings.update { it.copy(lastProgram = program) } }
        }
    }

    fun stop() {
        if (request.value.program != null) request.value = Request(null, request.value.seq + 1)
    }

    fun toggle(fallback: Program) {
        if (_current.value != null) stop() else play(settings.settings.value.lastProgram ?: fallback)
    }

    /** Live parameter change without restarting (no LED-off blink). */
    fun tune(params: EffectParams) {
        val cur = _current.value as? Program.Effect ?: return
        liveParams.value = params
        _current.value = cur.copy(params = params)
        scope.launch { settings.update { it.copy(lastProgram = cur.copy(params = params)) } }
    }

    /** Zero-lag color updates for Color Lab: starts a solid program once, then just retargets it. */
    fun liveColor(color: Int, label: String = "Color Lab") {
        val cur = _current.value
        if (cur is Program.Solid && cur.label == label) {
            liveSolid.value = color
            _current.value = cur.copy(color = color)
        } else {
            play(Program.Solid(color, label))
        }
    }

    /** Test button: solid color for a few seconds, then off. */
    fun test(color: Int, seconds: Int = 4) {
        play(Program.Solid(color, "Test ${ColorMath.toHex(color)}"))
        val seq = request.value.seq
        scope.launch {
            delay(seconds * 1000L)
            if (request.value.seq == seq) stop()
        }
    }

    /** Short notification blink, only when nothing else is running. */
    fun notificationFlash(color: Int) {
        if (_current.value != null || flashJob?.isActive == true) return
        flashJob = scope.launch {
            repeat(2) {
                controller.submit(RingFrame.solid(color)); delay(140)
                controller.submit(RingFrame.OFF); delay(120)
            }
        }
    }

    private suspend fun execute(p: Program) {
        when (p) {
            is Program.Effect -> {
                var params = liveParams.value
                var src = Patterns.forEffect(p.id, params)
                runLoop(withSfx = true) { t ->
                    val lp = liveParams.value
                    if (lp != params) { params = lp; src = Patterns.forEffect(p.id, lp) }
                    src.frameAt(t)
                }
            }
            is Program.Mood -> {
                val src = Patterns.forKeyframes(p.steps, p.loop)
                runLoop(withSfx = false) { t -> src.frameAt(t) }
            }
            is Program.Solid -> runLoop(withSfx = false, useSpeed = false) { RingFrame.solid(liveSolid.value) }
            is Program.AudioVibe -> {
                val src = VibeFrameSource(
                    p.style,
                    levels = { analyzer.levels.value },
                    config = { settings.settings.value.vibeConfig },
                    paused = {
                        val s = settings.settings.value
                        val np = media.now.value
                        p.source == com.ringlight.studio.core.VibeSource.SYSTEM && s.autoPauseNoMedia && np.available && !np.playing
                    },
                )
                runLoop(withSfx = false, useSpeed = false) { t -> src.frameAt(t) }
            }
            is Program.Script -> coroutineScope {
                scripts.clearConsole()
                val job = async(pythonDispatcher) { scripts.execute(p.code, p.language, p.name) }
                try {
                    job.await()
                } catch (c: CancellationException) {
                    scripts.requestStop()
                    throw c
                }
            }
        }
    }

    /** ~120 fps render loop on a speed-warped virtual clock. */
    private suspend inline fun runLoop(withSfx: Boolean, useSpeed: Boolean = true, frame: (Long) -> RingFrame?) {
        var last = SystemClock.elapsedRealtimeNanos()
        var vt = 0.0
        while (currentCoroutineContext().isActive) {
            val now = SystemClock.elapsedRealtimeNanos()
            val speed = if (useSpeed) settings.settings.value.speed.coerceIn(0.1f, 5f) else 1f
            vt += (now - last) / 1_000_000.0 * speed
            last = now
            val t = vt.toLong()
            val f = frame(t) ?: return
            controller.submit(f)
            if (withSfx) sfx.tick(t)
            delay(FRAME_MS)
        }
    }

    companion object {
        const val TAG = "Engine"
        private const val FRAME_MS = 8L
    }
}
