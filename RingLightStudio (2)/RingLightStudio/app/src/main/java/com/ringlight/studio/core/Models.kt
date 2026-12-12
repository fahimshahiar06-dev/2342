package com.ringlight.studio.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One output frame for the two physical rings (top = main camera, bottom = ultrawide). */
data class RingFrame(val top: Int, val bottom: Int) {
    fun scaled(f: Float): RingFrame = if (f >= 0.999f) this else RingFrame(ColorMath.scale(top, f), ColorMath.scale(bottom, f))
    val isOff: Boolean get() = (top and 0xFFFFFF) == 0 && (bottom and 0xFFFFFF) == 0

    companion object {
        val OFF = RingFrame(ColorMath.BLACK, ColorMath.BLACK)
        fun solid(c: Int) = RingFrame(c, c)
    }
}

enum class EffectCategory(val label: String) {
    EMERGENCY("Emergency / Alert"),
    FLICKER("Flicker / FX"),
    AMBIENT("Ambient Moods"),
    GAMING("Gaming"),
    CUSTOM("Custom"),
}

enum class EffectParam(val label: String) {
    SPEED("Speed"),
    FLASH_MS("Flash length"),
    GAP_MS("Pause gap"),
    HZ("Frequency"),
    DUTY("Duty cycle"),
    INTENSITY("Intensity"),
}

@Serializable
data class EffectParams(
    val speed: Float = 1f,
    val flashMs: Int = 70,
    val gapMs: Int = 220,
    val hz: Float = 8f,
    val duty: Float = 0.5f,
    val intensity: Float = 0.6f,
)

private fun c(rgb: Long): Int = (0xFF000000L or rgb).toInt()

enum class EffectId(
    val title: String,
    val subtitle: String,
    val category: EffectCategory,
    val palette: List<Int>,
    val params: Set<EffectParam>,
) {
    POLICE_DOUBLE("Police · Double", "Red/blue double-flash", EffectCategory.EMERGENCY,
        listOf(c(0xFF0022), c(0x0040FF)), setOf(EffectParam.FLASH_MS, EffectParam.GAP_MS, EffectParam.SPEED)),
    POLICE_SINGLE("Police · Single", "Alternating single flash", EffectCategory.EMERGENCY,
        listOf(c(0xFF0022), c(0x0040FF)), setOf(EffectParam.FLASH_MS, EffectParam.GAP_MS, EffectParam.SPEED)),
    POLICE_PURSUIT("Pursuit Strobe", "Rapid cross-strobe + white burst", EffectCategory.EMERGENCY,
        listOf(c(0xFF0022), c(0xFFFFFF), c(0x0040FF)), setOf(EffectParam.FLASH_MS, EffectParam.GAP_MS, EffectParam.SPEED)),

    FLICKER_HF("Hi-Freq Flicker", "Unstable fluorescent buzz", EffectCategory.FLICKER,
        listOf(c(0xE8F4FF), c(0x223044)), setOf(EffectParam.HZ, EffectParam.INTENSITY, EffectParam.SPEED)),
    CANDLE("Candle", "Soft organic flame", EffectCategory.FLICKER,
        listOf(c(0xFF8A1E), c(0xFFC266)), setOf(EffectParam.INTENSITY, EffectParam.SPEED)),
    CAMPFIRE("Campfire", "Crackling embers", EffectCategory.FLICKER,
        listOf(c(0xB31200), c(0xFF5A00), c(0xFFC233)), setOf(EffectParam.INTENSITY, EffectParam.SPEED)),
    LIGHTNING("Thunderstorm", "Random lightning bursts", EffectCategory.FLICKER,
        listOf(c(0x0A1030), c(0xDDE6FF)), setOf(EffectParam.INTENSITY, EffectParam.SPEED)),
    STROBE("Strobe", "Adjustable Hz & duty cycle", EffectCategory.FLICKER,
        listOf(c(0xFFFFFF), c(0x000000)), setOf(EffectParam.HZ, EffectParam.DUTY)),

    CYBERPUNK("Cyberpunk Neon", "Magenta/cyan with glitches", EffectCategory.AMBIENT,
        listOf(c(0xFF00AA), c(0x00F0FF), c(0x7A00FF)), setOf(EffectParam.SPEED, EffectParam.INTENSITY)),
    SUNSET("Sunset Glow", "Warm amber to violet", EffectCategory.AMBIENT,
        listOf(c(0xFF6A00), c(0xFF2A68), c(0x8E2DE2), c(0xFFB347)), setOf(EffectParam.SPEED)),
    OCEAN("Ocean Breeze", "Rolling aqua waves", EffectCategory.AMBIENT,
        listOf(c(0x00C6FF), c(0x0050FF), c(0x00FFC8)), setOf(EffectParam.SPEED)),
    EMERALD("Emerald Forest", "Deep greens breathing", EffectCategory.AMBIENT,
        listOf(c(0x00FF87), c(0x0B8F4A), c(0xA8FF78)), setOf(EffectParam.SPEED)),
    AURORA("Aurora Borealis", "Drifting polar curtains", EffectCategory.AMBIENT,
        listOf(c(0x00FFA3), c(0x7B2FF7), c(0x00D4FF), c(0xF107A3)), setOf(EffectParam.SPEED)),
    ZEN("Zen / Sleep", "Ultra-slow dim amber breath", EffectCategory.AMBIENT,
        listOf(c(0xFF9E40), c(0x3A1C00)), setOf(EffectParam.SPEED, EffectParam.INTENSITY)),
    PARTY("Party Sync", "120 BPM color hits", EffectCategory.AMBIENT,
        listOf(c(0xFF0055), c(0xFFE600), c(0x00FF6A), c(0x00B3FF), c(0xB000FF), c(0xFF7A00)), setOf(EffectParam.SPEED)),

    GAMING("Gaming Mode", "RGB spectrum spin", EffectCategory.GAMING,
        listOf(c(0xFF0040), c(0x00FF6A), c(0x2979FF)), setOf(EffectParam.SPEED)),
    GAMING_PULSE("Gaming · Pulse", "Aggressive red breathing", EffectCategory.GAMING,
        listOf(c(0xFF0030), c(0x300008)), setOf(EffectParam.SPEED, EffectParam.INTENSITY));

    fun defaults(): EffectParams = when (this) {
        POLICE_DOUBLE -> EffectParams(flashMs = 70, gapMs = 220)
        POLICE_SINGLE -> EffectParams(flashMs = 160, gapMs = 140)
        POLICE_PURSUIT -> EffectParams(flashMs = 45, gapMs = 160)
        FLICKER_HF -> EffectParams(hz = 18f, intensity = 0.6f)
        STROBE -> EffectParams(hz = 8f, duty = 0.3f)
        LIGHTNING -> EffectParams(intensity = 0.5f)
        ZEN -> EffectParams(speed = 1f, intensity = 0.45f)
        else -> EffectParams()
    }
}

