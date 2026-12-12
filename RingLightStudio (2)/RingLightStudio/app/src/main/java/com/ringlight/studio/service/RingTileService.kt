package com.ringlight.studio.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.VibeSource
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** HyperOS Control Center tile: toggles the last active mode / mood / script / vibe. */
class RingTileService : TileService() {
    private val engine: LightPatternEngine by inject()
    private val settings: SettingsRepository by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onStartListening() {
        job?.cancel()
        job = scope.launch {
            engine.current.collect { p ->
                val t = qsTile ?: return@collect
                t.state = if (p != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                t.subtitle = p?.displayName ?: settings.settings.value.lastProgram?.displayName ?: "Off"
                t.updateTile()
            }
        }
    }

    override fun onStopListening() { job?.cancel() }

    override fun onClick() {
        if (engine.current.value != null) { engine.stop(); return }
        val last = settings.settings.value.lastProgram ?: Program.Effect(EffectId.CYBERPUNK, EffectId.CYBERPUNK.defaults())
        if (last is Program.AudioVibe && last.source == VibeSource.SYSTEM) {
            // System capture needs a fresh user consent dialog → open the app straight into it.
            val i = Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_START_SYSTEM_VIBE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(i)
            }
            return
        }
        engine.play(last)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
