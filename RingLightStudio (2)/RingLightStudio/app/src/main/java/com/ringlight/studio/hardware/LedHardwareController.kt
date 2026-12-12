package com.ringlight.studio.hardware

import com.ringlight.studio.core.RingFrame
import com.ringlight.studio.data.AppSettings
import com.ringlight.studio.data.BackendPreference
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.data.ShellHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single funnel for every LED frame (effects, moods, Python scripts, tests). It always updates
 * the on-screen preview, and forwards to whichever hardware backend is currently active.
 */
class LedHardwareController(
    private val settings: SettingsRepository,
    private val shizuku: ShizukuManager,
    private val root: RootManager,
    private val log: DiagnosticsLog,
    private val scope: CoroutineScope,
) {
    data class Status(
        val type: BackendType = BackendType.SIMULATION,
        val hardware: Boolean = false,
        val detail: String = "Starting…",
    )

    private data class Config(
        val pref: BackendPreference,
        val service: String,
        val top: Int,
        val bottom: Int,
        val sysTop: String,
        val sysBottom: String,
        val cmd: String,
        val host: ShellHost,
        val shizukuReady: Boolean,
        val rootGranted: Boolean,
        val nonce: Int,
    )

    private val _preview = MutableStateFlow(RingFrame.OFF)
    /** Brightness-scaled frame, for the Canvas preview. */
    val preview: StateFlow<RingFrame> = _preview.asStateFlow()

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _lights = MutableStateFlow<List<LightInfo>>(emptyList())
    val lights: StateFlow<List<LightInfo>> = _lights.asStateFlow()

    private val _suppressed = MutableStateFlow(false)
    val suppressed: StateFlow<Boolean> = _suppressed.asStateFlow()

    private val output = MutableStateFlow(RingFrame.OFF)
    private val reconnect = MutableStateFlow(0)
    private val mutex = Mutex()

    @Volatile private var raw = RingFrame.OFF
    @Volatile private var brightness = 1f
    @Volatile private var minIntervalMs = 25L
    @Volatile private var backend: LedBackend = SimulationBackend
    @Volatile private var backendVersion = 0

    fun start() {
        scope.launch {
            settings.settings.collect { s ->
                val changed = s.brightness != brightness
                brightness = s.brightness.coerceIn(0.02f, 1f)
                minIntervalMs = (1000L / s.maxWriteHz.coerceIn(5, 120)).coerceAtLeast(8)
                if (changed) submit(raw)
            }
        }
        scope.launch {
            combine(
                settings.settings,
                shizuku.state.map { it.ready }.distinctUntilChanged(),
                root.state.map { it.granted == true }.distinctUntilChanged(),
                reconnect,
            ) { s: AppSettings, sz: Boolean, rt: Boolean, n: Int ->
                Config(s.backend, s.lightsService, s.lightIdTop, s.lightIdBottom, s.sysfsTop, s.sysfsBottom,
                    s.customCommand, s.customShell, sz, rt, n)
            }.distinctUntilChanged().collectLatest { cfg -> reconfigure(cfg) }
        }
        scope.launch(Dispatchers.IO) {
            var last: RingFrame? = null
            var version = -1
            var lastAt = 0L
            while (isActive) {
                val f = output.value
                if (version != backendVersion) { last = null; version = backendVersion }
                val now = SystemClock.elapsedRealtime()
                val refresh = backend.refreshMs
                val due = f != last || (refresh > 0 && !f.isOff && now - lastAt >= refresh)
                if (due) {
                    val ok = mutex.withLock { backend.write(f) }
                    if (ok) { last = f; lastAt = now }
                }
                delay(minIntervalMs)
            }
        }
    }

    /** Thread-safe; may be called from the engine, the Python thread or the UI. */
    fun submit(frame: RingFrame) {
        raw = frame
        val scaled = frame.scaled(brightness)
        _preview.value = scaled
        output.value = if (_suppressed.value) RingFrame.OFF else scaled
    }

    fun setSuppressed(value: Boolean) {
        if (_suppressed.value == value) return
        _suppressed.value = value
        log.i(TAG, if (value) "output suppressed (screen-off-only mode, screen is on)" else "output resumed")
        output.value = if (value) RingFrame.OFF else raw.scaled(brightness)
    }

    fun reconnect() { reconnect.value = reconnect.value + 1 }

    private suspend fun reconfigure(cfg: Config) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { backend.write(RingFrame.OFF) }
            runCatching { backend.release() }
            backend = SimulationBackend
        }
        val (next, status) = build(cfg)
        mutex.withLock {
            backend = next
            backendVersion++
        }
        _status.value = status
        log.i(TAG, "backend → ${status.type.label}: ${status.detail}")
    }

    private suspend fun build(cfg: Config): Pair<LedBackend, Status> {
        val wantShizuku = cfg.pref == BackendPreference.AUTO || cfg.pref == BackendPreference.SHIZUKU
        val wantRoot = cfg.pref == BackendPreference.AUTO || cfg.pref == BackendPreference.ROOT
        val wantCustom = cfg.pref == BackendPreference.AUTO || cfg.pref == BackendPreference.CUSTOM

        if (cfg.pref == BackendPreference.SIMULATION) {
            return SimulationBackend to Status(BackendType.SIMULATION, false, "Simulation mode forced in settings")
        }

        if (wantCustom && cfg.cmd.isNotBlank()) {
            val hostOk = if (cfg.host == ShellHost.SHIZUKU) cfg.shizukuReady else cfg.rootGranted
            if (hostOk) {
                val shell = PersistentShell("CustomCmd", log) {
                    if (cfg.host == ShellHost.SHIZUKU) shizuku.newProcess(arrayOf("sh")) else root.newProcess()
                }
                return CustomCommandBackend(shell, cfg.cmd) to
                    Status(BackendType.CUSTOM_COMMAND, true, "Custom command via ${cfg.host.name.lowercase()}")
            } else if (cfg.pref == BackendPreference.CUSTOM) {
                return SimulationBackend to Status(BackendType.SIMULATION, false, "Custom command needs ${cfg.host.name.lowercase()} access")
            }
        }

        var shizukuNote = "Shizuku not ready"
        if (wantShizuku && cfg.shizukuReady) {
            val m = MiuiShizukuBackend(log)
            try {
                m.connect()
                return m to Status(BackendType.MIUI_SHIZUKU, true, "Xiaomi camera ring via Shizuku (both rings share one colour)")
            } catch (e: Throwable) {
                m.release()
                shizukuNote = "miui.lights failed: ${e.message}"
                log.e(TAG, "miui.lights via Shizuku failed", e)
            }
            val b = ShizukuLightsBackend(cfg.service, log)
            try {
                val lights = b.connect()
                _lights.value = lights
                if (lights.isEmpty()) {
                    b.release()
                    shizukuNote = "Service '${cfg.service}' exposes no lights"
                } else {
                    val ids = lights.map { it.id }.toSet()
                    val preferred = lights.sortedByDescending { it.rgb }
                    b.topId = if (cfg.top in ids) cfg.top else preferred[0].id
                    b.bottomId = if (cfg.bottom in ids) cfg.bottom else (preferred.getOrNull(1)?.id ?: b.topId)
                    return b to Status(BackendType.SHIZUKU_LIGHTS, true,
                        "Top → light #${b.topId}, bottom → light #${b.bottomId} (${lights.size} available)")
                }
            } catch (e: Throwable) {
                runCatching { b.release() }
                shizukuNote = "LightsManager failed: ${e.javaClass.simpleName}: ${e.message}"
                log.e(TAG, "Shizuku lights backend failed", e)
            }
            if (cfg.pref == BackendPreference.SHIZUKU) {
                return SimulationBackend to Status(BackendType.SIMULATION, false, shizukuNote)
            }
        } else if (cfg.pref == BackendPreference.SHIZUKU) {
            return SimulationBackend to Status(BackendType.SIMULATION, false, "Shizuku not running or not authorized")
        }

        if (wantRoot && cfg.rootGranted && cfg.sysTop.isBlank() && cfg.sysBottom.isBlank()) {
            val shell = PersistentShell("MiuiRoot", log) { root.newProcess() }
            return MiuiRootBackend(shell) to Status(BackendType.MIUI_ROOT, true, "Xiaomi camera ring via root")
        }
        if (wantRoot && cfg.rootGranted) {
            val top = SysfsBackend.parseSpec(cfg.sysTop)
            val bottom = SysfsBackend.parseSpec(cfg.sysBottom)
            if (top.isNotEmpty() || bottom.isNotEmpty()) {
                val nodes = (top + bottom).distinct()
                val max = HashMap<String, Int>()
                for (n in nodes) {
                    val r = root.exec("cat ${SysfsBackend.BASE}/$n/max_brightness", 3000)
                    r.stdout.trim().toIntOrNull()?.let { max[n] = it }
                }
                val shell = PersistentShell("RootSysfs", log) { root.newProcess() }
                return SysfsBackend(shell, top.ifEmpty { bottom }, bottom.ifEmpty { top }, max) to
                    Status(BackendType.ROOT_SYSFS, true, "Nodes: ${nodes.joinToString()}")
            } else if (cfg.pref == BackendPreference.ROOT) {
                return SimulationBackend to Status(BackendType.SIMULATION, false, "Root granted – configure LED nodes in System")
            }
        } else if (cfg.pref == BackendPreference.ROOT) {
            return SimulationBackend to Status(BackendType.SIMULATION, false, "Root not granted")
        }

        return SimulationBackend to Status(BackendType.SIMULATION, false, "No hardware path available – $shizukuNote")
    }

    companion object { const val TAG = "Controller" }
}
