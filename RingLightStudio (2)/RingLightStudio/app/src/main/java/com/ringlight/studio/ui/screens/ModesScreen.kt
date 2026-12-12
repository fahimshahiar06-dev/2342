package com.ringlight.studio.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.core.EffectCategory
import com.ringlight.studio.core.EffectId
import com.ringlight.studio.core.EffectParam
import com.ringlight.studio.core.EffectParams
import com.ringlight.studio.core.Mood
import com.ringlight.studio.core.Program
import com.ringlight.studio.ui.components.LabeledSlider
import com.ringlight.studio.ui.components.Pressable
import com.ringlight.studio.ui.components.RingPreview
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.MainViewModel

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ModesScreen(vm: MainViewModel, contentPadding: PaddingValues) {
    var filter by rememberSaveable { mutableStateOf<EffectCategory?>(null) }
    var openName by rememberSaveable { mutableStateOf<String?>(null) }
    val open = openName?.let { n -> EffectId.entries.firstOrNull { it.name == n } }
    val gridState = rememberLazyGridState()
    BackHandler(enabled = open != null) { openName = null }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = open,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "modes",
        ) { target ->
            if (target == null) {
                ModeGrid(vm, contentPadding, filter, { filter = it }, gridState, this@SharedTransitionLayout, this@AnimatedContent) {
                    openName = it.name
                    vm.playEffect(it)
                }
            } else {
                ModeDetail(vm, target, contentPadding, this@SharedTransitionLayout, this@AnimatedContent) { openName = null }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ModeGrid(
    vm: MainViewModel,
    contentPadding: PaddingValues,
    filter: EffectCategory?,
    onFilter: (EffectCategory?) -> Unit,
    state: androidx.compose.foundation.lazy.grid.LazyGridState,
    shared: SharedTransitionScope,
    avs: AnimatedVisibilityScope,
    onOpen: (EffectId) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val moods by vm.moods.collectAsStateWithLifecycle()
    val effects = EffectId.entries.filter { filter == null || it.category == filter }
    val showMoods = filter == null || filter == EffectCategory.CUSTOM

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Modes & Themes", style = MaterialTheme.typography.headlineMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(filter == null, { onFilter(null) }, { Text("All") }) }
                    items(EffectCategory.entries) { c -> FilterChip(filter == c, { onFilter(if (filter == c) null else c) }, { Text(c.label) }) }
                }
            }
        }
        items(effects, key = { it.name }) { e ->
            val active = (current as? Program.Effect)?.id == e
            with(shared) {
                EffectCard(
                    title = e.title, subtitle = e.subtitle, colors = e.palette, active = active,
                    favorite = e.name in settings.favoriteEffects,
                    onFavorite = { vm.toggleFavorite(e) },
                    modifier = Modifier.sharedBounds(rememberSharedContentState("card-${e.name}"), avs),
                    icon = { Icon(e.icon(), null, tint = Color.White) },
                ) { onOpen(e) }
            }
        }
        if (showMoods && moods.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) { Text("Custom moods", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(moods, key = { "mood-${it.id}" }) { m: Mood ->
                val active = (current as? Program.Mood)?.moodId == m.id
                EffectCard(
                    title = m.name, subtitle = "${m.steps.size} steps · ${if (m.loop) "loop" else "once"}",
                    colors = m.steps.map { it.color }.ifEmpty { listOf(0xFF333333.toInt()) }, active = active,
                    favorite = m.favorite, onFavorite = null,
                    icon = { Icon(Icons.Rounded.Palette, null, tint = Color.White) },
                ) { if (active) vm.stop() else vm.play(m.toProgram()) }
            }
        }
    }
}

