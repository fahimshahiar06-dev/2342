package com.ringlight.studio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ringlight.studio.core.ScriptLanguage
import com.ringlight.studio.script.EasyCodeTranslator
import com.ringlight.studio.ui.theme.CodeStyle
import com.ringlight.studio.ui.theme.Neon

private val KW = setOf("def", "while", "for", "in", "if", "elif", "else", "return", "import", "from", "as", "and", "or", "not",
    "True", "False", "None", "break", "continue", "pass", "try", "except", "finally", "with", "lambda", "class", "global", "range", "print")

private val PY_TOKENS = Regex(
    "(#[^\\n]*)|(\"\"\"[\\s\\S]*?\"\"\"|'''[\\s\\S]*?'''|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*')|" +
        "\\b(ring)\\.([A-Za-z_]+)|\\b(\\d+(?:\\.\\d+)?)\\b|\\b([A-Za-z_][A-Za-z0-9_]*)\\b"
)
private val EASY_TOKENS = Regex("((?://|#)[^\\n]*)|(#[0-9A-Fa-f]{3,6}\\b)|\\b(\\d+(?:\\.\\d+)?(?:ms|s)?)\\b|\\b([A-Za-z_]+)\\b")

private val cComment = SpanStyle(color = Color(0xFF6B7385), fontStyle = FontStyle.Italic)
private val cString = SpanStyle(color = Color(0xFFFFC66D))
private val cRing = SpanStyle(color = Neon.Cyan, fontWeight = FontWeight.SemiBold)
private val cMethod = SpanStyle(color = Color(0xFF7EE7FF))
private val cNumber = SpanStyle(color = Color(0xFFFF8BB0))
private val cKeyword = SpanStyle(color = Color(0xFFC792EA), fontWeight = FontWeight.SemiBold)

fun highlight(text: String, lang: ScriptLanguage): AnnotatedString = buildAnnotatedString {
    append(text)
    if (lang == ScriptLanguage.PYTHON) {
        for (m in PY_TOKENS.findAll(text)) {
            val g = m.groups
            when {
                g[1] != null -> addStyle(cComment, m.range.first, m.range.last + 1)
                g[2] != null -> addStyle(cString, m.range.first, m.range.last + 1)
                g[3] != null -> { addStyle(cRing, g[3]!!.range.first, g[3]!!.range.last + 1); addStyle(cMethod, g[4]!!.range.first, g[4]!!.range.last + 1) }
                g[5] != null -> addStyle(cNumber, m.range.first, m.range.last + 1)
                g[6] != null && g[6]!!.value in KW -> addStyle(cKeyword, m.range.first, m.range.last + 1)
            }
        }
    } else {
        for (m in EASY_TOKENS.findAll(text)) {
            val g = m.groups
            when {
                g[1] != null && (g[1]!!.value.startsWith("//") || m.range.first == 0 || text[m.range.first - 1] == '\n' || text.substring(text.lastIndexOf('\n', m.range.first - 1) + 1, m.range.first).isBlank()) ->
                    addStyle(cComment, m.range.first, m.range.last + 1)
                g[2] != null || (g[1] != null) -> addStyle(cString, m.range.first, m.range.last + 1)
                g[3] != null -> addStyle(cNumber, m.range.first, m.range.last + 1)
                g[4] != null && g[4]!!.value.lowercase() in EasyCodeTranslator.KEYWORDS -> addStyle(cKeyword, m.range.first, m.range.last + 1)
                g[4] != null && g[4]!!.value.lowercase() in com.ringlight.studio.core.ColorMath.NAMED -> addStyle(cString, m.range.first, m.range.last + 1)
            }
        }
    }
}

/**
 * Monospace editor with syntax highlighting and a line-number gutter that stays aligned even
 * when long lines wrap (positions come from the text layout).
 */
@Composable
fun CodeEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    language: ScriptLanguage,
    errorLine: Int?,
    modifier: Modifier = Modifier,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val transform = remember(language) {
        VisualTransformation { t -> TransformedText(highlight(t.text, language), OffsetMapping.Identity) }
    }
    val lineCount = value.text.count { it == '\n' } + 1
    Box(modifier.background(Color(0xFF07070B)).verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(vertical = 10.dp)) {
            Box(Modifier.width(40.dp)) {
                val l = layout
                if (l != null) {
                    var offset = 0
                    for (i in 1..lineCount) {
                        val safe = offset.coerceIn(0, value.text.length)
                        val top = with(density) { l.getLineTop(l.getLineForOffset(safe)).toDp() }
                        Text(
                            "$i", style = CodeStyle,
                            color = if (i == errorLine) Neon.Red else Color(0xFF4A4A5E),
                            modifier = Modifier.offset(y = top).padding(start = 8.dp),
                        )
                        val nl = value.text.indexOf('\n', offset)
                        if (nl < 0) break
                        offset = nl + 1
                    }
                }
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = CodeStyle,
                cursorBrush = SolidColor(Neon.Cyan),
                visualTransformation = transform,
                onTextLayout = { layout = it },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp).padding(end = 10.dp),
            )
        }
    }
}

@Suppress("unused")
private fun Modifier.hScroll() = this.horizontalScroll(androidx.compose.foundation.ScrollState(0))
