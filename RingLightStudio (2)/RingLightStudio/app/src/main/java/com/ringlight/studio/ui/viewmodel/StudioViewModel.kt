package com.ringlight.studio.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringlight.studio.core.Keyframe
import com.ringlight.studio.core.Mood
import com.ringlight.studio.core.Transition
import com.ringlight.studio.data.MoodRepository
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StudioViewModel(
    private val context: Context,
    private val repo: MoodRepository,
    private val engine: LightPatternEngine,
    @Suppress("unused") private val settings: SettingsRepository,
) : ViewModel() {

    data class Draft(
        val id: Long = 0,
        val name: String = "My Mood",
        val steps: List<Keyframe> = listOf(
            Keyframe(0xFFFF0055.toInt(), 600, 0, Transition.SMOOTH_FADE),
            Keyframe(0xFF00E5FF.toInt(), 600, 0, Transition.SMOOTH_FADE),
            Keyframe(0xFF8E24FF.toInt(), 600, 150, Transition.PULSE),
        ),
        val loop: Boolean = true,
        val favorite: Boolean = false,
        val selected: Int = 0,
    ) {
        fun toMood() = Mood(id, name, steps, loop, favorite)
    }

    private val _draft = MutableStateFlow(Draft())
    val draft: StateFlow<Draft> = _draft.asStateFlow()
    val saved: StateFlow<List<Mood>> = repo.moods.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    init {
        viewModelScope.launch {
            Handoff.colorForStudio.collect { c ->
                if (c != null) {
                    addOrRecolor(c)
                    Handoff.colorForStudio.value = null
                }
            }
        }
    }

    private fun addOrRecolor(c: Int) = _draft.update { d ->
        if (d.steps.size < MAX_STEPS) d.copy(steps = d.steps + Keyframe(c), selected = d.steps.size)
        else d.copy(steps = d.steps.mapIndexed { i, k -> if (i == d.selected) k.copy(color = c) else k })
    }

    fun select(i: Int) = _draft.update { it.copy(selected = i.coerceIn(0, (it.steps.size - 1).coerceAtLeast(0))) }
    fun rename(n: String) = _draft.update { it.copy(name = n) }
    fun setLoop(b: Boolean) = _draft.update { it.copy(loop = b) }

    fun updateStep(transform: (Keyframe) -> Keyframe) = _draft.update { d ->
        if (d.steps.isEmpty()) d else d.copy(steps = d.steps.mapIndexed { i, k -> if (i == d.selected) transform(k) else k })
    }.also { livePreviewIfRunning() }

    fun addStep() = _draft.update { d ->
        if (d.steps.size >= MAX_STEPS) d else {
            val base = d.steps.getOrNull(d.selected) ?: Keyframe(0xFFFFFFFF.toInt())
            d.copy(steps = d.steps + base.copy(), selected = d.steps.size)
        }
    }

    fun removeStep() = _draft.update { d ->
        if (d.steps.size <= 1) d else {
            val s = d.steps.filterIndexed { i, _ -> i != d.selected }
            d.copy(steps = s, selected = d.selected.coerceAtMost(s.size - 1))
        }
    }

    fun moveStep(delta: Int) = _draft.update { d ->
        val j = d.selected + delta
        if (j !in d.steps.indices) d else {
            val s = d.steps.toMutableList(); val t = s[j]; s[j] = s[d.selected]; s[d.selected] = t
            d.copy(steps = s, selected = j)
        }
    }

    fun preview() = engine.play(_draft.value.toMood().toProgram())

    private fun livePreviewIfRunning() {
        val cur = engine.current.value
        if (cur is com.ringlight.studio.core.Program.Mood && cur.moodId == _draft.value.id) preview()
    }

    fun save() = viewModelScope.launch {
        val id = repo.save(_draft.value.toMood())
        _draft.update { it.copy(id = id) }
        _message.value = "Saved “${_draft.value.name}”"
    }

    fun duplicate() = viewModelScope.launch {
        val d = _draft.value
        val id = repo.save(d.toMood().copy(id = 0, name = "${d.name} copy"))
        _draft.update { it.copy(id = id, name = "${d.name} copy") }
        _message.value = "Duplicated"
    }

    fun toggleFavorite(m: Mood) = viewModelScope.launch { repo.save(m.copy(favorite = !m.favorite)) }
    fun delete(m: Mood) = viewModelScope.launch {
        repo.delete(m.id)
        if (_draft.value.id == m.id) _draft.update { it.copy(id = 0) }
    }
    fun load(m: Mood) = _draft.update { Draft(m.id, m.name, m.steps, m.loop, m.favorite, 0) }
    fun newDraft() { _draft.value = Draft(name = "Mood ${saved.value.size + 1}") }

    fun exportTo(uri: Uri, all: Boolean) = viewModelScope.launch {
        try {
            val list = if (all) saved.value else listOf(_draft.value.toMood())
            val json = repo.exportJson(list)
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
            }
            _message.value = "Exported ${list.size} mood(s)"
        } catch (e: Exception) {
            _message.value = "Export failed: ${e.message}"
        }
    }

    fun importFrom(uri: Uri) = viewModelScope.launch {
        try {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: ""
            }
            _message.value = "Imported ${repo.importJson(text)} mood(s)"
        } catch (e: Exception) {
            _message.value = "Import failed: ${e.message}"
        }
    }

    companion object { const val MAX_STEPS = 8 }
}
