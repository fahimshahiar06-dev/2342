package com.ringlight.studio.di

import com.ringlight.studio.audio.AudioAnalyzer
import com.ringlight.studio.audio.AudioFilePlayer
import com.ringlight.studio.audio.MediaWatcher
import com.ringlight.studio.audio.SfxScheduler
import com.ringlight.studio.audio.SoundFxManager
import com.ringlight.studio.audio.SystemAudioCapture
import com.ringlight.studio.data.AppDatabase
import com.ringlight.studio.data.MoodRepository
import com.ringlight.studio.data.ScriptRepository
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.hardware.LedHardwareController
import com.ringlight.studio.hardware.RootManager
import com.ringlight.studio.hardware.ShizukuManager
import com.ringlight.studio.script.ScriptRunner
import com.ringlight.studio.service.SafetyMonitor
import com.ringlight.studio.ui.viewmodel.CodeLabViewModel
import com.ringlight.studio.ui.viewmodel.MainViewModel
import com.ringlight.studio.ui.viewmodel.StudioViewModel
import com.ringlight.studio.ui.viewmodel.SystemViewModel
import com.ringlight.studio.ui.viewmodel.VibeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { DiagnosticsLog() }
    single { SettingsRepository(androidContext(), get()) }
    single { AppDatabase.build(androidContext()) }
    single { MoodRepository(get<AppDatabase>().moods()) }
    single { ScriptRepository(get<AppDatabase>().scripts()) }

    single { ShizukuManager(androidContext(), get()) }
    single { RootManager(get()) }
    single { LedHardwareController(get(), get(), get(), get(), get()) }

    single { AudioAnalyzer() }
    single { AudioFilePlayer(androidContext(), get(), get()) }
    single { SystemAudioCapture(androidContext(), get(), get()) }
    single { MediaWatcher(androidContext(), get()) }
    single { SoundFxManager(androidContext(), get(), get(), get()) }
    single { SfxScheduler(get()) }

    single { ScriptRunner(androidContext(), get(), get()) }
    single { LightPatternEngine(get(), get(), get(), get(), get(), get(), get(), get()) }
    single { SafetyMonitor(androidContext(), get(), get(), get(), get(), get()) }

    viewModel { MainViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { StudioViewModel(androidContext(), get(), get(), get()) }
    viewModel { CodeLabViewModel(androidContext(), get(), get(), get()) }
    viewModel { SystemViewModel(androidContext(), get(), get(), get(), get(), get(), get()) }
    viewModel { VibeViewModel(get(), get(), get(), get(), get(), get(), get()) }
}
