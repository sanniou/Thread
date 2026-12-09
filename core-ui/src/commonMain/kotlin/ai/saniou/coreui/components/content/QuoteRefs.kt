package ai.saniou.coreui.components.content

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles

/**
 * In-body floor references (`>>No.12`, `>>#12`, `>>12`).
 *
 * Tieba and NMB both write a quote reference into the body text instead of a structured quote
 * block; the reading surface turns the reference into a chip that jumps to the floor. The
 * grammar is deliberately narrow: a bare `12楼` is ordinary prose and must not become a link.
 *
 * The function works on the **already parsed** text so the reference is styled by the same
 * parser that rendered the body (a second parser would drift on entities and whitespace).
 */
private val QUOTE_REF = Regex(""">>\s*(?:No\.?|#)?\s*(\d{1,9})""")

fun AnnotatedString.withQuoteRefs(
    style: SpanStyle,
    onQuoteRef: (Long) -> Unit,
): AnnotatedString {
    if (">>" !in text) return this
    val matches = QUOTE_REF.findAll(text).mapNotNull { match ->
        val floor = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        match.range to floor
    }.toList()
    if (matches.isEmpty()) return this
    val linkStyles = TextLinkStyles(style = style)
    val builder = AnnotatedString.Builder(this)
    matches.forEach { (range, floor) ->
        val end = range.last + 1
        builder.addStyle(style, range.first, end)
        builder.addLink(
            LinkAnnotation.Clickable(
                tag = "quote-ref:$floor",
                styles = linkStyles,
                linkInteractionListener = { onQuoteRef(floor) },
            ),
            range.first,
            end,
        )
    }
    return builder.toAnnotatedString()
}

/**
 * Marks [needle]'s first occurrence with [style] — the TOC's "you are here" marker.
 *
 * Returns the input unchanged when the heading text is not in the rendered body (a heading
 * that only existed inside a collapsed spoiler, for example), so a stale request can never
 * paint an arbitrary range.
 */
fun AnnotatedString.withHeadingMarker(
    needle: String,
    style: SpanStyle,
): AnnotatedString {
    val trimmed = needle.trim()
    if (trimmed.isEmpty()) return this
    val index = text.indexOf(trimmed, ignoreCase = true)
    if (index < 0) return this
    val builder = AnnotatedString.Builder(this)
    builder.addStyle(style, index, index + trimmed.length)
    return builder.toAnnotatedString()
}
