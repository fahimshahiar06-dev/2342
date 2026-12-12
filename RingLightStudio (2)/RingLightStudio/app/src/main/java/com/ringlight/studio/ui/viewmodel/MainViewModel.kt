package com.ringlight.studio.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringlight.studio.audio.Sfx
import com.ringlight.studio.audio.SoundFxManager
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.EffectParams
import com.ringlight.studio.core.Mood
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.SavedScript
import com.ringlight.studio.data.AppSettings
import com.ringlight.studio.data.MoodRepository
import com.ringlight.studio.data.ScriptRepository
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.hardware.LedHardwareController
import com.ringlight.studio.service.SafetyMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Cross-screen hand-off (Color Lab → Visual Studio / Code Lab). */
object Handoff {
    val colorForStudio = MutableStateFlow<Int?>(null)
    val codeInsert = MutableStateFlow<String?>(null)
}

class MainViewModel(
    private val engine: LightPatternEngine,
    controller: LedHardwareController,
    private val settingsRepo: SettingsRepository,
    moodRepo: MoodRepository,
    private val scriptRepo: ScriptRepository,
    safety: SafetyMonitor,
    private val sfx: SoundFxManager,
    @Suppress("unused") private val unused: com.ringlight.studio.hardware.DiagnosticsLog,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val current: StateFlow<Program?> = engine.current
    val preview = controller.preview
    val status = controller.status
    val suppressed = controller.suppressed
    val timerEndsAt = safety.timerEndsAt
    val battery = safety.battery

    val moods: StateFlow<List<Mood>> = moodRepo.moods.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val scripts: StateFlow<List<SavedScript>> = scriptRepo.scripts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pinnedScripts: StateFlow<List<SavedScript>> = scriptRepo.scripts.map { l -> l.filter { it.pinned } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun play(p: Program) { sfx.ui(Sfx.UI_TOGGLE); engine.play(p) }
    fun playEffect(id: EffectId) = play(Program.Effect(id, paramsFor(id)))
    fun stop() { sfx.ui(Sfx.UI_TOGGLE); engine.stop() }
    fun togglePower() { sfx.ui(Sfx.UI_TOGGLE); engine.toggle(Program.Effect(EffectId.CYBERPUNK, EffectId.CYBERPUNK.defaults())) }
    fun tune(params: EffectParams) = engine.tune(params)
    fun liveColor(c: Int) = engine.liveColor(c)
    fun testColor(c: Int) = engine.test(c)
    fun uiTap() = sfx.ui(Sfx.UI_TAP)

    /** Last-used params for an effect if it's the current one, else its defaults. */
    fun paramsFor(id: EffectId): EffectParams {
        val cur = engine.current.value as? Program.Effect
        if (cur?.id == id) return cur.params
        val last = settings.value.lastProgram as? Program.Effect
        return if (last?.id == id) last.params else id.defaults()
    }

    fun playScriptById(id: Long) = viewModelScope.launch { scriptRepo.get(id)?.let { play(it.toProgram()) } }

    fun setBrightness(v: Float) = update { it.copy(brightness = v) }
    fun setSpeed(v: Float) = update { it.copy(speed = v) }
    fun toggleFavorite(id: EffectId) = update {
        val f = it.favoriteEffects
        it.copy(favoriteEffects = if (id.name in f) f - id.name else f + id.name)
    }
    fun addSwatch(c: Int) = update { if (c in it.swatches) it else it.copy(swatches = it.swatches + c) }
    fun removeSwatch(c: Int) = update { it.copy(swatches = it.swatches - c) }
    fun update(t: (AppSettings) -> AppSettings) { viewModelScope.launch { settingsRepo.update(t) } }
}
