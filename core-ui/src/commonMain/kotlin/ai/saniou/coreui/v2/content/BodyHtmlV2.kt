package ai.saniou.coreui.v2.content

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * HTML branch of [BodyMarkupV2]: Discourse `cooked` posts and any source that hands
 * the reading surface sanitized HTML. Block tags become paragraph breaks, inline tags
 * become span ranges, and `<a href>` becomes a real link annotation.
 */
internal fun BodyBuilderV2.appendHtml(html: String) {
    val frames = ArrayDeque<HtmlFrame>()
    var cursor = 0
    HTML_TAG.findAll(html).forEach { match ->
        if (match.range.first > cursor) {
            appendText(html.substring(cursor, match.range.first))
        }
        val closing = match.groupValues[1] == "/"
        val tag = match.groupValues[2].lowercase()
        val attributes = match.groupValues[3]
        if (closing) closeHtmlTag(tag, frames) else openHtmlTag(tag, attributes, frames)
        cursor = match.range.last + 1
    }
    if (cursor < html.length) appendText(html.substring(cursor))
    // Unclosed inline tags still contribute their format up to the end.
    while (frames.isNotEmpty()) {
        frames.removeLast().closeAt(output.length, spans, links, highlights)
    }
    blockBreak()
}

private fun BodyBuilderV2.openHtmlTag(
    tag: String,
    attributes: String,
    frames: ArrayDeque<HtmlFrame>,
) {
    when (tag) {
        "br" -> newline()
        "img", "source", "track", "wbr" -> Unit
        "hr" -> {
            blockBreak()
            appendRaw("────────")
            blockBreak()
        }

        "p", "div", "section", "article", "header", "footer", "main",
        "figure", "figcaption", "table", "thead", "tbody", "tfoot", "tr",
        "td", "th", "details", "summary",
        -> blockBreak()

        "blockquote" -> {
            blockBreak()
            quoteDepth += 1
        }

        "ul" -> {
            blockBreak()
            orderedLists.add(0)
        }

        "ol" -> {
            blockBreak()
            orderedLists.add(1)
        }

        "li" -> {
            if (!atLineStart) newline()
            val index = orderedLists.lastOrNull()
            if (index == null || index == 0) {
                appendRaw("• ")
            } else {
                appendRaw("$index. ")
                orderedLists[orderedLists.lastIndex] = index + 1
            }
        }

        "pre" -> {
            blockBreak()
            preformatted += 1
            frames.addLast(HtmlFrame(tag, output.length, codeStyle = true))
        }

        "code" -> frames.addLast(HtmlFrame(tag, output.length, codeStyle = true))
        "b", "strong" -> frames.addLast(HtmlFrame(tag, output.length, bold = true))
        "i", "em" -> frames.addLast(HtmlFrame(tag, output.length, italic = true))
        "u" -> frames.addLast(HtmlFrame(tag, output.length, underline = true))
        "s", "del", "strike" -> frames.addLast(HtmlFrame(tag, output.length, strike = true))
        // Revision diffs mark added text with `<ins>`. Keep it readable without a colour: the
        // reading theme owns the palette, so the parser only records "this was underlined".
        "ins" -> frames.addLast(HtmlFrame(tag, output.length, underline = true))
        "h1", "h2", "h3", "h4", "h5", "h6" -> {
            blockBreak()
            frames.addLast(
                HtmlFrame(tag, output.length, headingLevel = tag.drop(1).toIntOrNull() ?: 3),
            )
        }

        "a" -> {
            val href = HREF.find(attributes)?.groupValues?.getOrNull(1).orEmpty()
            frames.addLast(
                HtmlFrame(tag, output.length, link = href.takeIf(String::isNotBlank)),
            )
        }

        // Discourse wraps every match in `<span class="search-highlight">`. It is a range
        // marker, not formatting: the paint colour belongs to the surface that asked for
        // the search, so the parser only records the range.
        "span" -> {
            if (SEARCH_HIGHLIGHT.containsMatchIn(attributes)) {
                frames.addLast(HtmlFrame(tag, output.length, highlight = true))
            }
        }

        else -> Unit
    }
}

private fun BodyBuilderV2.closeHtmlTag(tag: String, frames: ArrayDeque<HtmlFrame>) {
    // List/quote tags have no inline frame; their close must also update the block
    // state, so they cannot fall through to the generic block break.
    when (tag) {
        "li" -> {
            newline()
            return
        }

        "ul", "ol" -> {
            orderedLists.removeLastOrNull()
            blockBreak()
            return
        }

        "blockquote" -> {
            quoteDepth = (quoteDepth - 1).coerceAtLeast(0)
            blockBreak()
            return
        }
    }
    val frameIndex = frames.indexOfLast { it.tag == tag }
    if (frameIndex < 0) {
        if (tag in BLOCK_TAGS) blockBreak()
        return
    }
    // Close inner formatting first so ranges nest correctly.
    while (frames.size > frameIndex + 1) {
        frames.removeLast().closeAt(output.length, spans, links, highlights)
    }
    frames.removeLast().closeAt(output.length, spans, links, highlights)
    when (tag) {
        "p", "div", "section", "article", "header", "footer", "main",
        "figure", "figcaption", "table", "thead", "tbody", "tfoot", "tr",
        "td", "th", "details", "summary", "h1", "h2", "h3", "h4", "h5", "h6",
        -> blockBreak()

        "pre" -> {
            preformatted = (preformatted - 1).coerceAtLeast(0)
            blockBreak()
        }
    }
}

private class HtmlFrame(
    val tag: String,
    val start: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val codeStyle: Boolean = false,
    val headingLevel: Int? = null,
    val link: String? = null,
    val highlight: Boolean = false,
) {
    fun closeAt(
        end: Int,
        spans: MutableList<SpanRunV2>,
        links: MutableList<LinkRunV2>,
        highlights: MutableList<IntRange>,
    ) {
        if (end <= start) return
        if (bold) spans += SpanRunV2(start, end, boldStyleV2())
        if (italic) spans += SpanRunV2(start, end, italicStyleV2())
        if (underline) {
            spans += SpanRunV2(start, end, SpanStyle(textDecoration = TextDecoration.Underline))
        }
        if (strike) spans += SpanRunV2(start, end, strikeStyleV2())
        if (codeStyle) spans += SpanRunV2(start, end, codeStyleV2())
        headingLevel?.let { level -> spans += SpanRunV2(start, end, headingStyleV2(level)) }
        link?.let { url -> links += LinkRunV2(start, end, url) }
        if (highlight) highlights += start until end
    }
}

private val HTML_TAG = Regex("<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9]*)([^>]*)>")
private val HREF = Regex("""href\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
private val SEARCH_HIGHLIGHT = Regex(
    """class\s*=\s*["'][^"']*search-highlight""",
    RegexOption.IGNORE_CASE,
)
private val BLOCK_TAGS = setOf(
    "p", "div", "section", "article", "header", "footer", "main", "figure",
    "figcaption", "table", "thead", "tbody", "tfoot", "tr", "td", "th",
    "blockquote", "ul", "ol", "li", "pre", "hr", "details", "summary",
    "h1", "h2", "h3", "h4", "h5", "h6",
)
