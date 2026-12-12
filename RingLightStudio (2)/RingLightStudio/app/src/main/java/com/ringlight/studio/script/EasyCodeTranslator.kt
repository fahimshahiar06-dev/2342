package com.ringlight.studio.script

import com.ringlight.studio.core.ColorMath

class EasyCodeException(val line: Int, message: String) : Exception(message)

/**
 * Beginner syntax → Python, one output line per input line so error line numbers match.
 *
 *   color red | color #FF0055 | color 255 0 80      (optional trailing: top / bottom)
 *   top <color> / bottom <color>
 *   off
 *   wait 500 | wait 0.5s
 *   flash <color> [on_ms] [off_ms] [times]
 *   fade <from> <to> <ms> [steps]
 *   rainbow [speed_ms]
 *   random
 *   repeat 3 … end      forever … end
 *   say <text>
 *   # or // comments
 */
object EasyCodeTranslator {

    val KEYWORDS = listOf("color", "top", "bottom", "off", "wait", "flash", "fade", "rainbow", "random", "repeat", "forever", "end", "say")

    fun translate(src: String): String {
        val out = ArrayList<String>()
        val blockHasBody = ArrayList<Boolean>()
        src.lines().forEachIndexed { idx, raw ->
            val lineNo = idx + 1
            // A line *starting* with '#' is a comment; hex colors only ever appear as arguments.
            val line = raw.substringBefore("//").trim().let { if (it.startsWith("#")) "" else it }
            val indent = "    ".repeat(blockHasBody.size)
            if (line.isEmpty()) { out += ""; return@forEachIndexed }
            val parts = line.split(Regex("\\s+"))
            val cmd = parts[0].lowercase()
            val args = parts.drop(1)
            fun body(stmt: String) {
                if (blockHasBody.isNotEmpty()) blockHasBody[blockHasBody.lastIndex] = true
                out += indent + stmt
            }
            when (cmd) {
                "color" -> {
                    val which = args.lastOrNull()?.lowercase()?.takeIf { it == "top" || it == "bottom" }
                    val colorArgs = if (which != null) args.dropLast(1) else args
                    body("ring.hex(${color(colorArgs, lineNo)}, which=\"${which ?: "both"}\")")
                }
                "top", "bottom" -> body("ring.hex(${color(args, lineNo)}, which=\"$cmd\")")
                "off" -> body("ring.off()")
                "wait", "sleep" -> body("ring.sleep(${duration(args.getOrNull(0), lineNo)})")
                "flash" -> {
                    if (args.isEmpty()) throw EasyCodeException(lineNo, "flash needs a color, e.g. flash red 100 100 3")
                    val c = color(args.take(1), lineNo)
                    val on = args.getOrNull(1)?.let { duration(it, lineNo) } ?: "100"
                    val off = args.getOrNull(2)?.let { duration(it, lineNo) } ?: "100"
                    val times = args.getOrNull(3)?.let { int(it, lineNo) } ?: "1"
                    body("ring.flash($c, $on, $off, $times)")
                }
                "fade" -> {
                    if (args.size < 3) throw EasyCodeException(lineNo, "fade needs: fade <from> <to> <ms>")
                    val steps = args.getOrNull(3)?.let { int(it, lineNo) } ?: "20"
                    body("ring.fade(${color(args.take(1), lineNo)}, ${color(args.subList(1, 2), lineNo)}, ${duration(args[2], lineNo)}, steps=$steps)")
                }
                "rainbow" -> body("ring.rainbow(${args.getOrNull(0)?.let { duration(it, lineNo) } ?: "20"})")
                "random" -> body("ring.hex(ring.random_color())")
                "say", "print" -> body("print(${pyString(line.substringAfter(' ', ""))})")
                "repeat" -> {
                    val n = args.getOrNull(0)?.let { int(it, lineNo) } ?: throw EasyCodeException(lineNo, "repeat needs a count, e.g. repeat 3")
                    body("for _i$lineNo in range($n):")
                    blockHasBody += false
                }
                "forever", "loop" -> {
                    body("while ring.is_running():")
                    blockHasBody += false
                }
                "end" -> {
                    if (blockHasBody.isEmpty()) throw EasyCodeException(lineNo, "'end' without repeat/forever")
                    val had = blockHasBody.removeAt(blockHasBody.lastIndex)
                    out += if (had) "" else indent + "pass"
                }
                else -> throw EasyCodeException(lineNo, "Unknown command '$cmd'. Try: ${KEYWORDS.joinToString()}")
            }
        }
        if (blockHasBody.isNotEmpty()) throw EasyCodeException(src.lines().size, "Missing 'end' for ${blockHasBody.size} open block(s)")
        return out.joinToString("\n")
    }

    private fun color(args: List<String>, line: Int): String {
        if (args.size == 3 && args.all { it.toIntOrNull() != null }) return "(${args.joinToString()})"
        if (args.size != 1) throw EasyCodeException(line, "Expected a color like red, #FF0055 or 255 0 80")
        val a = args[0]
        ColorMath.parseAny(a) ?: throw EasyCodeException(line, "Unknown color '$a'")
        return pyString(a)
    }

    private fun duration(arg: String?, line: Int): String {
        val a = arg?.lowercase() ?: throw EasyCodeException(line, "Missing time, e.g. wait 500 or wait 0.5s")
        val ms = when {
            a.endsWith("ms") -> a.removeSuffix("ms").toDoubleOrNull()
            a.endsWith("s") -> a.removeSuffix("s").toDoubleOrNull()?.times(1000)
            else -> a.toDoubleOrNull()
        } ?: throw EasyCodeException(line, "Invalid time '$arg'")
        return ms.toLong().toString()
    }

    private fun int(arg: String, line: Int): String =
        arg.toIntOrNull()?.toString() ?: throw EasyCodeException(line, "Expected a whole number, got '$arg'")

    private fun pyString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
