package com.ringlight.studio.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.audio.SystemAudioCapture
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.VibeSource
import com.ringlight.studio.core.VibeStyle
import com.ringlight.studio.data.CaptureMode
import com.ringlight.studio.ui.components.BadgeState
import com.ringlight.studio.ui.components.ColorDot
import com.ringlight.studio.ui.components.CompactColorPicker
import com.ringlight.studio.ui.components.LabeledSlider
import com.ringlight.studio.ui.components.RingPreview
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.components.StatusBadge
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.MainViewModel
import com.ringlight.studio.ui.viewmodel.VibeViewModel

private fun fmt(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

@Composable
fun VibeScreen(vm: VibeViewModel, main: MainViewModel, contentPadding: PaddingValues, onStartSystem: () -> Unit) {
    val player by vm.playerState.collectAsStateWithLifecycle()
    val levels by vm.levels.collectAsStateWithLifecycle()
    val cap by vm.captureState.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val frame by main.preview.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var band by remember { mutableIntStateOf(0) }
    var dragPos by remember { mutableStateOf<Float?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::pickFile) }
    val vibe = current as? Program.AudioVibe
    val cfg = settings.vibeConfig
    LaunchedEffect(Unit) { vm.startMediaWatcher() }

    Column(
        Modifier.verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Audio Vibe", style = MaterialTheme.typography.headlineMedium)
                Text("Ring reacts to music in real time", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
            }
            RingPreview(frame, Modifier.width(56.dp))
        }

        TabRow(tab, containerColor = Color.Transparent) {
            Tab(tab == 0, { tab = 0 }, text = { Text("My audio file") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Any app (TikTok…)") })
        }

        if (tab == 0) {
            SectionCard(title = "Mini player") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AudioFile, null, tint = Neon.Cyan)
                    Spacer(Modifier.width(8.dp))
                    Text(player.title ?: "No file selected (MP3, WAV, FLAC, M4A, OGG)", Modifier.weight(1f), maxLines = 2)
                }
                if (player.loading) Text("Loading…", color = Neon.TextDim)
                player.error?.let { Text(it, color = Neon.Red) }
                Visualizer(levels.bars)
                val dur = player.durationMs.coerceAtLeast(1)
                Slider(
                    value = dragPos ?: (player.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                    onValueChange = { dragPos = it },
                    onValueChangeFinished = { dragPos?.let { vm.seek((it * dur).toLong()) }; dragPos = null },
                    enabled = player.uri != null,
                    colors = SliderDefaults.colors(thumbColor = Neon.Cyan, activeTrackColor = Neon.Cyan),
                )
                Row {
                    Text(fmt(player.positionMs), color = Neon.TextDim, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.weight(1f))
                    Text(fmt(player.durationMs), color = Neon.TextDim, style = MaterialTheme.typography.labelMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { picker.launch(arrayOf("audio/*", "application/ogg")) }) { Text("Choose audio") }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = vm::togglePlay, enabled = player.uri != null) {
                        Icon(if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Neon.Cyan)
                    }
                    IconButton(onClick = { vm.stopVibe(); if (player.playing) vm.togglePlay() }) { Icon(Icons.Rounded.Stop, "Stop ring") }
                }
            }
        } else {
            SectionCard(title = "System audio capture") {
                Text("Plays from TikTok, Instagram, YouTube, Spotify… Apps that block capture (some DRM video) stay silent – use Visualizer mode for those.", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptureMode.entries.forEach { m ->
                        FilterChip(settings.captureMode == m, { vm.update { it.copy(captureMode = m) } }, { Text(if (m == CaptureMode.PLAYBACK_CAPTURE) "Playback capture" else "Visualizer") })
                    }
                }
                val active = vibe?.source == VibeSource.SYSTEM
                Button(
                    onClick = { if (active) vm.stopVibe() else onStartSystem() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (active) Neon.Magenta else Neon.Cyan),
                ) { Text(if (active) "Stop Any-App Vibe" else "Start Any-App Vibe") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge(if (cap.active) BadgeState.OK else BadgeState.INFO, if (cap.active) "Capturing (${cap.mode.name.lowercase()})" else "Idle")
                    StatusBadge(if (now.available) BadgeState.OK else BadgeState.WARN, if (now.available) "Media access" else "No notification access")
                }
                cap.error?.let { Text(it, color = Neon.Red, style = MaterialTheme.typography.bodySmall) }
                if (now.available) {
                    Text(
                        if (now.playing) "♪ ${now.appLabel ?: "?"}${now.title?.let { " — $it" } ?: ""}${now.artist?.let { " · $it" } ?: ""}" else "Nothing playing right now",
                        color = if (now.playing) Neon.Lime else Neon.TextDim,
                    )
                } else {
                    FilledTonalButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Enable notification access for track badge") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-pause when nothing plays", Modifier.weight(1f))
                    Switch(settings.autoPauseNoMedia, { v -> vm.update { it.copy(autoPauseNoMedia = v) } })
                }
                Visualizer(levels.bars)
            }
        }

        SectionCard(title = "Vibe style") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VibeStyle.entries) { s -> FilterChip(settings.vibeStyle == s, { vm.setStyle(s) }, { Text(s.label) }) }
            }
            Text(settings.vibeStyle.description, color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
        }

        SectionCard(title = "Response") {
            LabeledSlider("Beat sensitivity", cfg.sensitivity, { v -> vm.setConfig { it.copy(sensitivity = v) } }, 0f..1f, "${(cfg.sensitivity * 100).toInt()}%", Neon.Magenta)
            LabeledSlider("Smoothing / decay", cfg.smoothing, { v -> vm.setConfig { it.copy(smoothing = v) } }, 0f..1f, "${(cfg.smoothing * 100).toInt()}%", Neon.Violet)
            Meter("Bass", levels.bass, Color(cfg.bassColor)); Meter("Mid", levels.mid, Color(cfg.midColor)); Meter("Treble", levels.treble, Color(cfg.trebleColor))
        }

        SectionCard(title = "Spectrum colors") {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Bass" to cfg.bassColor, "Mid" to cfg.midColor, "Treble" to cfg.trebleColor).forEachIndexed { i, (n, c) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { ColorDot(c, 44, band == i) { band = i }; Text(n, style = MaterialTheme.typography.labelSmall) }
                }
            }
            val sel = when (band) { 0 -> cfg.bassColor; 1 -> cfg.midColor; else -> cfg.trebleColor }
            CompactColorPicker(sel, { c -> vm.setConfig { when (band) { 0 -> it.copy(bassColor = c); 1 -> it.copy(midColor = c); else -> it.copy(trebleColor = c) } } }, settings.swatches, main::addSwatch)
        }
    }
}

@Composable
private fun Meter(label: String, v: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium, color = Neon.TextDim)
        Canvas(Modifier.weight(1f).height(8.dp)) {
            drawRoundRect(Neon.Surface3, size = size, cornerRadius = CornerRadius(8f))
            drawRoundRect(color, size = Size(size.width * v.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(8f))
        }
    }
}

@Composable
private fun Visualizer(bars: FloatArray) {
    Canvas(Modifier.fillMaxWidth().height(84.dp)) {
        val n = bars.size.coerceAtLeast(1)
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val h = (bars.getOrElse(i) { 0f } * size.height).coerceAtLeast(3.dp.toPx())
            val x = i * (w + gap)
            drawRoundRect(
                Brush.verticalGradient(listOf(Neon.Magenta, Neon.Cyan), startY = size.height - h, endY = size.height),
                Offset(x, size.height - h), Size(w, h), CornerRadius(w / 2),
            )
        }
    }
}