@Composable
private fun EffectCard(
    title: String,
    subtitle: String,
    colors: List<Int>,
    active: Boolean,
    favorite: Boolean,
    onFavorite: (() -> Unit)?,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val t = rememberInfiniteTransition(label = "card")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (active) 2600 else 9000, easing = LinearEasing), RepeatMode.Reverse), label = "card")
    Pressable(modifier, onClick) {
        Box(
            Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(24.dp))
                .background(paletteBrush(colors, phase))
                .background(Color.Black.copy(alpha = if (active) 0.05f else 0.35f))
                .border(if (active) 2.dp else 0.dp, if (active) Color.White else Color.Transparent, RoundedCornerShape(24.dp))
                .padding(14.dp)
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    icon()
                    Spacer(Modifier.weight(1f))
                    if (onFavorite != null) {
                        IconButton(onClick = onFavorite) {
                            Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favorite", tint = if (favorite) Neon.Amber else Color.White)
                        }
                    } else if (favorite) Icon(Icons.Rounded.Star, null, tint = Neon.Amber)
                }
                Column {
                    Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(subtitle, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ModeDetail(
    vm: MainViewModel,
    e: EffectId,
    contentPadding: PaddingValues,
    shared: SharedTransitionScope,
    avs: AnimatedVisibilityScope,
    onBack: () -> Unit,
) {
    val current by vm.current.collectAsStateWithLifecycle()
    val frame by vm.preview.collectAsStateWithLifecycle()
    val cur = current as? Program.Effect
    val running = cur?.id == e
    val p = if (running) cur!!.params else vm.paramsFor(e)
    val t = rememberInfiniteTransition(label = "hdr")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Reverse), label = "hdr")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        with(shared) {
            Box(
                Modifier.sharedBounds(rememberSharedContentState("card-${e.name}"), avs)
                    .fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(paletteBrush(e.palette, phase))
                    .background(Color.Black.copy(alpha = 0.45f)).padding(16.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                        Column(Modifier.weight(1f)) {
                            Text(e.title, color = Color.White, style = MaterialTheme.typography.titleLarge)
                            Text(e.category.label, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { vm.toggleFavorite(e) }) {
                            Icon(if (e.name in vm.settings.value.favoriteEffects) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favorite", tint = Neon.Amber)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        RingPreview(frame, Modifier.width(150.dp).padding(vertical = 8.dp))
                    }
                    Text(e.subtitle, color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
        Button(
            onClick = { if (running) vm.stop() else vm.play(Program.Effect(e, p)) },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (running) Neon.Magenta else Neon.Cyan),
        ) {
            Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(if (running) "Stop" else "Start", fontWeight = FontWeight.Bold)
        }
        SectionCard(title = "Parameters") {
            ParamSliders(e, p) { np -> if (running) vm.tune(np) else vm.play(Program.Effect(e, np)) }
            if (e.params.isEmpty()) Text("No tunable parameters.", color = Neon.TextDim)
        }
    }
}

@Composable
private fun ParamSliders(e: EffectId, p: EffectParams, onChange: (EffectParams) -> Unit) {
    for (param in e.params) {
        when (param) {
            EffectParam.SPEED -> LabeledSlider(param.label, p.speed, { onChange(p.copy(speed = it)) }, 0.25f..3f, "×${"%.2f".format(p.speed)}")
            EffectParam.FLASH_MS -> LabeledSlider("Flash speed", p.flashMs.toFloat(), { onChange(p.copy(flashMs = it.toInt())) }, 20f..400f, "${p.flashMs} ms", accent = Neon.Magenta)
            EffectParam.GAP_MS -> LabeledSlider(param.label, p.gapMs.toFloat(), { onChange(p.copy(gapMs = it.toInt())) }, 0f..1500f, "${p.gapMs} ms", accent = Neon.Violet)
            EffectParam.HZ -> LabeledSlider(param.label, p.hz, { onChange(p.copy(hz = it)) }, 1f..25f, "${"%.1f".format(p.hz)} Hz", accent = Neon.Amber)
            EffectParam.DUTY -> LabeledSlider(param.label, p.duty, { onChange(p.copy(duty = it)) }, 0.05f..0.95f, "${(p.duty * 100).toInt()}%", accent = Neon.Lime)
            EffectParam.INTENSITY -> LabeledSlider(param.label, p.intensity, { onChange(p.copy(intensity = it)) }, 0f..1f, "${(p.intensity * 100).toInt()}%", accent = Neon.Red)
        }
    }
}
