package ai.saniou.coreui.v2.content

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/**
 * Dependency-free body markup parser shared by the reading surface and the composer
 * preview, so both render the same source text with the same grammar.
 *
 * It is deliberately smaller than a full Markdown engine but covers what the two
 * real payloads contain:
 *
 * - **HTML** (Discourse `cooked`): paragraphs/divs, headings, blockquotes, ordered and
 *   unordered lists, `<br>`, `<pre>/<code>`, inline `b/strong`, `i/em`, `u`, `s/del`,
 *   links and HTML entities. Images are dropped: the reading surface owns an image
 *   slot and must not render the same picture twice.
 * - **Markdown / plain text** (composer raw, Tieba posts): `#` headings, `>` quotes,
 *   `-`/`*`/`1.` lists, fenced code, `**bold**`, `*italic*`, `~~strike~~`, `` `code` ``,
 *   `[text](url)` and entity escapes.
 *
 * The result is one [AnnotatedString]; links carry
 * [androidx.compose.ui.text.LinkAnnotation.Url] so a plain `Text` renders them as
 * tappable without a second clickable-text layer.
 */
object BodyMarkupV2 {

    private val HTML_TAG = Regex("<\\s*/?\\s*[a-zA-Z][a-zA-Z0-9]*[^>]*>")

    fun parse(source: String): AnnotatedString {
        val text = source.trim()
        if (text.isEmpty()) return AnnotatedString("")
        val builder = BodyBuilderV2()
        if (HTML_TAG.containsMatchIn(text)) {
            builder.appendHtml(text)
        } else {
            builder.appendMarkdown(text)
        }
        return builder.build()
    }

    /** Reading-time / list previews only need the text, without markup characters. */
    fun toPlainText(source: String): String = parse(source).text
}

internal fun boldStyleV2() = SpanStyle(fontWeight = FontWeight.SemiBold)

internal fun italicStyleV2() = SpanStyle(fontStyle = FontStyle.Italic)

internal fun strikeStyleV2() = SpanStyle(textDecoration = TextDecoration.LineThrough)

internal fun codeStyleV2() = SpanStyle(fontFamily = FontFamily.Monospace)

internal fun headingStyleV2(level: Int): SpanStyle = SpanStyle(
    fontWeight = FontWeight.SemiBold,
    fontSize = when (level) {
        1 -> 1.45.em
        2 -> 1.28.em
        3 -> 1.14.em
        else -> 1.05.em
    },
)
