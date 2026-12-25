package moe.n4tsu.agyremote.ui.chat

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.androidworkspace.ui.chat.InlineMathSegment
import com.androidworkspace.ui.chat.KaTeXDisplayBlockCard
import com.androidworkspace.ui.chat.KaTeXInlineParagraphView
import com.androidworkspace.ui.chat.ParsedMathBlock
import com.androidworkspace.ui.chat.parseInlineMathSegments
import com.androidworkspace.ui.chat.splitTextIntoMathBlocks
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

// Many transcripts contain plain equations rather than TeX. Limit inference to
// standalone symbolic assignments, never prose, paths, code or monetary values.
private val equation = Regex("""^([a-zA-Z](?:_[A-Za-z0-9]{1,4}|[₀-₉]+)?)\s*=\s*([^=].*)$""")
private val allowed = Regex("""[a-zA-Z0-9₀-₉⁰¹²³⁴⁵⁶⁷⁸⁹\s.,+×·−*/^_=(){}°%-]+""")
private val sub = Regex("""_([a-zA-Z0-9]{1,4})""")
private val digitComma = Regex("""(?<=\d),(?=\d)""")
private const val SUB = "₀₁₂₃₄₅₆₇₈₉"
private const val SUP = "⁰¹²³⁴⁵⁶⁷⁸⁹"

internal fun plainEquation(raw: String): String? {
    val input = raw.trim()
    if (input.length !in 4..512 || !allowed.matches(input)) return null
    val (_, rhs) = equation.matchEntire(input)?.destructured ?: return null
    if (rhs.startsWith('/') || rhs.contains("//") || rhs.none { it.isDigit() } ||
        Regex("[a-zA-Z]{4,}").containsMatchIn(rhs) ||
        input.none { it in SUB || it in SUP || it in "_^·×" } && !rhs.contains(" = ")) return null
    val text = buildString {
        var i = 0
        while (i < input.length) when (val ch = input[i++]) {
            in SUB, in SUP -> {
                val digits = if (ch in SUB) SUB else SUP
                append(if (ch in SUB) "_{" else "^{")
                append(digits.indexOf(ch))
                while (i < input.length && input[i] in digits) append(digits.indexOf(input[i++]))
                append('}')
            }
            '·' -> append("\\cdot ")
            '×' -> append("\\times ")
            '−' -> append('-')
            '%' -> append("\\%")
            else -> append(ch)
        }
    }
    return digitComma.replace(sub.replace(text) { "_{${it.groupValues[1]}}" }, "{,}")
}

internal fun mathParts(raw: String): List<ParsedMathBlock> =
    splitTextIntoMathBlocks(raw).flatMap { part ->
        if (part !is ParsedMathBlock.Text || '=' !in part.text || '$' in part.text ||
            '\\' in part.text || '\u0060' in part.text) listOf(part)
        else buildList {
            val prose = mutableListOf<String>()
            fun flush() {
                if (prose.isNotEmpty()) add(ParsedMathBlock.Text(prose.joinToString("\n")))
                prose.clear()
            }
            for (line in part.text.lines()) {
                val tex = plainEquation(line)
                if (tex == null) prose.add(line) else {
                    flush()
                    add(ParsedMathBlock.DisplayMath(tex))
                }
            }
            flush()
        }
    }

@Composable
internal fun MathProse(raw: String, style: TextStyle, modifier: Modifier = Modifier) {
    val c = LocalAppColors.current
    val parts = remember(raw) { mathParts(raw) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (part in parts) when (part) {
            is ParsedMathBlock.DisplayMath -> KaTeXDisplayBlockCard(part.latex, isStreaming = false, compact = true)
            is ParsedMathBlock.Text -> {
                val segments = remember(part.text) { parseInlineMathSegments(part.text) }
                if (segments.any { it is InlineMathSegment.Math }) {
                    KaTeXInlineParagraphView(
                        rawText = part.text, segments = segments, style = style, fontStyle = style.fontStyle,
                        textColor = style.color, primaryColor = c.connectedGreen,
                        codeTextColor = c.onSurface, codeBgColor = c.surfaceContainerHigh,
                        linkInteractionListener = { link ->
                            if (link is LinkAnnotation.Url) ChatLinks.onLink?.invoke(link.url)
                        }
                    )
                } else Text(remember(part.text, c) { inlineMarkdown(part.text, c) }, style = style)
            }
        }
    }
}
