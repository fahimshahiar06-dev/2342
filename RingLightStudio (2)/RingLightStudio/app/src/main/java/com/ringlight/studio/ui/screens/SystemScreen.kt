package com.ringlight.studio.ui.screens

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.data.BackendPreference
import com.ringlight.studio.data.ShellHost
import com.ringlight.studio.hardware.BackendType
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.ui.components.BadgeState
import com.ringlight.studio.ui.components.LabeledSlider
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.components.StatusBadge
import com.ringlight.studio.ui.theme.Mono
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.MainViewModel
import com.ringlight.studio.ui.viewmodel.SystemViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemScreen(vm: SystemViewModel, main: MainViewModel, contentPadding: PaddingValues) {
    val ctx = LocalContext.current
    val sz by vm.shizukuState.collectAsStateWithLifecycle()
    val rt by vm.rootState.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val lights by vm.lights.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    val discovery by vm.discovery.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var showLogs by remember { mutableStateOf(false) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        owner.lifecycle.addObserver(o); vm.refresh()
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    fun open(i: Intent) { runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    fun appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    Column(
        Modifier.verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("System", style = MaterialTheme.typography.headlineMedium)

        SectionCard(title = "Setup checklist") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Shizuku", Modifier.weight(1f)); StatusBadge(if (sz.ready) BadgeState.OK else if (sz.running) BadgeState.WARN else BadgeState.BAD, sz.label)
            }
            Row {
                if (!sz.running) TextButton(onClick = { vm.shizukuLaunch()?.let { open(it) } }) { Text("Open Shizuku") }
                if (sz.running && !sz.granted) TextButton(onClick = vm::requestShizuku) { Text("Grant access") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Root", Modifier.weight(1f)); StatusBadge(if (rt.granted == true) BadgeState.OK else if (rt.binaryFound) BadgeState.WARN else BadgeState.INFO, rt.label)
            }
            TextButton(onClick = vm::checkRoot) { Text("Check root") }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Notification access", Modifier.weight(1f)); StatusBadge(if (perms.notificationAccess) BadgeState.OK else BadgeState.WARN, if (perms.notificationAccess) "Granted" else "Missing")
            }
            TextButton(onClick = { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Open notification access") }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Battery: No restrictions", Modifier.weight(1f)); StatusBadge(if (perms.batteryUnrestricted) BadgeState.OK else BadgeState.WARN, if (perms.batteryUnrestricted) "Unrestricted" else "Restricted")
            }
            TextButton(onClick = { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }) { Text("Allow background use") }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("HyperOS Autostart", Modifier.weight(1f)); Switch(s.autostartConfirmed, { v -> vm.update { it.copy(autostartConfirmed = v) } })
            }
            TextButton(onClick = {
                open(Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")))
                    .also { /* falls back below if the activity is missing */ }
            }) { Text("Open Autostart settings") }
            TextButton(onClick = { open(appDetails()) }) { Text("App info (fallback)") }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Back light effects enabled")
                    Text("Settings → Additional settings → Back light effects", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                Switch(s.backLightConfirmed, { v -> vm.update { it.copy(backLightConfirmed = v) } })
            }
            TextButton(onClick = { open(Intent(Settings.ACTION_SETTINGS)) }) { Text("Open Settings") }
        }

        SectionCard(title = "Hardware · ${status.type.label}") {
            StatusBadge(if (status.hardware) BadgeState.OK else BadgeState.INFO, status.detail)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BackendPreference.entries.forEach { p -> FilterChip(s.backend == p, { vm.update { it.copy(backend = p) } }, { Text(p.label) }) }
            }
            Text("Test ring LED", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Red" to 0xFFFF0000, "Green" to 0xFF00FF00, "Blue" to 0xFF0000FF, "White" to 0xFFFFFFFF).forEach { (n, c) ->
                    FilledTonalButton(onClick = { vm.test(c.toInt()) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(n) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = vm::reconnect) { Text("Reconnect") }
                FilledTonalButton(onClick = vm::off) { Text("All off") }
            }
            if (lights.isNotEmpty()) {
                Text("Lights found (pick the rear ring ids)", color = Neon.TextDim)
                lights.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        FilterChip(s.lightIdTop == l.id, { vm.update { it.copy(lightIdTop = l.id) } }, { Text("Top") })
                        Spacer8()
                        FilterChip(s.lightIdBottom == l.id, { vm.update { it.copy(lightIdBottom = l.id) } }, { Text("Bottom") })
                    }
                }
            }
        }

        SectionCard(title = "Advanced drivers") {
            Text("The Xiaomi ring isn't documented publicly. Run discovery (needs Shizuku or root), then fill in a path that works on your build.", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
            Button(onClick = vm::discover, enabled = !busy) { Text(if (busy) "Scanning…" else "Discover lights") }
            if (discovery.isNotBlank()) Text(discovery, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(s.lightsService, { v -> vm.update { it.copy(lightsService = v.trim()) } }, label = { Text("Lights service name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(s.sysfsTop, { v -> vm.update { it.copy(sysfsTop = v) } }, label = { Text("Root: top LED node(s) e.g. rgb_ring or red,green,blue") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(s.sysfsBottom, { v -> vm.update { it.copy(sysfsBottom = v) } }, label = { Text("Root: bottom LED node(s)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(s.customCommand, { v -> vm.update { it.copy(customCommand = v) } }, label = { Text("Custom shell cmd: {r} {g} {b} {hex} / {br} {bg} {bb} {bhex}") }, modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontFamily = Mono))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShellHost.entries.forEach { h -> FilterChip(s.customShell == h, { vm.update { it.copy(customShell = h) } }, { Text("Run via ${h.name.lowercase()}") }) }
            }
            LabeledSlider("Max write rate", s.maxWriteHz.toFloat(), { v -> vm.update { it.copy(maxWriteHz = v.toInt()) } }, 5f..120f, "${s.maxWriteHz} Hz", hapticSteps = 12)
        }

        SectionCard(title = "Sound effects") {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Mode sound effects", Modifier.weight(1f)); Switch(s.sfxEnabled, { v -> vm.update { it.copy(sfxEnabled = v) } }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("UI feedback sounds", Modifier.weight(1f)); Switch(s.uiSounds, { v -> vm.update { it.copy(uiSounds = v) } }) }
            LabeledSlider("SFX volume", s.sfxVolume, { v -> vm.update { it.copy(sfxVolume = v) } }, 0f..1f, "${(s.sfxVolume * 100).toInt()}%", Neon.Lime)
            Text("Mute per mode", color = Neon.TextDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EffectId.entries.forEach { e ->
                    FilterChip(e.name in s.sfxMutedModes, { vm.update { st -> st.copy(sfxMutedModes = if (e.name in st.sfxMutedModes) st.sfxMutedModes - e.name else st.sfxMutedModes + e.name) } }, { Text(e.title) })
                }
            }
        }

        SectionCard(title = "Safety") {
            Text("Auto-off timer", color = Neon.TextDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 h", 0 to "Always on").forEach { (m, l) ->
                    FilterChip(s.autoOffMinutes == m, { vm.update { it.copy(autoOffMinutes = m) } }, { Text(l) })
                }
            }
            LabeledSlider("Battery cut-off", s.batteryCutoff.toFloat(), { v -> vm.update { it.copy(batteryCutoff = v.toInt()) } }, 0f..50f, if (s.batteryCutoff == 0) "Off" else "${s.batteryCutoff}%", Neon.Amber, 10)
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Screen-off only", Modifier.weight(1f)); Switch(s.screenOffOnly, { v -> vm.update { it.copy(screenOffOnly = v) } }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Blink on notifications (idle only)", Modifier.weight(1f)); Switch(s.notificationFlash, { v -> vm.update { it.copy(notificationFlash = v) } }) }
        }

        SectionCard(title = "Quick Settings tile") {
            Text("Swipe down the Control Center → edit tiles → drag “Ring Light” in. Tap it to toggle your last mode, mood, script or vibe. Any-App Vibe opens the app for Android's capture consent.", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
        }

        SectionCard(title = "Command log", trailing = {
            TextButton(onClick = { showLogs = !showLogs }) { Text(if (showLogs) "Hide" else "Show") }
            TextButton(onClick = vm::clearLogs) { Text("Clear") }
        }) {
            if (showLogs) {
                Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black).verticalScroll(rememberScrollState()).padding(8.dp)) {
                    logs.takeLast(120).forEach { e ->
                        Text("${e.level.name.first()} [${e.tag}] ${e.message}", fontFamily = Mono, style = MaterialTheme.typography.bodySmall,
                            color = when (e.level) { DiagnosticsLog.Level.ERROR -> Neon.Red; DiagnosticsLog.Level.WARN -> Neon.Amber; else -> Color(0xFFC8C8D8) })
                    }
                }
            }
        }
    }
}

@Composable private fun Spacer8() = androidx.compose.foundation.layout.Spacer(Modifier.padding(2.dp))
