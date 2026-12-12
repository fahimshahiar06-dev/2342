package com.ringlight.studio.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringlight.studio.R
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.SavedScript
import com.ringlight.studio.core.ScriptLanguage
import com.ringlight.studio.data.ScriptRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.script.ScriptRunner
import com.ringlight.studio.script.ScriptTemplate
import com.ringlight.studio.script.ScriptTemplates
import com.ringlight.studio.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CodeLabViewModel(
    private val context: Context,
    private val repo: ScriptRepository,
    private val engine: LightPatternEngine,
    private val runner: ScriptRunner,
) : ViewModel() {

    private val first = ScriptTemplates.all.first()
    private val _editor = MutableStateFlow(TextFieldValue(first.code))
    val editor: StateFlow<TextFieldValue> = _editor.asStateFlow()

    private val _meta = MutableStateFlow(SavedScript(0, first.name, first.code, first.language))
    val meta: StateFlow<SavedScript> = _meta.asStateFlow()

    val console = runner.console
    val running: StateFlow<Boolean> = engine.current.map { it is Program.Script }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val saved: StateFlow<List<SavedScript>> = repo.scripts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    // ------------------------------------------------------------ undo / redo
    private val undo = ArrayDeque<TextFieldValue>()
    private val redo = ArrayDeque<TextFieldValue>()
    private var lastSnapshotAt = 0L
    private val _canUndo = MutableStateFlow(false); val canUndo = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false); val canRedo = _canRedo.asStateFlow()

    init {
        viewModelScope.launch {
            Handoff.codeInsert.collect { s ->
                if (s != null) { insert(s); Handoff.codeInsert.value = null }
            }
        }
    }

    private fun snapshot(force: Boolean) {
        val now = System.currentTimeMillis()
        if (force || now - lastSnapshotAt > 700) {
            undo.addLast(_editor.value)
            if (undo.size > 200) undo.removeFirst()
            redo.clear()
            lastSnapshotAt = now
            refreshUndo()
        }
    }

    private fun refreshUndo() { _canUndo.value = undo.isNotEmpty(); _canRedo.value = redo.isNotEmpty() }

    fun undo() {
        val prev = undo.removeLastOrNull() ?: return
        redo.addLast(_editor.value); _editor.value = prev; lastSnapshotAt = 0; refreshUndo()
    }

    fun redo() {
        val next = redo.removeLastOrNull() ?: return
        undo.addLast(_editor.value); _editor.value = next; lastSnapshotAt = 0; refreshUndo()
    }

    /** Handles typing, with Python auto-indent after newline. */
    fun onEdit(new: TextFieldValue) {
        val old = _editor.value
        if (new.text == old.text) { _editor.value = new; return }
        val insertedNewline = new.text.length == old.text.length + 1 &&
            new.selection.collapsed && new.selection.start > 0 && new.text[new.selection.start - 1] == '\n'
        snapshot(force = insertedNewline)
        var value = new
        if (insertedNewline) {
            val pos = new.selection.start
            val prevLineEnd = pos - 1
            val prevLineStart = new.text.lastIndexOf('\n', prevLineEnd - 1) + 1
            val prevLine = new.text.substring(prevLineStart, prevLineEnd)
            var indent = prevLine.takeWhile { it == ' ' }
            val trimmed = prevLine.trimEnd()
            if (_meta.value.language == ScriptLanguage.PYTHON && trimmed.endsWith(":")) indent += "    "
            if (_meta.value.language == ScriptLanguage.EASY &&
                (trimmed.startsWith("repeat") || trimmed.startsWith("forever") || trimmed.startsWith("loop"))) indent += "  "
            if (indent.isNotEmpty()) {
                val t = new.text.substring(0, pos) + indent + new.text.substring(pos)
                value = TextFieldValue(t, TextRange(pos + indent.length))
            }
        }
        _editor.value = value
        _meta.value = _meta.value.copy(code = value.text)
    }

    fun insert(snippet: String) {
        snapshot(force = true)
        val v = _editor.value
        val start = minOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val end = maxOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val lineStart = v.text.lastIndexOf('\n', start - 1) + 1
        val indent = v.text.substring(lineStart, start).takeWhile { it == ' ' }
            .takeIf { v.text.substring(lineStart, start).isBlank() } ?: ""
        val body = snippet.replace("\n", "\n" + indent)
        val t = v.text.substring(0, start) + body + v.text.substring(end)
        _editor.value = TextFieldValue(t, TextRange(start + body.length))
        _meta.value = _meta.value.copy(code = t)
    }

    fun setLanguage(l: ScriptLanguage) { _meta.value = _meta.value.copy(language = l) }
    fun rename(n: String) { _meta.value = _meta.value.copy(name = n) }

    fun loadTemplate(t: ScriptTemplate) = load(SavedScript(0, t.name, t.code, t.language))

    fun load(s: SavedScript) {
        snapshot(force = true)
        _meta.value = s
        _editor.value = TextFieldValue(s.code)
    }

    fun newScript() = load(SavedScript(0, "Untitled", "# ring.hex(\"#FF0055\")\n", ScriptLanguage.PYTHON))

    fun playStop() {
        if (running.value) { engine.stop(); return }
        val m = _meta.value.copy(code = _editor.value.text)
        engine.play(m.toProgram())
    }

    fun clearConsole() = runner.clearConsole()

    fun checkSyntax() = viewModelScope.launch {
        val m = _meta.value
        val r = withContext(Dispatchers.Default) { runner.check(_editor.value.text, m.language) }
        _message.value = r ?: "✔ No syntax errors"
    }

    fun save() = viewModelScope.launch {
        val id = repo.save(_meta.value.copy(code = _editor.value.text))
        _meta.value = _meta.value.copy(id = id)
        _message.value = "Saved “${_meta.value.name}”"
    }

    fun togglePin() = viewModelScope.launch {
        val m = _meta.value.copy(code = _editor.value.text, pinned = !_meta.value.pinned)
        val id = repo.save(m)
        _meta.value = m.copy(id = id)
        _message.value = if (m.pinned) "Pinned to Home favorites" else "Unpinned"
    }

    fun addLauncherShortcut() = viewModelScope.launch {
        if (_meta.value.id == 0L) {
            val id = repo.save(_meta.value.copy(code = _editor.value.text))
            _meta.value = _meta.value.copy(id = id)
        }
        val m = _meta.value
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            _message.value = "Launcher doesn't support pinned shortcuts"; return@launch
        }
        val intent = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_RUN_SCRIPT)
            .putExtra(MainActivity.EXTRA_SCRIPT_ID, m.id)
        val info = ShortcutInfoCompat.Builder(context, "script_${m.id}")
            .setShortLabel(m.name.take(20)).setLongLabel(m.name)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent).build()
        ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    fun delete(s: SavedScript) = viewModelScope.launch {
        repo.delete(s.id)
        if (_meta.value.id == s.id) _meta.value = _meta.value.copy(id = 0)
    }

    fun exportTo(uri: Uri) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(_editor.value.text.toByteArray()) }
            }
            _message.value = "Exported ${_meta.value.name}"
        } catch (e: Exception) {
            _message.value = "Export failed: ${e.message}"
        }
    }

    fun importFrom(uri: Uri) = viewModelScope.launch {
        try {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: ""
            }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported"
            load(SavedScript(0, name, text, ScriptLanguage.PYTHON))
            _message.value = "Imported $name"
        } catch (e: Exception) {
            _message.value = "Import failed: ${e.message}"
        }
    }
}
