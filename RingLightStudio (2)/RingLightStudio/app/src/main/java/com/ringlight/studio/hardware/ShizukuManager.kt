package com.ringlight.studio.hardware

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

class ShizukuManager(private val context: Context, private val log: DiagnosticsLog) {

    data class State(
        val installed: Boolean = false,
        val running: Boolean = false,
        val granted: Boolean = false,
        val version: Int = -1,
        val uid: Int = -1,
    ) {
        val ready: Boolean get() = running && granted
        val label: String
            get() = when {
                ready -> "Running & authorized (uid $uid, API v$version)"
                running -> "Running – permission not granted"
                installed -> "Installed but not running"
                else -> "Not installed"
            }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        log.i(TAG, "binder received")
        refresh()
    }
    private val binderDead = Shizuku.OnBinderDeadListener {
        log.w(TAG, "binder died")
        refresh()
    }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == REQUEST_CODE) {
            log.i(TAG, "permission result: ${if (result == PackageManager.PERMISSION_GRANTED) "granted" else "denied"}")
            refresh()
        }
    }

    fun init() {
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        refresh()
    }

    fun refresh() {
        val installed = try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        var granted = false
        var version = -1
        var uid = -1
        if (running) {
            runCatching {
                version = Shizuku.getVersion()
                uid = Shizuku.getUid()
                granted = !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.onFailure { log.e(TAG, "state query failed", it) }
        }
        _state.value = State(installed, running, granted, version, uid)
    }

    fun requestPermission() {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            log.w(TAG, "cannot request permission: Shizuku is not running")
            return
        }
        if (Shizuku.shouldShowRequestPermissionRationale()) {
            log.w(TAG, "permission was denied permanently – grant it inside the Shizuku app")
        }
        Shizuku.requestPermission(REQUEST_CODE)
    }

    /**
     * Shizuku 13 made newProcess() private; it still exists and is the standard way to get a
     * remote shell (uid 2000 when started with ADB/wireless debugging, uid 0 when started with root).
     */
    fun newProcess(cmd: Array<String>): Process {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(null, cmd, null, null) as Process
    }

    suspend fun exec(command: String, timeoutMs: Long = 6000): ShellResult {
        if (!_state.value.ready) return ShellResult(-1, "", "Shizuku not ready")
        return try {
            Shell.collect(newProcess(arrayOf("sh", "-c", command)), timeoutMs)
        } catch (e: Throwable) {
            log.e(TAG, "exec failed: $command", e)
            ShellResult(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }

    fun launchIntent() = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)

    companion object {
        const val TAG = "Shizuku"
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 4711
    }
}
