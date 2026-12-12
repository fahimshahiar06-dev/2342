package com.ringlight.studio.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ringlight.studio.core.AppJson
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.VibeConfig
import com.ringlight.studio.core.VibeStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class BackendPreference(val label: String) {
    AUTO("Auto"), SHIZUKU("Shizuku"), ROOT("Root sysfs"), CUSTOM("Custom command"), SIMULATION("Simulation only")
}

enum class ShellHost { SHIZUKU, ROOT }

enum class CaptureMode(val label: String) {
    PLAYBACK_CAPTURE("Playback capture (recommended)"),
    VISUALIZER("Visualizer fallback"),
}

data class AppSettings(
    val brightness: Float = 0.85f,
    val speed: Float = 1f,
    val autoOffMinutes: Int = 30,          // 0 = always on
    val batteryCutoff: Int = 15,           // 0 = disabled
    val screenOffOnly: Boolean = false,
    val backend: BackendPreference = BackendPreference.AUTO,
    val lightsService: String = "lights",
    val lightIdTop: Int = -1,
    val lightIdBottom: Int = -1,
    val sysfsTop: String = "",
    val sysfsBottom: String = "",
    val customCommand: String = "",
    val customShell: ShellHost = ShellHost.SHIZUKU,
    val maxWriteHz: Int = 40,
    val autostartConfirmed: Boolean = false,
    val backLightConfirmed: Boolean = false,
    val notificationFlash: Boolean = false,
    val notificationColor: Int = 0xFF00E5FF.toInt(),
    val favoriteEffects: Set<String> = setOf("POLICE_DOUBLE", "CYBERPUNK", "AURORA"),
    val swatches: List<Int> = DEFAULT_SWATCHES,
    val lastProgram: Program? = null,
    // Sound effects
    val sfxEnabled: Boolean = true,
    val sfxVolume: Float = 0.6f,
    val uiSounds: Boolean = true,
    val sfxMutedModes: Set<String> = emptySet(),
    // Audio vibe
    val vibeStyle: VibeStyle = VibeStyle.BEAT_DROP,
    val vibeConfig: VibeConfig = VibeConfig(),
    val captureMode: CaptureMode = CaptureMode.PLAYBACK_CAPTURE,
    val autoPauseNoMedia: Boolean = true,
) {
    companion object {
        val DEFAULT_SWATCHES = listOf(
            0xFFFF0033.toInt(), 0xFFFF7A00.toInt(), 0xFFFFD600.toInt(), 0xFF00FF87.toInt(),
            0xFF00E5FF.toInt(), 0xFF2962FF.toInt(), 0xFF8E24FF.toInt(), 0xFFFF2E88.toInt(),
        )
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ringlight_settings")

class SettingsRepository(context: Context, scope: CoroutineScope) {
    private val store = context.applicationContext.dataStore

    private object K {
        val brightness = floatPreferencesKey("brightness")
        val speed = floatPreferencesKey("speed")
        val autoOff = intPreferencesKey("auto_off")
        val battery = intPreferencesKey("battery_cutoff")
        val screenOff = booleanPreferencesKey("screen_off_only")
        val backend = stringPreferencesKey("backend")
        val lightsService = stringPreferencesKey("lights_service")
        val lightTop = intPreferencesKey("light_top")
        val lightBottom = intPreferencesKey("light_bottom")
        val sysfsTop = stringPreferencesKey("sysfs_top")
        val sysfsBottom = stringPreferencesKey("sysfs_bottom")
        val customCmd = stringPreferencesKey("custom_cmd")
        val customShell = stringPreferencesKey("custom_shell")
        val maxHz = intPreferencesKey("max_hz")
        val autostart = booleanPreferencesKey("autostart_ok")
        val backlight = booleanPreferencesKey("backlight_ok")
        val notifFlash = booleanPreferencesKey("notif_flash")
        val notifColor = intPreferencesKey("notif_color")
        val favorites = stringSetPreferencesKey("fav_effects")
        val swatches = stringPreferencesKey("swatches")
        val lastProgram = stringPreferencesKey("last_program")
        val sfxEnabled = booleanPreferencesKey("sfx_enabled")
        val sfxVolume = floatPreferencesKey("sfx_volume")
        val uiSounds = booleanPreferencesKey("ui_sounds")
        val sfxMuted = stringSetPreferencesKey("sfx_muted")
        val vibeStyle = stringPreferencesKey("vibe_style")
        val vibeConfig = stringPreferencesKey("vibe_config")
        val captureMode = stringPreferencesKey("capture_mode")
        val autoPause = booleanPreferencesKey("auto_pause_media")
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            brightness = p[K.brightness] ?: d.brightness,
            speed = p[K.speed] ?: d.speed,
            autoOffMinutes = p[K.autoOff] ?: d.autoOffMinutes,
            batteryCutoff = p[K.battery] ?: d.batteryCutoff,
            screenOffOnly = p[K.screenOff] ?: d.screenOffOnly,
            backend = p[K.backend]?.let { runCatching { BackendPreference.valueOf(it) }.getOrNull() } ?: d.backend,
            lightsService = p[K.lightsService] ?: d.lightsService,
            lightIdTop = p[K.lightTop] ?: d.lightIdTop,
            lightIdBottom = p[K.lightBottom] ?: d.lightIdBottom,
            sysfsTop = p[K.sysfsTop] ?: d.sysfsTop,
            sysfsBottom = p[K.sysfsBottom] ?: d.sysfsBottom,
            customCommand = p[K.customCmd] ?: d.customCommand,
            customShell = p[K.customShell]?.let { runCatching { ShellHost.valueOf(it) }.getOrNull() } ?: d.customShell,
            maxWriteHz = p[K.maxHz] ?: d.maxWriteHz,
            autostartConfirmed = p[K.autostart] ?: d.autostartConfirmed,
            backLightConfirmed = p[K.backlight] ?: d.backLightConfirmed,
            notificationFlash = p[K.notifFlash] ?: d.notificationFlash,
            notificationColor = p[K.notifColor] ?: d.notificationColor,
            favoriteEffects = p[K.favorites] ?: d.favoriteEffects,
            swatches = p[K.swatches]?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.isNotEmpty() } ?: d.swatches,
            lastProgram = p[K.lastProgram]?.let { runCatching { AppJson.decodeFromString(Program.serializer(), it) }.getOrNull() },
            sfxEnabled = p[K.sfxEnabled] ?: d.sfxEnabled,
            sfxVolume = p[K.sfxVolume] ?: d.sfxVolume,
            uiSounds = p[K.uiSounds] ?: d.uiSounds,
            sfxMutedModes = p[K.sfxMuted] ?: d.sfxMutedModes,
            vibeStyle = p[K.vibeStyle]?.let { runCatching { VibeStyle.valueOf(it) }.getOrNull() } ?: d.vibeStyle,
            vibeConfig = p[K.vibeConfig]?.let { runCatching { AppJson.decodeFromString(VibeConfig.serializer(), it) }.getOrNull() } ?: d.vibeConfig,
            captureMode = p[K.captureMode]?.let { runCatching { CaptureMode.valueOf(it) }.getOrNull() } ?: d.captureMode,
            autoPauseNoMedia = p[K.autoPause] ?: d.autoPauseNoMedia,
        )
    }

    val settings: StateFlow<AppSettings> = store.data.map(::read).stateIn(scope, SharingStarted.Eagerly, AppSettings())

    suspend fun current(): AppSettings = read(store.data.first())

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { p ->
            val s = transform(read(p))
            p[K.brightness] = s.brightness
            p[K.speed] = s.speed
            p[K.autoOff] = s.autoOffMinutes
            p[K.battery] = s.batteryCutoff
            p[K.screenOff] = s.screenOffOnly
            p[K.backend] = s.backend.name
            p[K.lightsService] = s.lightsService
            p[K.lightTop] = s.lightIdTop
            p[K.lightBottom] = s.lightIdBottom
            p[K.sysfsTop] = s.sysfsTop
            p[K.sysfsBottom] = s.sysfsBottom
            p[K.customCmd] = s.customCommand
            p[K.customShell] = s.customShell.name
            p[K.maxHz] = s.maxWriteHz
            p[K.autostart] = s.autostartConfirmed
            p[K.backlight] = s.backLightConfirmed
            p[K.notifFlash] = s.notificationFlash
            p[K.notifColor] = s.notificationColor
            p[K.favorites] = s.favoriteEffects
            p[K.swatches] = s.swatches.joinToString(",")
            val lp = s.lastProgram
            if (lp != null) p[K.lastProgram] = AppJson.encodeToString(Program.serializer(), lp) else p.remove(K.lastProgram)
            p[K.sfxEnabled] = s.sfxEnabled
            p[K.sfxVolume] = s.sfxVolume
            p[K.uiSounds] = s.uiSounds
            p[K.sfxMuted] = s.sfxMutedModes
            p[K.vibeStyle] = s.vibeStyle.name
            p[K.vibeConfig] = AppJson.encodeToString(VibeConfig.serializer(), s.vibeConfig)
            p[K.captureMode] = s.captureMode.name
            p[K.autoPause] = s.autoPauseNoMedia
        }
    }
}
