package com.ringlight.studio.core

import kotlin.math.roundToInt

/** Colors are opaque ARGB ints (alpha always 0xFF). */
object ColorMath {
    const val BLACK: Int = 0xFF000000.toInt()

    fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    fun fromRgb24(rgb: Int): Int = (0xFF shl 24) or (rgb and 0xFFFFFF)

    fun red(c: Int): Int = (c shr 16) and 0xFF
    fun green(c: Int): Int = (c shr 8) and 0xFF
    fun blue(c: Int): Int = c and 0xFF

    fun lerp(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return rgb(
            (red(a) + (red(b) - red(a)) * k).roundToInt(),
            (green(a) + (green(b) - green(a)) * k).roundToInt(),
            (blue(a) + (blue(b) - blue(a)) * k).roundToInt(),
        )
    }

    fun scale(c: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        return rgb((red(c) * k).roundToInt(), (green(c) * k).roundToInt(), (blue(c) * k).roundToInt())
    }

    /** 0..1 perceived peak intensity, used for glow strength. */
    fun intensity(c: Int): Float = maxOf(red(c), green(c), blue(c)) / 255f

    fun hsv(h: Float, s: Float, v: Float): Int =
        android.graphics.Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

    fun toHsv(c: Int): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }

    fun toHex(c: Int): String = String.format("#%06X", c and 0xFFFFFF)

    fun parseHex(input: String): Int? {
        var h = input.trim().removePrefix("#")
        if (h.length == 3) h = h.map { "$it$it" }.joinToString("")
        if (h.length != 6) return null
        val v = h.toLongOrNull(16) ?: return null
        return (0xFF000000L or v).toInt()
    }

    val NAMED: Map<String, Int> = linkedMapOf(
        "red" to 0xFFFF0000.toInt(),
        "green" to 0xFF00FF00.toInt(),
        "blue" to 0xFF0000FF.toInt(),
        "white" to 0xFFFFFFFF.toInt(),
        "yellow" to 0xFFFFD600.toInt(),
        "orange" to 0xFFFF7A00.toInt(),
        "purple" to 0xFF8E24FF.toInt(),
        "pink" to 0xFFFF2E88.toInt(),
        "cyan" to 0xFF00E5FF.toInt(),
        "magenta" to 0xFFFF00FF.toInt(),
        "amber" to 0xFFFFB300.toInt(),
        "black" to BLACK,
    )

    /** Parses "#hex", a named color, or null. */
    fun parseAny(input: String): Int? = NAMED[input.trim().lowercase()] ?: parseHex(input)
}
