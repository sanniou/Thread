package ai.saniou.thread.v2.compose

import androidx.compose.runtime.Immutable

/**
 * A caret or a selection in the composer buffer.
 *
 * Deliberately independent of `androidx.compose.ui.text.TextRange` so the insertion rules are
 * pure Kotlin and unit-testable without a composition. [start] may be greater than [end]
 * (a backwards drag); every operation normalizes first.
 */
@Immutable
data class ComposerSelectionV2(val start: Int, val end: Int = start) {
    val normalizedStart: Int get() = minOf(start, end)

    val normalizedEnd: Int get() = maxOf(start, end)

    val isCollapsed: Boolean get() = normalizedStart == normalizedEnd

    /** Clamps both ends into `0..length`, preserving order. */
    fun coerceIn(length: Int): ComposerSelectionV2 {
        val safeLength = length.coerceAtLeast(0)
        return ComposerSelectionV2(
            start = start.coerceIn(0, safeLength),
            end = end.coerceIn(0, safeLength),
        )
    }

    companion object {
        val Empty: ComposerSelectionV2 = ComposerSelectionV2(0, 0)

        fun caret(offset: Int): ComposerSelectionV2 = ComposerSelectionV2(offset, offset)
    }
}

/** The buffer and the caret after one insertion. */
@Immutable
data class ComposerTextEditV2(val text: String, val selection: ComposerSelectionV2)

/**
 * Inserts [snippet] at the caret (or replaces the selection).
 *
 * This is the one insertion rule every tool uses: emoticons, mentions, hashtags, phrases,
 * dice and block templates all call it, so the toolbar acts on the real field instead of a
 * shadow copy.
 */
fun composerInsertV2(
    text: String,
    selection: ComposerSelectionV2,
    snippet: String,
): ComposerTextEditV2 {
    val range = selection.coerceIn(text.length)
    val start = range.normalizedStart
    val end = range.normalizedEnd
    val next = text.substring(0, start) + snippet + text.substring(end)
    return ComposerTextEditV2(next, ComposerSelectionV2.caret(start + snippet.length))
}

/**
 * Wraps the selection with [before]/[after].
 *
 * With a selection the wrapped text stays selected (so a second tool can wrap it again);
 * with a caret the [placeholder] is inserted and selected, so typing replaces it instead of
 * leaving the example text in the post.
 */
fun composerWrapV2(
    text: String,
    selection: ComposerSelectionV2,
    before: String,
    after: String,
    placeholder: String = "",
): ComposerTextEditV2 {
    val range = selection.coerceIn(text.length)
    val start = range.normalizedStart
    val end = range.normalizedEnd
    val selected = text.substring(start, end)
    val body = selected.ifEmpty { placeholder }
    val next = text.substring(0, start) + before + body + after + text.substring(end)
    val bodyStart = start + before.length
    return ComposerTextEditV2(
        text = next,
        selection = ComposerSelectionV2(bodyStart, bodyStart + body.length),
    )
}

/**
 * Prefixes every line the selection touches.
 *
 * `> ` for a quote and `- ` for a list are line grammars, so they must be applied per line,
 * not once at the caret. Already-prefixed lines are left alone, which makes the button
 * idempotent instead of stacking `> > >`.
 */
fun composerPrefixLinesV2(
    text: String,
    selection: ComposerSelectionV2,
    prefix: String,
    skipWhenPrefixed: Boolean = true,
): ComposerTextEditV2 {
    if (prefix.isEmpty()) return ComposerTextEditV2(text, selection.coerceIn(text.length))
    val range = selection.coerceIn(text.length)
    val caret = range.normalizedStart
    val lineStart = composerLineStartV2(text, caret)
    val lineEnd = composerLineEndV2(text, range.normalizedEnd)
    val lines = text.substring(lineStart, lineEnd).split('\n')
    val rewritten = lines.joinToString("\n") { line ->
        if (skipWhenPrefixed && line.startsWith(prefix)) line else prefix + line
    }
    val next = text.substring(0, lineStart) + rewritten + text.substring(lineEnd)
    return ComposerTextEditV2(
        text = next,
        // The rewritten lines stay selected: a second toggle (unquote) would act on the
        // same range instead of collapsing to a stale offset.
        selection = ComposerSelectionV2(lineStart, lineStart + rewritten.length),
    )
}

/**
 * Inserts a multi-line block on its own paragraph.
 *
 * The block template marks the caret with NUL (never published): the marker is removed and
 * the caret lands where it was. Blank lines around the block are added only when missing, so
 * inserting a table twice does not accumulate empty paragraphs.
 */
