package com.ringlight.studio

import android.app.Application
import android.content.Intent
import com.ringlight.studio.audio.MediaWatcher
import com.ringlight.studio.audio.SoundFxManager
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.VibeSource
import com.ringlight.studio.di.appModule
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.hardware.LedHardwareController
import com.ringlight.studio.hardware.RootManager
import com.ringlight.studio.hardware.ShizukuManager
import com.ringlight.studio.service.LightService
import com.ringlight.studio.service.SafetyMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.lsposed.hiddenapibypass.HiddenApiBypass

class RingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // ILightsManager is a hidden framework interface; allow reflection on it.
        runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }

        startKoin {
            androidContext(this@RingApp)
            modules(appModule)
        }

        val log: DiagnosticsLog = get()
        log.i("App", "RingLight Studio ${BuildConfig.VERSION_NAME} on ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (SDK ${android.os.Build.VERSION.SDK_INT})")

        get<ShizukuManager>().init()
        get<LedHardwareController>().start()
        get<LightPatternEngine>().start()
        get<SafetyMonitor>().start()
        get<SoundFxManager>()                       // pre-synthesise & load SFX
        get<MediaWatcher>().start()

        val scope: CoroutineScope = get()
        scope.launch { get<RootManager>().detectBinary() }

        // Keep a foreground service alive while any program (except Any-App Vibe, which has its own) runs.
        scope.launch {
            get<LightPatternEngine>().current
                .map { p -> p != null && !(p is Program.AudioVibe && p.source == VibeSource.SYSTEM) }
                .distinctUntilChanged()
                .collect { needed ->
                    if (needed) {
                        try {
                            startForegroundService(Intent(this@RingApp, LightService::class.java))
                        } catch (e: Exception) {
                            // e.g. ForegroundServiceStartNotAllowedException when started from the background.
                            log.w("App", "foreground service not started: ${e.javaClass.simpleName}")
                        }
                    }
                }
        }
    }
}
