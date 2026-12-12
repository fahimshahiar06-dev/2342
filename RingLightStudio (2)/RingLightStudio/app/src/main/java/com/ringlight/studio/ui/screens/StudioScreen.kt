package com.ringlight.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.Transition
import com.ringlight.studio.ui.components.ColorDot
import com.ringlight.studio.ui.components.CompactColorPicker
import com.ringlight.studio.ui.components.LabeledSlider
import com.ringlight.studio.ui.components.RingPreview
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.MainViewModel
import com.ringlight.studio.ui.viewmodel.StudioViewModel

@Composable
fun StudioScreen(vm: StudioViewModel, main: MainViewModel, contentPadding: PaddingValues, onColorLab: () -> Unit) {
    val d by vm.draft.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val current by main.current.collectAsStateWithLifecycle()
    val frame by main.preview.collectAsStateWithLifecycle()
    val settings by main.settings.collectAsStateWithLifecycle()
    val running = current is Program.Mood && (current as Program.Mood).name == d.name
    val step = d.steps.getOrNull(d.selected)

    val exportOne = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { u -> vm.exportTo(u, false) } }
    val exportAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { u -> vm.exportTo(u, true) } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importFrom) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RingPreview(frame, Modifier.width(84.dp))
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(d.name, vm::rename, label = { Text("Mood name") }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
        item {
            SectionCard(title = "Keyframe timeline · ${d.steps.size}/8", trailing = {
                IconButton(onClick = vm::addStep, enabled = d.steps.size < StudioViewModel.MAX_STEPS) { Icon(Icons.Rounded.Add, "Add step") }
            }) {
                // proportional timeline bar
                Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(Neon.Black)) {
                    d.steps.forEachIndexed { i, k ->
                        Box(
                            Modifier.weight(k.holdMs.toFloat().coerceAtLeast(1f)).height(44.dp)
                                .background(Color(k.color))
                                .border(if (i == d.selected) 2.dp else 0.dp, Color.White, RoundedCornerShape(4.dp))
                                .clickable { vm.select(i) }
                                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                        )
                        if (k.gapMs > 0) Box(Modifier.weight(k.gapMs.toFloat()).height(44.dp).background(Neon.Black))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    d.steps.forEachIndexed { i, k -> ColorDot(k.color, 30, i == d.selected) { vm.select(i) } }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { vm.moveStep(-1) }) { Icon(Icons.Rounded.ChevronLeft, "Move left") }
                    IconButton(onClick = { vm.moveStep(1) }) { Icon(Icons.Rounded.ChevronRight, "Move right") }
                    IconButton(onClick = vm::removeStep, enabled = d.steps.size > 1) { Icon(Icons.Rounded.Delete, "Delete step") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Loop / continuous", modifier = Modifier.weight(1f))
                    Switch(d.loop, vm::setLoop)
                }
            }
        }
        if (step != null) {
            item {
                SectionCard(title = "Step ${d.selected + 1}", trailing = {
                    FilledTonalButton(onClick = onColorLab) { Text("Color Lab") }
                }) {
                    CompactColorPicker(step.color, { c -> vm.updateStep { it.copy(color = c) } }, settings.swatches, main::addSwatch)
                    LabeledSlider("Hold", step.holdMs.toFloat(), { v -> vm.updateStep { it.copy(holdMs = v.toInt()) } }, 50f..5000f, "${step.holdMs} ms", accent = Neon.Magenta)
                    LabeledSlider("Dark gap", step.gapMs.toFloat(), { v -> vm.updateStep { it.copy(gapMs = v.toInt()) } }, 0f..2000f, "${step.gapMs} ms", accent = Neon.Violet)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        Transition.entries.forEachIndexed { i, t ->
                            SegmentedButton(
                                selected = step.transition == t,
                                onClick = { vm.updateStep { it.copy(transition = t) } },
                                shape = SegmentedButtonDefaults.itemShape(i, Transition.entries.size),
                            ) { Text(t.label, maxLines = 1) }
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (running) main.stop() else vm.preview() },
                    modifier = Modifier.weight(1f).height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (running) Neon.Magenta else Neon.Cyan),
                ) {
                    Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp)); Text(if (running) "Stop" else "Preview", fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(onClick = vm::save, modifier = Modifier.height(52.dp)) { Icon(Icons.Rounded.Save, "Save") }
                FilledTonalButton(onClick = vm::duplicate, modifier = Modifier.height(52.dp)) { Icon(Icons.Rounded.ContentCopy, "Duplicate") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { exportOne.launch("${d.name}.json") }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.FileUpload, null); Spacer(Modifier.width(4.dp)); Text("Export") }
                FilledTonalButton(onClick = { exportAll.launch("ringlight-moods.json") }, modifier = Modifier.weight(1f)) { Text("Export all") }
                FilledTonalButton(onClick = { importer.launch(arrayOf("application/json", "text/*", "*/*")) }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.FileDownload, null); Spacer(Modifier.width(4.dp)); Text("Import") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saved moods", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = vm::newDraft) { Icon(Icons.Rounded.Add, "New mood") }
            }
        }
        if (saved.isEmpty()) item { Text("Nothing saved yet.", color = Neon.TextDim) }
        items(saved, key = { it.id }) { m ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Neon.Surface2).clickable { vm.load(m) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.width(72.dp).height(26.dp).clip(RoundedCornerShape(8.dp))) {
                    m.steps.forEach { Box(Modifier.weight(1f).height(26.dp).background(Color(it.color))) }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, fontWeight = FontWeight.SemiBold)
                    Text("${m.steps.size} steps", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                }
                IconButton(onClick = { main.play(m.toProgram()) }) { Icon(Icons.Rounded.PlayArrow, "Play") }
                IconButton(onClick = { vm.toggleFavorite(m) }) { Icon(if (m.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favorite", tint = if (m.favorite) Neon.Amber else Color.White) }
                IconButton(onClick = { vm.delete(m) }) { Icon(Icons.Rounded.Delete, "Delete") }
            }
        }
    }
}
