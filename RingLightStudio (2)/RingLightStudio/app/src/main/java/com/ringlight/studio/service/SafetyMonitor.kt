package com.ringlight.studio.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.hardware.LedHardwareController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Auto-off timer, battery cut-off and screen-off-only gating. Lives for the whole process. */
class SafetyMonitor(
    private val context: Context,
    private val engine: LightPatternEngine,
    private val controller: LedHardwareController,
    private val settings: SettingsRepository,
    private val log: DiagnosticsLog,
    private val scope: CoroutineScope,
) {
    private val _timerEndsAt = MutableStateFlow<Long?>(null)
    val timerEndsAt: StateFlow<Long?> = _timerEndsAt.asStateFlow()

    private val _battery = MutableStateFlow(100 to false)   // level, charging
    val battery: StateFlow<Pair<Int, Boolean>> = _battery.asStateFlow()

    private val screenOn = MutableStateFlow(true)

    fun start() {
        val pm = context.getSystemService(PowerManager::class.java)
        screenOn.value = pm.isInteractive
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_SCREEN_ON -> screenOn.value = true
                    Intent.ACTION_SCREEN_OFF -> screenOn.value = false
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                        if (level >= 0) _battery.value = (level * 100 / scale.coerceAtLeast(1)) to charging
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        // Screen-off-only gate
        scope.launch {
            combine(screenOn, settings.settings.map { it.screenOffOnly }.distinctUntilChanged()) { on, only -> on && only }
                .collect { controller.setSuppressed(it) }
        }
        // Auto-off timer restarts whenever a new program starts or the setting changes.
        scope.launch {
            combine(engine.current.map { it != null }.distinctUntilChanged(), settings.settings.map { it.autoOffMinutes }.distinctUntilChanged()) { running, mins ->
                running to mins
            }.collect { (running, mins) ->
                _timerEndsAt.value = if (running && mins > 0) System.currentTimeMillis() + mins * 60_000L else null
            }
        }
        scope.launch {
            while (true) {
                delay(1000)
                val end = _timerEndsAt.value
                if (end != null && System.currentTimeMillis() >= end && engine.current.value != null) {
                    log.i(TAG, "auto-off timer elapsed")
                    engine.stop()
                }
                val (level, charging) = _battery.value
                val cutoff = settings.settings.value.batteryCutoff
                if (cutoff > 0 && !charging && level <= cutoff && engine.current.value != null) {
                    log.w(TAG, "battery $level% ≤ cutoff $cutoff% – stopping")
                    engine.stop()
                }
            }
        }
    }

    companion object { const val TAG = "Safety" }
}