@Serializable
enum class Transition(val label: String) { HARD_CUT("Hard Cut"), PULSE("Pulse"), SMOOTH_FADE("Smooth Fade") }

@Serializable
data class Keyframe(
    val color: Int,
    val holdMs: Int = 500,
    val gapMs: Int = 0,
    val transition: Transition = Transition.SMOOTH_FADE,
)

@Serializable
enum class ScriptLanguage(val label: String) { PYTHON("Python"), EASY("Easy-Code") }

@Serializable
sealed interface Program {
    val displayName: String

    @Serializable @SerialName("effect")
    data class Effect(val id: EffectId, val params: EffectParams) : Program {
        override val displayName: String get() = id.title
    }

    @Serializable @SerialName("mood")
    data class Mood(val moodId: Long, val name: String, val steps: List<Keyframe>, val loop: Boolean) : Program {
        override val displayName: String get() = name
    }

    @Serializable @SerialName("script")
    data class Script(val scriptId: Long, val name: String, val code: String, val language: ScriptLanguage) : Program {
        override val displayName: String get() = name
    }

    @Serializable @SerialName("solid")
    data class Solid(val color: Int, val label: String) : Program {
        override val displayName: String get() = label
    }

    /** Ring driven by live audio analysis (uploaded file or any-app playback capture). */
    @Serializable @SerialName("vibe")
    data class AudioVibe(val source: VibeSource, val style: VibeStyle) : Program {
        override val displayName: String get() = "${source.label} · ${style.label}"
    }
}

@Serializable
enum class VibeSource(val label: String) { FILE("Audio Vibe"), SYSTEM("Any-App Vibe") }

@Serializable
enum class VibeStyle(val label: String, val description: String) {
    BEAT_DROP("Beat Drop", "Bass hits flash the rings, decays between beats"),
    SMOOTH_FLOW("Smooth Flow", "Spectrum colors glide with the energy"),
    CLUB_STROBE("Club Strobe", "Hard white/colour strobe on every beat"),
    COLOR_SHIFT("Color Shift", "Each beat steps to the next palette colour"),
    SPECTRUM("Spectrum Map", "Bass → ring A, mids/highs → ring B"),
}

/** User-tunable mapping from frequency bands to colors + response. */
@Serializable
data class VibeConfig(
    val bassColor: Int = 0xFFFF0055.toInt(),
    val midColor: Int = 0xFF00E5FF.toInt(),
    val trebleColor: Int = 0xFFFFD27A.toInt(),
    val sensitivity: Float = 0.6f,   // beat threshold (higher = more beats)
    val smoothing: Float = 0.5f,     // release / decay (higher = smoother)
)

/** Smoothed analyzer output, all 0..1. */
data class AudioLevels(
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
    val beat: Boolean = false,
    val beatCount: Long = 0,
    val bars: FloatArray = FloatArray(0),
) {
    override fun equals(other: Any?) = other is AudioLevels && other.bass == bass && other.mid == mid &&
        other.treble == treble && other.beatCount == beatCount && other.bars.contentEquals(bars)
    override fun hashCode() = (bass * 1000).toInt() * 31 + beatCount.toInt()
}

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = false
    classDiscriminator = "type"
}

/** User-created keyframe mood. */
data class Mood(
    val id: Long = 0,
    val name: String,
    val steps: List<Keyframe>,
    val loop: Boolean = true,
    val favorite: Boolean = false,
) {
    fun toProgram() = Program.Mood(id, name, steps, loop)
}

data class SavedScript(
    val id: Long = 0,
    val name: String,
    val code: String,
    val language: ScriptLanguage,
    val pinned: Boolean = false,
) {
    fun toProgram() = Program.Script(id, name, code, language)
}