fun composerInsertBlockV2(
    text: String,
    selection: ComposerSelectionV2,
    block: String,
): ComposerTextEditV2 {
    val range = selection.coerceIn(text.length)
    val caret = range.normalizedStart
    val body = block.replace(CARET_MARKER, "")
    val caretInBlock = block.indexOf(CARET_MARKER).let { if (it < 0) body.length else it }

    val beforeText = text.substring(0, range.normalizedStart)
    val afterText = text.substring(range.normalizedEnd)
    val prefix = when {
        beforeText.isEmpty() || beforeText.endsWith("\n\n") -> ""
        beforeText.endsWith("\n") -> "\n"
        else -> "\n\n"
    }
    val suffix = when {
        afterText.isEmpty() -> ""
        afterText.startsWith("\n\n") -> ""
        afterText.startsWith("\n") -> "\n"
        else -> "\n\n"
    }
    val inserted = prefix + body + suffix
    val next = beforeText + inserted + afterText
    val caretOffset = range.normalizedStart + prefix.length + caretInBlock
    return ComposerTextEditV2(next, ComposerSelectionV2.caret(caretOffset))
}

/** Offset of the first character of the line containing [offset]. */
fun composerLineStartV2(text: String, offset: Int): Int {
    val safe = offset.coerceIn(0, text.length)
    val newline = text.lastIndexOf('\n', (safe - 1).coerceAtLeast(0))
    return if (safe == 0 || newline < 0) 0 else newline + 1
}

/** Offset just past the last character of the line containing [offset] (newline excluded). */
fun composerLineEndV2(text: String, offset: Int): Int {
    val safe = offset.coerceIn(0, text.length)
    val newline = text.indexOf('\n', safe)
    return if (newline < 0) text.length else newline
}

/** The paragraph the caret sits in, trimmed; used to decide whether a block needs spacing. */
fun composerParagraphAtV2(text: String, selection: ComposerSelectionV2): String {
    val range = selection.coerceIn(text.length)
    val start = composerLineStartV2(text, range.normalizedStart)
    val end = composerLineEndV2(text, range.normalizedEnd)
    return text.substring(start, end)
}

/** True when the buffer ends inside an unclosed `[`/`(` token; drives autocomplete. */
fun composerTriggerCharV2(text: String, caret: Int): Char? {
    if (caret <= 0 || caret > text.length) return null
    val char = text[caret - 1]
    return if (char == '@' || char == '#') char else null
}

/**
 * The query after an `@`/`#` trigger, or null when the caret is not inside one.
 *
 * The trigger must start a token (start of buffer or after whitespace), which is what stops
 * an email address or a URL fragment from opening the mention picker.
 */
fun composerTriggerQueryV2(text: String, caret: Int): ComposerTriggerV2? {
    if (caret <= 0 || caret > text.length) return null
    var index = caret - 1
    while (index >= 0 && !text[index].isWhitespace()) {
        val char = text[index]
        if (char == '@' || char == '#') {
            val startsToken = index == 0 || text[index - 1].isWhitespace()
            if (!startsToken) return null
            val query = text.substring(index + 1, caret)
            if (query.any { it.isWhitespace() }) return null
            return ComposerTriggerV2(char, query, index)
        }
        index -= 1
    }
    return null
}

/** One open autocomplete token: which grammar and what has been typed after it. */
@Immutable
data class ComposerTriggerV2(val trigger: Char, val query: String, val start: Int) {
    val isMention: Boolean get() = trigger == '@'

    val isHashtag: Boolean get() = trigger == '#'
}

/** Replaces the open `@query`/`#query` token with [replacement], caret after it. */
fun composerReplaceTriggerV2(
    text: String,
    caret: Int,
    replacement: String,
): ComposerTextEditV2 {
    val trigger = composerTriggerQueryV2(text, caret) ?: return composerInsertV2(
        text,
        ComposerSelectionV2.caret(caret),
        replacement,
    )
    val start = trigger.start
    val next = text.substring(0, start) + replacement + text.substring(caret.coerceIn(0, text.length))
    return ComposerTextEditV2(next, ComposerSelectionV2.caret(start + replacement.length))
}


/**
 * The four carets the composer's cursor pad moves.
 *
 * [Left]/[Right] step one *character* (a surrogate pair such as an emoji is one character),
 * [Up]/[Down] step one line and keep the column, which is what a keyboard's arrow keys do.
 * A non-collapsed selection collapses to its own edge before the step.
 */
enum class ComposerCaretMoveV2 { Left, Right, Up, Down }

/**
 * Applies one cursor-pad step to the real caret.
 *
 * Pure so the button can be proven to move `TextFieldValue.selection` itself: a surface that
 * re-rendered the text instead of moving the caret would fail these cases.
 */
