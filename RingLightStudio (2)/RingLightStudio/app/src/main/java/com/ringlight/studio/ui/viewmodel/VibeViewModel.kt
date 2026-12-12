package com.ringlight.studio.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringlight.studio.audio.AudioAnalyzer
import com.ringlight.studio.audio.AudioFilePlayer
import com.ringlight.studio.audio.MediaWatcher
import com.ringlight.studio.audio.SystemAudioCapture
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.VibeConfig
import com.ringlight.studio.core.VibeSource
import com.ringlight.studio.core.VibeStyle
import com.ringlight.studio.data.AppSettings
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.service.VibeCaptureService
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class VibeViewModel(
    private val player: AudioFilePlayer,
    private val analyzer: AudioAnalyzer,
    private val capture: SystemAudioCapture,
    private val media: MediaWatcher,
    private val engine: LightPatternEngine,
    private val settingsRepo: SettingsRepository,
    private val context: Context,
) : ViewModel() {
    val playerState = player.state
    val levels = analyzer.levels
    val captureState = capture.state
    val nowPlaying = media.now
    val current = engine.current
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    init {
        // Keep analyzer response in sync with sliders.
        viewModelScope.launch {
            settingsRepo.settings.distinctUntilChangedBy { it.vibeConfig }.collect {
                analyzer.sensitivity = it.vibeConfig.sensitivity
                analyzer.smoothing = it.vibeConfig.smoothing
            }
        }
    }

    // ------------------------------------------------ file mode
    fun pickFile(uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        stopSystemIfRunning()
        player.load(uri, autoPlay = true)
        startFileVibe()
    }

    fun startFileVibe() = engine.play(Program.AudioVibe(VibeSource.FILE, settings.value.vibeStyle))
    fun togglePlay() {
        player.toggle()
        val cur = engine.current.value
        if (!(cur is Program.AudioVibe && cur.source == VibeSource.FILE)) startFileVibe()
    }
    fun seek(ms: Long) = player.seek(ms)

    // ------------------------------------------------ system mode
    fun startSystemProjection(resultCode: Int, data: Intent) {
        player.pause()
        VibeCaptureService.startProjection(context, resultCode, data)
    }

    fun startSystemVisualizer() {
        player.pause()
        VibeCaptureService.startVisualizer(context)
    }

    fun stopVibe() = engine.stop()
    private fun stopSystemIfRunning() {
        val cur = engine.current.value
        if (cur is Program.AudioVibe && cur.source == VibeSource.SYSTEM) engine.stop()
    }

    fun hasNotificationAccess() = media.hasAccess()
    fun startMediaWatcher() = media.start()

    // ------------------------------------------------ settings
    fun setStyle(s: VibeStyle) {
        update { it.copy(vibeStyle = s) }
        val cur = engine.current.value
        if (cur is Program.AudioVibe) engine.play(cur.copy(style = s))
    }

    fun setConfig(t: (VibeConfig) -> VibeConfig) = update { it.copy(vibeConfig = t(it.vibeConfig)) }
    fun update(t: (AppSettings) -> AppSettings) { viewModelScope.launch { settingsRepo.update(t) } }

    override fun onCleared() {
        // Player is a process singleton; keep playing if the user navigates away.
        super.onCleared()
    }
}
