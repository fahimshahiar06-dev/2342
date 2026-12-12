package com.ringlight.studio.script

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.RingFrame
import com.ringlight.studio.core.ScriptLanguage
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.hardware.LedHardwareController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Object handed to Python. Method names are part of the Python-facing contract
 * (see ring_runtime.py) – do not rename.
 */
class RingBridge internal constructor(private val runner: ScriptRunner) {
    fun setColors(top: Int, bottom: Int) {
        runner.emit(RingFrame(ColorMath.fromRgb24(top), ColorMath.fromRgb24(bottom)))
    }

    /** Sleeps in small slices so Stop is honoured within ~10 ms. Returns false if stopped. */
    fun sleepMs(ms: Long): Boolean {
        val end = System.nanoTime() + ms * 1_000_000L
        while (runner.isRunning()) {
            val left = (end - System.nanoTime()) / 1_000_000L
            if (left <= 0) return true
            try {
                Thread.sleep(minOf(left, 10L))
            } catch (_: InterruptedException) {
                return false
            }
        }
        return false
    }

    fun isRunning(): Boolean = runner.isRunning()

    fun log(text: String, isError: Boolean) = runner.console(text, if (isError) ConsoleKind.ERR else ConsoleKind.OUT)
}

enum class ConsoleKind { OUT, ERR, SYS }

data class ConsoleLine(val text: String, val kind: ConsoleKind, val time: Long = System.currentTimeMillis())

class ScriptRunner(
    private val context: Context,
    private val controller: LedHardwareController,
    private val log: DiagnosticsLog,
) {
    private val _console = MutableStateFlow<List<ConsoleLine>>(emptyList())
    val console: StateFlow<List<ConsoleLine>> = _console.asStateFlow()

    @Volatile private var running = false
    @Volatile private var module: PyObject? = null

    fun isRunning() = running

    internal fun emit(frame: RingFrame) = controller.submit(frame)

    fun console(text: String, kind: ConsoleKind) {
        _console.update { (it + ConsoleLine(text, kind)).takeLast(400) }
    }

    fun clearConsole() { _console.value = emptyList() }

    @Synchronized
    private fun runtime(): PyObject {
        module?.let { return it }
        if (!Python.isStarted()) {
            val t0 = System.currentTimeMillis()
            Python.start(AndroidPlatform(context.applicationContext))
            log.i(TAG, "Python started in ${System.currentTimeMillis() - t0} ms")
        }
        return Python.getInstance().getModule("ring_runtime").also { module = it }
    }

    /** Blocking. Must run on the dedicated Python thread. Returns "ok" | "stopped" | "error". */
    fun execute(code: String, language: ScriptLanguage, name: String): String {
        val source = when (language) {
            ScriptLanguage.PYTHON -> code
            ScriptLanguage.EASY -> try {
                EasyCodeTranslator.translate(code)
            } catch (e: EasyCodeException) {
                console("Line ${e.line}: ${e.message}", ConsoleKind.ERR)
                return "error"
            }
        }
        running = true
        console("▶ Running “$name” (${language.label})", ConsoleKind.SYS)
        val started = System.currentTimeMillis()
        return try {
            val result = runtime().callAttr("run_script", source, RingBridge(this)).toString()
            val secs = (System.currentTimeMillis() - started) / 1000.0
            console(
                when (result) {
                    "stopped" -> "■ Stopped after ${"%.1f".format(secs)} s"
                    "error" -> "✖ Script ended with an error"
                    else -> "✔ Finished in ${"%.1f".format(secs)} s"
                }, ConsoleKind.SYS
            )
            result
        } catch (t: Throwable) {
            console("Runtime error: ${t.message}", ConsoleKind.ERR)
            log.e(TAG, "python runtime failure", t)
            "error"
        } finally {
            running = false
        }
    }

    /** Fast syntax check without running. Returns null when OK. */
    fun check(code: String, language: ScriptLanguage): String? = try {
        val src = if (language == ScriptLanguage.EASY) EasyCodeTranslator.translate(code) else code
        runtime().callAttr("check_syntax", src).toString().ifBlank { null }
    } catch (e: EasyCodeException) {
        "Line ${e.line}: ${e.message}"
    } catch (t: Throwable) {
        t.message
    }

    /** Safe from any thread. */
    fun requestStop() {
        if (!running) return
        running = false
        runCatching { module?.callAttr("request_stop") }
    }

    companion object { const val TAG = "Python" }
}