fun composerMoveCaretV2(
    text: String,
    selection: ComposerSelectionV2,
    move: ComposerCaretMoveV2,
): ComposerSelectionV2 {
    val range = selection.coerceIn(text.length)
    return when (move) {
        ComposerCaretMoveV2.Left -> ComposerSelectionV2.caret(
            if (range.isCollapsed) composerStepLeftV2(text, range.normalizedStart) else range.normalizedStart,
        )

        ComposerCaretMoveV2.Right -> ComposerSelectionV2.caret(
            if (range.isCollapsed) composerStepRightV2(text, range.normalizedEnd) else range.normalizedEnd,
        )

        ComposerCaretMoveV2.Up -> ComposerSelectionV2.caret(
            composerCaretVerticalV2(text, range.normalizedStart, -1),
        )

        ComposerCaretMoveV2.Down -> ComposerSelectionV2.caret(
            composerCaretVerticalV2(text, range.normalizedStart, +1),
        )
    }
}

/** Text inside the selection; empty for a caret. */
fun composerSelectedTextV2(text: String, selection: ComposerSelectionV2): String {
    val range = selection.coerceIn(text.length)
    return if (range.isCollapsed) "" else text.substring(range.normalizedStart, range.normalizedEnd)
}

/**
 * 剪切: the removed text plus the buffer that results from deleting it.
 *
 * Returns null for a caret, because cutting "nothing" would copy the whole word or the whole
 * body — the reference deliberately disables 剪切/复制 without a selection
 * (`CFluxDo/lib/widgets/markdown_editor/content_actions_button.dart:13,35`).
 */
@Immutable
data class ComposerCutV2(val removed: String, val edit: ComposerTextEditV2)

fun composerCutV2(text: String, selection: ComposerSelectionV2): ComposerCutV2? {
    val range = selection.coerceIn(text.length)
    if (range.isCollapsed) return null
    return ComposerCutV2(
        removed = text.substring(range.normalizedStart, range.normalizedEnd),
        edit = composerInsertV2(text, range, ""),
    )
}

/**
 * 标题 1–4: sets the heading level of every line the selection touches.
 *
 * The existing marker is replaced instead of stacked, so 标题 1 → 标题 3 is one line with
 * `### ` and not `## # ### `. The chord and the H button share this function — there is no
 * second heading path.
 */
fun composerSetHeadingV2(
    text: String,
    selection: ComposerSelectionV2,
    level: Int,
): ComposerTextEditV2 {
    val clamped = level.coerceIn(1, 6)
    val range = selection.coerceIn(text.length)
    val lineStart = composerLineStartV2(text, range.normalizedStart)
    val lineEnd = composerLineEndV2(text, range.normalizedEnd)
    val marker = "#".repeat(clamped) + " "
    val rewritten = text.substring(lineStart, lineEnd).split('\n').joinToString("\n") { line ->
        marker + composerStripHeadingV2(line)
    }
    return ComposerTextEditV2(
        text = text.substring(0, lineStart) + rewritten + text.substring(lineEnd),
        selection = ComposerSelectionV2(lineStart, lineStart + rewritten.length),
    )
}

/** A line without its existing `#… # ` marker; a `#标签` without the space is left alone. */
private fun composerStripHeadingV2(line: String): String {
    val body = line.trimStart()
    var index = 0
    while (index < body.length && body[index] == '#') index += 1
    if (index !in 1..6 || index >= body.length || body[index] != ' ') return body
    return body.substring(index + 1).trimStart()
}

/** One character to the left; a surrogate pair moves as one character. */
private fun composerStepLeftV2(text: String, offset: Int): Int {
    if (offset <= 0) return 0
    val low = text[offset - 1]
    return if (low.isLowSurrogate() && offset >= 2 && text[offset - 2].isHighSurrogate()) {
        offset - 2
    } else {
        offset - 1
    }
}

/** One character to the right; a surrogate pair moves as one character. */
private fun composerStepRightV2(text: String, offset: Int): Int {
    if (offset >= text.length) return text.length
    val high = text[offset]
    return if (high.isHighSurrogate() && offset + 1 < text.length && text[offset + 1].isLowSurrogate()) {
        offset + 2
    } else {
        offset + 1
    }
}

/**
 * One line up ([delta] < 0) or down, keeping the column where the next line is long enough.
 *
 * At the first/last line the caret does not move at all instead of jumping to the buffer end —
 * a pad that teleports would be worse than a pad that refuses.
 */
private fun composerCaretVerticalV2(text: String, caret: Int, delta: Int): Int {
    val lineStart = composerLineStartV2(text, caret)
    val column = caret - lineStart
    if (delta < 0) {
        if (lineStart == 0) return caret
        val previousEnd = lineStart - 1
        val previousStart = composerLineStartV2(text, previousEnd)
        return previousStart + column.coerceAtMost(previousEnd - previousStart)
    }
    val lineEnd = composerLineEndV2(text, caret)
    if (lineEnd >= text.length) return caret
    val nextStart = lineEnd + 1
    val nextEnd = composerLineEndV2(text, nextStart)
    return nextStart + column.coerceAtMost(nextEnd - nextStart)
}

private const val CARET_MARKER = "\u0000"
