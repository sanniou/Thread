package ai.saniou.coreui.v2.content

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Mutable text buffer shared by the HTML and Markdown branches of [BodyMarkupV2].
 *
 * It owns paragraph breaks, line prefixes (quotes/lists), preformatted whitespace and
 * span/link ranges; branch-specific parsing lives in `BodyHtmlV2.kt` and
 * `BodyMarkdownV2.kt`.
 */
internal class BodyBuilderV2 {
    internal val output = StringBuilder()
    internal val spans = mutableListOf<SpanRunV2>()
    internal val links = mutableListOf<LinkRunV2>()

    /**
     * Ranges the payload itself marked as a match (`<span class="search-highlight">`).
     *
     * Kept separate from [spans] because the paint style is a caller token: the reading
     * surface has no highlight, only a search result does, and the parser must not decide
     * which colour a hit gets.
     */
    internal val highlights = mutableListOf<IntRange>()
    internal var linePrefix: String = ""
    internal var atLineStart: Boolean = true
    internal var preformatted: Int = 0
    internal var quoteDepth: Int = 0
    internal val orderedLists = mutableListOf<Int>()

    fun appendText(raw: String) {
        if (raw.isEmpty()) return
        val decoded = raw.decodeEntities()
        val text = if (preformatted > 0) decoded else decoded.replace(WHITESPACE, " ")
        if (text.all { it == ' ' }) {
            if (!atLineStart && !endsWithSpaceOrNewline()) appendRaw(" ")
            return
        }
        var value = text
        if (atLineStart) value = value.trimStart()
        if (value.endsWith(' ') && endsWithNewline()) value = value.trimEnd()
        if (value.isEmpty()) return
        startLineIfNeeded()
        appendRaw(value)
    }

    fun startLineIfNeeded() {
        if (!atLineStart) return
        if (quoteDepth > 0) {
            appendRaw("│ ".repeat(quoteDepth))
        } else if (linePrefix.isNotEmpty()) {
            appendRaw(linePrefix)
        }
        atLineStart = false
    }

    fun newline() {
        trimTrailingSpaces()
        appendRaw("\n")
        atLineStart = true
    }

    fun blockBreak() {
        trimTrailingSpaces()
        if (output.isEmpty()) return
        when (output.takeLastWhile { it == '\n' }.length) {
            0 -> appendRaw("\n\n")
            1 -> appendRaw("\n")
            else -> Unit
        }
        atLineStart = true
    }

    fun appendRaw(value: String) {
        output.append(value)
        if (value.isNotEmpty()) atLineStart = value.endsWith('\n')
    }

    fun endsWithNewline(): Boolean = output.isNotEmpty() && output.last() == '\n'

    /**
     * @param highlightStyle paint for server-marked and term matches; null keeps the text
     *   plain (the reading surface, the composer preview) so highlighting is opt-in.
     * @param highlightTerms literal query terms to mark when the payload carries no markup.
     *   Tieba returns plain text, so without this a search hit could not show what matched.
     */
    fun build(
        highlightStyle: SpanStyle? = null,
        highlightTerms: List<String> = emptyList(),
    ): AnnotatedString {
        var text = output.toString()
        while (text.startsWith('\n')) text = text.drop(1)
        while (text.endsWith('\n')) text = text.dropLast(1)
        text = text.replace(BLANK_LINES, "\n\n")
        return buildAnnotatedString {
            append(text)
            spans.forEach { run ->
                val end = run.end.coerceAtMost(text.length)
                if (run.start < end) addStyle(run.style, run.start, end)
            }
            links.forEach { run ->
                val end = run.end.coerceAtMost(text.length)
                if (run.start < end) addLink(LinkAnnotation.Url(run.url), run.start, end)
            }
            if (highlightStyle != null) {
                highlights.forEach { range ->
                    val end = range.last.coerceAtMost(text.length - 1)
                    if (range.first < end) addStyle(highlightStyle, range.first, end + 1)
                }
                termRanges(text, highlightTerms).forEach { range ->
                    addStyle(highlightStyle, range.first, range.last + 1)
                }
            }
        }
    }

    private fun trimTrailingSpaces() {
        while (output.isNotEmpty() && output.last() == ' ') output.deleteAt(output.lastIndex)
    }

    private fun endsWithSpaceOrNewline(): Boolean =
        output.isNotEmpty() && (output.last() == ' ' || output.last() == '\n')

    private fun String.decodeEntities(): String {
        if ('&' !in this) return this
        return ENTITY.replace(this) { match ->
            when (val entity = match.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos", "#39" -> "'"
                "nbsp", "#160" -> " "
                "mdash", "#8212" -> "—"
                "ndash", "#8211" -> "–"
                "hellip", "#8230" -> "…"
                else -> when {
                    entity.startsWith("#x") || entity.startsWith("#X") ->
                        entity.drop(2).toIntOrNull(16)
                            ?.takeIf { it in 0..0x10FFFF }
                            ?.let { code -> code.toChar().toString() }
                            ?: match.value

                    entity.startsWith("#") ->
                        entity.drop(1).toIntOrNull()
                            ?.takeIf { it in 0..0x10FFFF }
                            ?.let { code -> code.toChar().toString() }
                            ?: match.value

                    else -> match.value
                }
            }
        }
    }

    private companion object {
        val WHITESPACE = Regex("[ \\t\\r\\n]+")
        val BLANK_LINES = Regex("\n{3,}")
        val ENTITY = Regex("&([#a-zA-Z0-9]+);")
    }
}

/**
 * Literal occurrences of the query terms, used when the payload is plain text.
 *
 * Only terms of at least [MIN_HIGHLIGHT_TERM] characters are marked (a one-letter needle
 * would light up half the row), matching is case-insensitive, and the total is capped so a
 * pathological query cannot produce thousands of ranges.
 */
private fun termRanges(text: String, terms: List<String>): List<IntRange> {
    val needles = terms
        .map { it.trim() }
        .filter { it.length >= MIN_HIGHLIGHT_TERM }
        .distinctBy { it.lowercase() }
    if (needles.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    for (needle in needles) {
        var from = 0
        while (ranges.size < MAX_HIGHLIGHT_RANGES) {
            val at = text.indexOf(needle, startIndex = from, ignoreCase = true)
            if (at < 0) break
            ranges += at until (at + needle.length)
            from = at + needle.length
        }
    }
    return ranges.sortedBy { it.first }
}

private const val MIN_HIGHLIGHT_TERM = 2
private const val MAX_HIGHLIGHT_RANGES = 200

internal data class SpanRunV2(val start: Int, val end: Int, val style: SpanStyle)

internal data class LinkRunV2(val start: Int, val end: Int, val url: String)
