package ai.saniou.coreui.v2.content

/**
 * Inserts one space at CJK ↔ Latin/digit boundaries, the `pangutext` rule the
 * reference applies to post bodies (`CFluxDo/lib/settings/definitions/reading_defs.dart`
 * `displayPanguSpacing`).
 *
 * The transform is a pure function over the body source, applied before
 * [BodyMarkupV2] parses it. Everything that must stay byte-exact is copied
 * verbatim and skipped: fenced code, inline code, HTML tags, URLs, markdown link
 * destinations, `&entity;` references and Tieba emoticons (`#(name)`). That is why
 * a code block or a link is never re-spaced, and why the reader can toggle the
 * setting without changing what is copied from a code sample.
 *
 * Only the script boundary matters, not punctuation: `中文，abc` becomes
 * `中文， abc` (space after the punctuation) because the two characters adjacent to
 * the boundary are `，` and `a`. The function never inserts two spaces in a row and
 * never touches a leading/trailing edge.
 */
fun insertCjkLatinSpacingV2(source: String): String {
    if (source.isEmpty()) return source
    val out = StringBuilder(source.length + 16)
    var i = 0
    while (i < source.length) {
        val protectedEnd = protectedEndV2(source, i)
        if (protectedEnd > i) {
            // A boundary *before* an opaque token is safe to space (the token itself is
            // untouched); a boundary after it is handled by the next iteration.
            val previous = if (out.isEmpty()) null else out[out.length - 1]
            if (previous != null && needsSpaceV2(previous, source[i])) out.append(' ')
            out.append(source, i, protectedEnd)
            i = protectedEnd
            continue
        }
        val current = source[i]
        val previous = if (out.isEmpty()) null else out[out.length - 1]
        if (previous != null && needsSpaceV2(previous, current)) {
            if (previous != ' ' && previous != '\n' && previous != '\t') out.append(' ')
        }
        out.append(current)
        i += 1
    }
    return out.toString()
}

/**
 * End offset (exclusive) of a region starting at [index] that must be copied
 * verbatim, or [index] when the character is ordinary text.
 */
private fun protectedEndV2(source: String, index: Int): Int {
    val c = source[index]
    // Fenced code: ``` or ~~~ runs copy until the matching closing run.
    if ((c == '`' || c == '~') && index + 2 < source.length &&
        source[index + 1] == c && source[index + 2] == c
    ) {
        val marker = source.substring(index, index + 3)
        val close = source.indexOf(marker, index + 3)
        return if (close < 0) source.length else close + 3
    }
    // Inline code: one or two backticks; longer runs are handled as literal text.
    if (c == '`') {
        var run = 1
        while (index + run < source.length && source[index + run] == '`') run += 1
        if (run in 1..2) {
            val marker = "`".repeat(run)
            val close = source.indexOf(marker, index + run)
            if (close >= 0) return close + run
        }
        return index
    }
    // HTML tag (including an attribute URL: the whole tag is opaque).
    if (c == '<') {
        val close = source.indexOf('>', index + 1)
        if (close > index) return close + 1
        return index
    }
    // Absolute URL.
    if (c == 'h' && (source.startsWith("http://", index) || source.startsWith("https://", index))) {
        var end = index
        while (end < source.length &&
            !source[end].isWhitespace() &&
            source[end] !in "<>\"'"
        ) {
            end += 1
        }
        return end
    }
    // Markdown link destination `](…)`: the parentheses content is a URL/path.
    if (c == ']' && index + 1 < source.length && source[index + 1] == '(') {
        val close = source.indexOf(')', index + 2)
        if (close > index) return close + 1
        return index
    }
    if (c == '&') {
        val close = source.indexOf(';', index + 1)
        if (close in (index + 2)..(index + 12)) {
            val entity = source.substring(index + 1, close)
            if (entity.all { it.isLetterOrDigit() || it == '#' }) return close + 1
        }
        return index
    }
    // Tieba emoticon `#(name)`.
    if (c == '#' && index + 1 < source.length && source[index + 1] == '(') {
        val close = source.indexOf(')', index + 2)
        if (close in (index + 2)..(index + 14)) return close + 1
        return index
    }
    return index
}

private fun needsSpaceV2(left: Char, right: Char): Boolean =
    (isCjkV2(left) && isLatinOrDigitV2(right)) ||
        (isLatinOrDigitV2(left) && isCjkV2(right))

private fun isLatinOrDigitV2(c: Char): Boolean =
    c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9'

private fun isCjkV2(c: Char): Boolean = when (c) {
    in '\u2E80'..'\u2FFF' -> true
    in '\u3040'..'\u30FF' -> true
    in '\u3400'..'\u4DBF' -> true
    in '\u4E00'..'\u9FFF' -> true
    in '\uAC00'..'\uD7AF' -> true
    in '\uF900'..'\uFAFF' -> true
    else -> false
}
