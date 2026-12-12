package com.ringlight.studio.data

import com.ringlight.studio.core.AppJson
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.Keyframe
import com.ringlight.studio.core.Mood
import com.ringlight.studio.core.SavedScript
import com.ringlight.studio.core.ScriptLanguage
import com.ringlight.studio.core.Transition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

class MoodRepository(private val dao: MoodDao) {
    val moods: Flow<List<Mood>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun get(id: Long): Mood? = dao.get(id)?.toModel()

    suspend fun save(m: Mood): Long = dao.upsert(
        MoodEntity(m.id, m.name.ifBlank { "Untitled mood" },
            AppJson.encodeToString(ListSerializer(Keyframe.serializer()), m.steps), m.loop, m.favorite)
    )

    suspend fun delete(id: Long) = dao.delete(id)

    private fun MoodEntity.toModel() = Mood(
        id, name,
        runCatching { AppJson.decodeFromString(ListSerializer(Keyframe.serializer()), stepsJson) }.getOrDefault(emptyList()),
        loop, favorite,
    )

    // ---------------- JSON export / import (human-readable hex colors)

    @Serializable
    data class StepDto(val color: String, val holdMs: Int, val gapMs: Int = 0, val transition: String = "SMOOTH_FADE")

    @Serializable
    data class MoodDto(val name: String, val loop: Boolean = true, val steps: List<StepDto>)

    @Serializable
    data class MoodFile(val format: String = "ringlight-moods", val version: Int = 1, val moods: List<MoodDto>)

    fun exportJson(moods: List<Mood>): String = kotlinx.serialization.json.Json { prettyPrint = true; encodeDefaults = true }
        .encodeToString(MoodFile.serializer(), MoodFile(moods = moods.map { m ->
            MoodDto(m.name, m.loop, m.steps.map { StepDto(ColorMath.toHex(it.color), it.holdMs, it.gapMs, it.transition.name) })
        }))

    /** Returns the number of moods imported. Throws IllegalArgumentException on bad input. */
    suspend fun importJson(text: String): Int {
        val file = try {
            AppJson.decodeFromString(MoodFile.serializer(), text)
        } catch (e: Exception) {
            // Also accept a single mood object.
            runCatching { MoodFile(moods = listOf(AppJson.decodeFromString(MoodDto.serializer(), text))) }
                .getOrElse { throw IllegalArgumentException("Not a RingLight mood file: ${e.message}") }
        }
        var n = 0
        for (dto in file.moods) {
            val steps = dto.steps.take(8).mapNotNull { s ->
                val c = ColorMath.parseHex(s.color) ?: return@mapNotNull null
                Keyframe(c, s.holdMs.coerceIn(50, 5000), s.gapMs.coerceIn(0, 5000),
                    runCatching { Transition.valueOf(s.transition) }.getOrDefault(Transition.SMOOTH_FADE))
            }
            if (steps.isNotEmpty()) { save(Mood(name = dto.name, steps = steps, loop = dto.loop)); n++ }
        }
        return n
    }
}

class ScriptRepository(private val dao: ScriptDao) {
    val scripts: Flow<List<SavedScript>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun get(id: Long): SavedScript? = dao.get(id)?.toModel()

    suspend fun save(s: SavedScript): Long =
        dao.upsert(ScriptEntity(s.id, s.name.ifBlank { "Untitled script" }, s.code, s.language.name, s.pinned))

    suspend fun delete(id: Long) = dao.delete(id)

    private fun ScriptEntity.toModel() = SavedScript(
        id, name, code, runCatching { ScriptLanguage.valueOf(language) }.getOrDefault(ScriptLanguage.PYTHON), pinned,
    )
}
