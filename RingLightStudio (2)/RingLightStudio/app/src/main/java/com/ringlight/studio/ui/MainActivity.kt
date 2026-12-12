package com.ringlight.studio.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.ringlight.studio.data.CaptureMode
import com.ringlight.studio.ui.screens.CodeLabScreen
import com.ringlight.studio.ui.screens.ColorLabScreen
import com.ringlight.studio.ui.screens.HomeScreen
import com.ringlight.studio.ui.screens.ModesScreen
import com.ringlight.studio.ui.screens.StudioScreen
import com.ringlight.studio.ui.screens.SystemScreen
import com.ringlight.studio.ui.screens.VibeScreen
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.theme.RingLightTheme
import com.ringlight.studio.ui.viewmodel.CodeLabViewModel
import com.ringlight.studio.ui.viewmodel.MainViewModel
import com.ringlight.studio.ui.viewmodel.StudioViewModel
import com.ringlight.studio.ui.viewmodel.SystemViewModel
import com.ringlight.studio.ui.viewmodel.VibeViewModel
import org.koin.androidx.compose.koinViewModel

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    MODES("Modes", Icons.Rounded.AutoAwesome),
    STUDIO("Studio", Icons.Rounded.Palette),
    CODE("Code", Icons.Rounded.Code),
    VIBE("Vibe", Icons.Rounded.GraphicEq),
    SYSTEM("System", Icons.Rounded.Settings),
}

class MainActivity : ComponentActivity() {
    private val pendingIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Ask for the 120 Hz mode on the Redmi Turbo 4 Pro panel.
        window.attributes = window.attributes.also { it.preferredRefreshRate = 120f }
        pendingIntent.value = intent
        setContent { RingLightTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntent.value = intent
    }

    @Composable
    private fun App() {
        val main: MainViewModel = koinViewModel()
        val studio: StudioViewModel = koinViewModel()
        val code: CodeLabViewModel = koinViewModel()
        val system: SystemViewModel = koinViewModel()
        val vibe: VibeViewModel = koinViewModel()

        var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
        var colorLab by rememberSaveable { mutableStateOf(false) }

        val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // --- Any-App Vibe: permission -> MediaProjection consent -> service
        val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val data = r.data
            if (r.resultCode == Activity.RESULT_OK && data != null) vibe.startSystemProjection(r.resultCode, data)
        }
        var wantMode by remember { mutableStateOf(CaptureMode.PLAYBACK_CAPTURE) }
        fun launchCapture(mode: CaptureMode) {
            if (mode == CaptureMode.PLAYBACK_CAPTURE) {
                projection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
            } else vibe.startSystemVisualizer()
        }
        val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) launchCapture(wantMode) }
        fun startSystemVibe() {
            wantMode = vibe.settings.value.captureMode
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) launchCapture(wantMode)
            else micPerm.launch(Manifest.permission.RECORD_AUDIO)
        }

        // --- External intents (tile / launcher shortcut)
        val intentNow = pendingIntent.value
        LaunchedEffect(intentNow) {
            when (intentNow?.action) {
                ACTION_RUN_SCRIPT -> main.playScriptById(intentNow.getLongExtra(EXTRA_SCRIPT_ID, -1))
                ACTION_START_SYSTEM_VIBE -> { tab = Tab.VIBE; startSystemVibe() }
            }
            if (intentNow?.action != null && intentNow.action != Intent.ACTION_MAIN) pendingIntent.value = null
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Black,
            bottomBar = {
                if (!colorLab) NavigationBar(containerColor = Neon.Surface) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { if (tab != t) { main.uiTap(); tab = t } },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = Neon.Surface3, selectedIconColor = Neon.Cyan, selectedTextColor = Neon.Cyan),
                        )
                    }
                }
            },
        ) { pad ->
            AnimatedContent(
                targetState = if (colorLab) null else tab,
                transitionSpec = { (fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(120)) },
                label = "tabs",
            ) { target ->
                if (target == null) {
                    ColorLabScreen(main, pad, onBack = { colorLab = false },
                        onToStudio = { colorLab = false; tab = Tab.STUDIO }, onToCode = { colorLab = false; tab = Tab.CODE })
                } else when (target) {
                    Tab.HOME -> HomeScreen(main, pad, onColorLab = { colorLab = true }, onVibe = { tab = Tab.VIBE }, onCode = { tab = Tab.CODE })
                    Tab.MODES -> ModesScreen(main, pad)
                    Tab.STUDIO -> StudioScreen(studio, main, pad, onColorLab = { colorLab = true })
                    Tab.CODE -> CodeLabScreen(code, main, pad)
                    Tab.VIBE -> VibeScreen(vibe, main, pad, onStartSystem = ::startSystemVibe)
                    Tab.SYSTEM -> SystemScreen(system, main, pad)
                }
            }
        }
    }

    companion object {
        const val ACTION_RUN_SCRIPT = "com.ringlight.studio.RUN_SCRIPT"
        const val ACTION_START_SYSTEM_VIBE = "com.ringlight.studio.START_SYSTEM_VIBE"
        const val EXTRA_SCRIPT_ID = "script_id"
    }
}
