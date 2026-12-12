package com.ringlight.studio.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.Program
import com.ringlight.studio.hardware.BackendType
import com.ringlight.studio.ui.components.BadgeState
import com.ringlight.studio.ui.components.LabeledSlider
import com.ringlight.studio.ui.components.Pressable
import com.ringlight.studio.ui.components.RingPreview
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.components.StatusBadge
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay

private data class Fav(val key: String, val title: String, val subtitle: String, val colors: List<Int>, val icon: ImageVector, val program: Program)

@Composable
fun HomeScreen(vm: MainViewModel, contentPadding: PaddingValues, onColorLab: () -> Unit, onVibe: () -> Unit, onCode: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val frame by vm.preview.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val suppressed by vm.suppressed.collectAsStateWithLifecycle()
    val timerEnd by vm.timerEndsAt.collectAsStateWithLifecycle()
    val moods by vm.moods.collectAsStateWithLifecycle()
    val pinned by vm.pinnedScripts.collectAsStateWithLifecycle()

    val favs = remember(settings.favoriteEffects, moods, pinned) {
        EffectId.entries.filter { it.name in settings.favoriteEffects }.map {
            Fav("e:${it.name}", it.title, it.subtitle, it.palette, it.icon(), Program.Effect(it, it.defaults()))
        } + moods.filter { it.favorite }.map {
            Fav("m:${it.id}", it.name, "${it.steps.size}-step mood", it.steps.map { k -> k.color }.ifEmpty { listOf(0xFF333333.toInt()) }, Icons.Rounded.Palette, it.toProgram())
        } + pinned.map {
            Fav("s:${it.id}", it.name, "${it.language.label} script", listOf(0xFF00E5FF.toInt(), 0xFF7A00FF.toInt()), Icons.Rounded.Code, it.toProgram())
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("RingLight", style = MaterialTheme.typography.headlineMedium)
                    Text("Redmi Turbo 4 Pro · rear halo", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                }
                PowerButton(on = current != null) { vm.togglePower() }
            }
        }

        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Neon.Surface).border(1.dp, Neon.Outline, RoundedCornerShape(32.dp)).padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RingPreview(frame, Modifier.width(132.dp))
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
                        AnimatedContent(
                            targetState = current?.displayName ?: "Lights off",
                            transitionSpec = {
                                (slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn()) togetherWith
                                    (slideOutVertically { -it / 2 } + fadeOut())
                            },
                            label = "now",
                        ) { name ->
                            Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        StatusBadge(
                            if (status.hardware) BadgeState.OK else BadgeState.INFO,
                            if (status.type == BackendType.SIMULATION) "Simulation" else status.type.label,
                        )
                        if (suppressed) StatusBadge(BadgeState.WARN, "Paused · screen on")
                        AnimatedVisibility(timerEnd != null && current != null, enter = fadeIn() + scaleIn(), exit = fadeOut()) {
                            TimerPill(timerEnd ?: 0L)
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("Color Lab", Icons.Rounded.Palette, listOf(0xFFFF2E88.toInt(), 0xFFFFD600.toInt(), 0xFF00E5FF.toInt()), Modifier.weight(1f), onColorLab)
                QuickAction("Audio Vibe", Icons.Rounded.GraphicEq, listOf(0xFF7A00FF.toInt(), 0xFFFF0055.toInt()), Modifier.weight(1f), onVibe)
                QuickAction("Code Lab", Icons.Rounded.Code, listOf(0xFF00E5FF.toInt(), 0xFF00FF87.toInt()), Modifier.weight(1f), onCode)
            }
        }

        item {
            SectionCard(title = "Master") {
                LabeledSlider("Brightness", settings.brightness, vm::setBrightness, 0.05f..1f, "${(settings.brightness * 100).toInt()}%", icon = Icons.Rounded.BrightnessMedium)
                LabeledSlider("Speed", settings.speed, vm::setSpeed, 0.25f..3f, "×${"%.2f".format(settings.speed)}", accent = Neon.Magenta, icon = Icons.Rounded.Speed)
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, null, tint = Neon.Amber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Favorites", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (favs.isEmpty()) {
            item { Text("Star modes, moods or pin scripts to see them here.", color = Neon.TextDim) }
        }
        items(favs.chunked(2), key = { row -> row.joinToString { it.key } }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { f ->
                    FavCard(f, isActive = current?.displayName == f.program.displayName && current != null, Modifier.weight(1f)) {
                        if (current?.displayName == f.program.displayName) vm.stop() else vm.play(f.program)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PowerButton(on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Neon.Cyan else Neon.Surface3, spring(stiffness = Spring.StiffnessLow), label = "pwr")
    val fg by animateColorAsState(if (on) Color.Black else Color.White, label = "pwrfg")
    Pressable(onClick = onClick) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PowerSettingsNew, "Power", tint = fg, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun TimerPill(end: Long) {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) { while (true) { now.longValue = System.currentTimeMillis(); delay(1000) } }
    val left = ((end - now.longValue) / 1000).coerceAtLeast(0)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Neon.Surface3).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Timer, null, tint = Neon.Amber, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.labelMedium, color = Neon.Amber)
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, colors: List<Int>, modifier: Modifier, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "qa")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Reverse), label = "qa")
    Pressable(modifier, onClick) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(paletteBrush(colors, phase)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, tint = Color.White)
            Text(label, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FavCard(f: Fav, isActive: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "fav")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "fav")
    val border by animateColorAsState(if (isActive) Color.White else Color.Transparent, label = "favb")
    Pressable(modifier, onClick) {
        Column(
            Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(22.dp))
                .background(paletteBrush(f.colors, if (isActive) phase else 0.2f))
                .border(2.dp, border, RoundedCornerShape(22.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(f.icon, null, tint = Color.White)
            Column {
                Text(f.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.subtitle, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
    }
}
