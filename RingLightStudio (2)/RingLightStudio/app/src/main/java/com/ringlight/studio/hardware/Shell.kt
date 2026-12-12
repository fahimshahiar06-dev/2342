package com.ringlight.studio.hardware

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit

data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String) {
    val ok: Boolean get() = exitCode == 0
    val combined: String get() = listOf(stdout.trim(), stderr.trim()).filter { it.isNotEmpty() }.joinToString("\n")
}

object Shell {
    /** Runs a one-shot command on an already-started process (e.g. `sh -c cmd`). */
    suspend fun collect(process: Process, timeoutMs: Long): ShellResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val out = async { runCatching { process.inputStream.bufferedReader().readText() }.getOrDefault("") }
            val err = async { runCatching { process.errorStream.bufferedReader().readText() }.getOrDefault("") }
            val code = withTimeoutOrNull(timeoutMs) { runInterruptible { process.waitFor() } }
            if (code == null) {
                runCatching { process.destroy() }
            }
            ShellResult(code ?: -1, out.await(), if (code == null) err.await() + "\n[timeout after ${timeoutMs}ms]" else err.await())
        }
    }

    suspend fun runLocal(vararg cmd: String, timeoutMs: Long = 5000): ShellResult = withContext(Dispatchers.IO) {
        try {
            collect(ProcessBuilder(*cmd).start(), timeoutMs)
        } catch (e: IOException) {
            ShellResult(-1, "", e.message ?: "IOException")
        }
    }
}

/**
 * A long-lived interactive `sh` (via Shizuku or `su`) that receives one command line per frame.
 * Avoids spawning a process per LED update.
 */
class PersistentShell(
    private val name: String,
    private val log: DiagnosticsLog,
    private val factory: () -> Process,
) {
    private var process: Process? = null
    private var writer: OutputStreamWriter? = null

    @Synchronized
    fun send(command: String): Boolean {
        repeat(2) { attempt ->
            try {
                val w = writer ?: start()
                w.write(command)
                w.write("\n")
                w.flush()
                return true
            } catch (e: Exception) {
                log.w(name, "shell write failed (attempt ${attempt + 1}): ${e.message}")
                closeQuietly()
            }
        }
        return false
    }

    private fun start(): OutputStreamWriter {
        val p = factory()
        process = p
        val w = OutputStreamWriter(p.outputStream)
        writer = w
        drain(p.errorStream, true)
        drain(p.inputStream, false)
        log.i(name, "interactive shell started")
        return w
    }

    private fun drain(stream: java.io.InputStream, isErr: Boolean) {
        Thread({
            try {
                stream.bufferedReader().forEachLine { line ->
                    if (line.isNotBlank()) {
                        if (isErr) log.w(name, "stderr: $line") else log.d(name, "stdout: $line")
                    }
                }
            } catch (_: Exception) {
            }
        }, "$name-drain").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun close() = closeQuietly()

    private fun closeQuietly() {
        runCatching { writer?.write("exit\n"); writer?.flush() }
        runCatching { writer?.close() }
        runCatching {
            val p = process
            if (p != null && !p.waitFor(300, TimeUnit.MILLISECONDS)) p.destroy()
        }
        writer = null
        process = null
    }
}
