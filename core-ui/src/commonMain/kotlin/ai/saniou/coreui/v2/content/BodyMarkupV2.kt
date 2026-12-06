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

    /**
     * @param highlightStyle paint for match ranges; null leaves the text plain.
     * @param highlightTerms literal query terms marked when the payload has no
     *   `search-highlight` markup of its own (Tieba sends plain text).
     */
    fun parse(
        source: String,
        highlightStyle: SpanStyle? = null,
        highlightTerms: List<String> = emptyList(),
    ): AnnotatedString {
        val text = source.trim()
        if (text.isEmpty()) return AnnotatedString("")
        // A spoiler body is never part of the single-text-run render; only its summary is,
        // and [ThreadRichBodyV2] renders the body behind its own expand control.
        return parseMarkup(summaryOnlySourceV2(text), highlightStyle, highlightTerms)
    }

    private fun parseMarkup(
        source: String,
        highlightStyle: SpanStyle?,
        highlightTerms: List<String>,
    ): AnnotatedString {
        val text = source.trim()
        if (text.isEmpty()) return AnnotatedString("")
        val builder = BodyBuilderV2()
        if (HTML_TAG.containsMatchIn(text)) {
            builder.appendHtml(text)
        } else {
            builder.appendMarkdown(text)
        }
        return builder.build(highlightStyle, highlightTerms)
    }

    /**
     * Reading-time / list previews only need the text, without markup characters.
     *
     * A spoiler body is **not** part of the projection: previews and quotes have no way to
     * expand it, so the spoiler contributes only `[剧透] <summary>`. This is why the
     * projection goes through [splitBodySegmentsV2] instead of [parse].
     */
    fun toPlainText(source: String): String = splitBodySegmentsV2(source).toPlainTextV2()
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
