package com.ringlight.studio.hardware

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class RootManager(private val log: DiagnosticsLog) {

    data class State(val binaryFound: Boolean = false, val granted: Boolean? = null) {
        val label: String
            get() = when {
                granted == true -> "Root granted"
                granted == false -> "su found but access denied"
                binaryFound -> "su binary detected – tap Check to request"
                else -> "Not detected"
            }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Cheap check that never triggers a root prompt. */
    suspend fun detectBinary() = withContext(Dispatchers.IO) {
        val found = SU_PATHS.any { runCatching { File(it).exists() }.getOrDefault(false) } ||
            (System.getenv("PATH") ?: "").split(':').any { dir -> runCatching { File(dir, "su").exists() }.getOrDefault(false) }
        _state.value = _state.value.copy(binaryFound = found)
        log.i(TAG, "su binary ${if (found) "found" else "not found"}")
    }

    /** Requests root (shows the Magisk/KernelSU prompt). */
    suspend fun requestAccess(): Boolean {
        val r = Shell.runLocal("su", "-c", "id", timeoutMs = 12_000)
        val ok = r.ok && r.stdout.contains("uid=0")
        _state.value = State(binaryFound = _state.value.binaryFound || r.exitCode != -1, granted = ok)
        if (ok) log.i(TAG, "root granted: ${r.stdout.trim()}") else log.w(TAG, "root unavailable: ${r.combined.ifBlank { "exit ${r.exitCode}" }}")
        return ok
    }

    fun newProcess(): Process = ProcessBuilder("su").start()

    suspend fun exec(command: String, timeoutMs: Long = 6000): ShellResult =
        withContext(Dispatchers.IO) {
            try {
                Shell.collect(ProcessBuilder("su", "-c", command).start(), timeoutMs)
            } catch (e: Exception) {
                ShellResult(-1, "", e.message ?: "su failed")
            }
        }

    companion object {
        const val TAG = "Root"
        private val SU_PATHS = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
            "/debug_ramdisk/su", "/data/adb/ksu/bin/su", "/data/adb/magisk",
        )
    }
}
