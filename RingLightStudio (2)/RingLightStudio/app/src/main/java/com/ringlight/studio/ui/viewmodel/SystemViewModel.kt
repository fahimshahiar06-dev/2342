package com.ringlight.studio.ui.viewmodel

import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringlight.studio.data.AppSettings
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.hardware.LedHardwareController
import com.ringlight.studio.hardware.RootManager
import com.ringlight.studio.hardware.ShizukuManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SystemViewModel(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val root: RootManager,
    private val controller: LedHardwareController,
    private val settingsRepo: SettingsRepository,
    private val log: DiagnosticsLog,
    private val engine: LightPatternEngine,
) : ViewModel() {
    val shizukuState = shizuku.state
    val rootState = root.state
    val status = controller.status
    val lights = controller.lights
    val logs = log.entries
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    data class Perms(val notificationAccess: Boolean = false, val batteryUnrestricted: Boolean = false, val postNotifications: Boolean = true)

    private val _perms = MutableStateFlow(Perms())
    val perms: StateFlow<Perms> = _perms.asStateFlow()

    private val _discovery = MutableStateFlow("")
    val discovery: StateFlow<String> = _discovery.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun refresh() {
        shizuku.refresh()
        val pm = context.getSystemService(PowerManager::class.java)
        _perms.value = Perms(
            notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName),
            postNotifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        )
    }

    fun requestShizuku() = shizuku.requestPermission()
    fun shizukuLaunch() = shizuku.launchIntent()
    fun checkRoot() = viewModelScope.launch { root.requestAccess() }
    fun reconnect() = controller.reconnect()
    fun test(color: Int) {
        log.i("Test", "test color ${com.ringlight.studio.core.ColorMath.toHex(color)} via ${status.value.type.label}")
        engine.test(color)
    }
    fun off() = engine.stop()
    fun clearLogs() = log.clear()
    fun logText() = log.asText()
    fun update(t: (AppSettings) -> AppSettings) { viewModelScope.launch { settingsRepo.update(t) } }

    /** Looks for the vendor lights interface: services, LED class nodes, lights HAL. */
    fun discover() = viewModelScope.launch {
        _busy.value = true
        val sb = StringBuilder()
        val viaShizuku = shizuku.state.value.ready
        val viaRoot = root.state.value.granted == true
        if (!viaShizuku && !viaRoot) {
            _discovery.value = "Start Shizuku (or grant root) first – discovery needs a privileged shell."
            _busy.value = false
            return@launch
        }
        suspend fun run(cmd: String) = if (viaShizuku) shizuku.exec(cmd) else root.exec(cmd)
        sb.appendLine("$ service list | grep -i light")
        sb.appendLine(run("service list | grep -i -E 'light|led'").combined.ifBlank { "(none)" })
        sb.appendLine()
        sb.appendLine("$ ls /sys/class/leds")
        sb.appendLine(run("ls /sys/class/leds").combined.ifBlank { "(none / not readable)" })
        sb.appendLine()
        sb.appendLine("$ multicolor nodes")
        sb.appendLine(run("for d in /sys/class/leds/*; do [ -e \$d/multi_intensity ] && echo \"\${d##*/}: \$(cat \$d/multi_index 2>/dev/null)\"; done").combined.ifBlank { "(none)" })
        sb.appendLine()
        sb.appendLine("$ lights HAL")
        sb.appendLine(run("dumpsys lights 2>/dev/null | head -60").combined.ifBlank { "(dumpsys lights empty)" })
        sb.appendLine()
        sb.appendLine("$ getprop | grep -i light")
        sb.appendLine(run("getprop | grep -i -E 'light|led' | head -30").combined.ifBlank { "(none)" })
        _discovery.value = sb.toString()
        log.i("Discovery", "scan finished (${sb.length} chars)")
        _busy.value = false
    }
}
