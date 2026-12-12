package com.ringlight.studio.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringlight.studio.core.ScriptLanguage
import com.ringlight.studio.script.ConsoleKind
import com.ringlight.studio.script.ScriptTemplates
import com.ringlight.studio.ui.components.CodeEditor
import com.ringlight.studio.ui.components.RingPreview
import com.ringlight.studio.ui.components.SectionCard
import com.ringlight.studio.ui.theme.CodeStyle
import com.ringlight.studio.ui.theme.Neon
import com.ringlight.studio.ui.viewmodel.CodeLabViewModel
import com.ringlight.studio.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@Composable
fun CodeLabScreen(vm: CodeLabViewModel, main: MainViewModel, contentPadding: PaddingValues) {
    val editor by vm.editor.collectAsStateWithLifecycle()
    val meta by vm.meta.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val console by vm.console.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val frame by main.preview.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    LaunchedEffect(message) { message?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.consumeMessage() } }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-python")) { it?.let(vm::exportTo) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importFrom) }

    val errorLine = console.lastOrNull { it.kind == ConsoleKind.ERR }?.text
        ?.let { Regex("^Line (\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    val snippets = if (meta.language == ScriptLanguage.PYTHON) ScriptTemplates.SNIPPETS else ScriptTemplates.EASY_SNIPPETS
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Code Lab", style = MaterialTheme.typography.headlineMedium)
                    Text("Python or Easy-Code · live on ring", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                RingPreview(frame, Modifier.width(52.dp))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = vm::playStop,
                    colors = ButtonDefaults.buttonColors(containerColor = if (running) Neon.Magenta else Neon.Lime, contentColor = Color0),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(4.dp)); Text(if (running) "Stop" else "Run", fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = vm::undo, enabled = canUndo) { Icon(Icons.Rounded.Undo, "Undo") }
                IconButton(onClick = vm::redo, enabled = canRedo) { Icon(Icons.Rounded.Redo, "Redo") }
                IconButton(onClick = vm::checkSyntax) { Icon(Icons.Rounded.CheckCircle, "Check syntax") }
                IconButton(onClick = vm::save) { Icon(Icons.Rounded.Save, "Save") }
                IconButton(onClick = vm::togglePin) { Icon(Icons.Rounded.PushPin, "Pin to Home", tint = if (meta.pinned) Neon.Amber else androidx.compose.ui.graphics.Color.White) }
                IconButton(onClick = vm::addLauncherShortcut) { Icon(Icons.Rounded.Shortcut, "Launcher shortcut") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(meta.name, vm::rename, label = { Text("Script name") }, singleLine = true, modifier = Modifier.weight(1f))
                ScriptLanguage.entries.forEach { l ->
                    FilterChip(meta.language == l, { vm.setLanguage(l) }, { Text(l.label) })
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(snippets) { s -> AssistChip(onClick = { vm.insert(s) }, label = { Text(s.lineSequence().first().trim().take(28), style = CodeStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit.Unspecified)) }) }
            }
        }
        item {
            CodeEditor(editor, vm::onEdit, meta.language, errorLine, Modifier.fillMaxWidth().heightIn(max = 460.dp).clip(RoundedCornerShape(18.dp)))
        }
        item {
            SectionCard(title = "Console", trailing = { TextButton(onClick = vm::clearConsole) { Text("Clear") } }) {
                Column(Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 220.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.Black).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (console.isEmpty()) Text("print() output and errors appear here.", color = Neon.TextDim, style = CodeStyle)
                    console.takeLast(60).forEach { l ->
                        Text(l.text, style = CodeStyle, color = when (l.kind) {
                            ConsoleKind.ERR -> Neon.Red; ConsoleKind.SYS -> Neon.Cyan; ConsoleKind.OUT -> androidx.compose.ui.graphics.Color(0xFFD8D8E8)
                        })
                    }
                }
            }
        }
        item {
            SectionCard(title = "Starter templates") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ScriptTemplates.all) { t -> FilledTonalButton(onClick = { vm.loadTemplate(t) }) { Text(t.name) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = vm::newScript) { Icon(Icons.Rounded.Add, null); Text("New") }
                    FilledTonalButton(onClick = { export.launch("${meta.name}.py") }) { Icon(Icons.Rounded.FileUpload, null); Text("Export .py") }
                    FilledTonalButton(onClick = { import.launch(arrayOf("*/*")) }) { Icon(Icons.Rounded.FileDownload, null); Text("Import") }
                }
            }
        }
        item { Text("Saved scripts", style = MaterialTheme.typography.titleMedium) }
        if (saved.isEmpty()) item { Text("Nothing saved yet.", color = Neon.TextDim) }
        items(saved, key = { it.id }) { s ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Neon.Surface2).clickable { vm.load(s); scope.launch { listState.animateScrollToItem(0) } }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, fontWeight = FontWeight.SemiBold)
                    Text("${s.language.label}${if (s.pinned) " · pinned" else ""}", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { main.play(s.toProgram()) }) { Icon(Icons.Rounded.PlayArrow, "Run") }
                IconButton(onClick = { vm.delete(s) }) { Icon(Icons.Rounded.Delete, "Delete") }
            }
        }
    }
}

private val Color0 = androidx.compose.ui.graphics.Color.Black
