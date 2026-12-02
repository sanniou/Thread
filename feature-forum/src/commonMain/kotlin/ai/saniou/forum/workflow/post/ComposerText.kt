package ai.saniou.forum.workflow.post

/**
 * The composer's editable value: [text] plus the selected range.
 *
 * The reducer and [PostUiState] stay free of Compose, so the composer models its input with this
 * small value type; only the screen converts it to a Compose text field at the boundary.
 *
 * Instances always satisfy the invariants below because they can only be created through [of],
 * which clamps. The reducer therefore never re-validates a selection:
 * - [selectionStart] and [selectionEnd] are inside `0..text.length`;
 * - a reversed selection (`selectionStart > selectionEnd`) is preserved, matching the previous
 *   `TextRange` behavior; read the selected range through [selectionMin]/[selectionMax].
 */
class ComposerText private constructor(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
) {
    /** Inclusive start of the selected range. */
    val selectionMin: Int get() = minOf(selectionStart, selectionEnd)

    /** Exclusive end of the selected range. */
    val selectionMax: Int get() = maxOf(selectionStart, selectionEnd)

    /** Whether the selection is a caret (no selected characters). */
    val isCollapsed: Boolean get() = selectionStart == selectionEnd

    /** Caret position: the active selection edge, like `TextRange.end`. */
    val cursor: Int get() = selectionEnd

    /** Same text with the selection replaced by [start]..[end]; both edges are clamped. */
    fun select(start: Int, end: Int = start): ComposerText = of(text, start, end)

    /** Collapses the selection at [offset] (clamped). */
    fun moveCursorTo(offset: Int): ComposerText = of(text, offset, offset)

    /** Replaces the text and collapses the caret at the end, like a text-field edit. */
    fun withText(newText: String): ComposerText = of(newText)

    /** Replaces the selected range with [replacement] and puts the caret right after it. */
    fun replaceSelection(replacement: String): ComposerText {
        val start = selectionMin
        val updated = text.replaceRange(start, selectionMax, replacement)
        val caret = start + replacement.length
        return of(updated, caret, caret)
    }

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is ComposerText &&
                text == other.text &&
                selectionStart == other.selectionStart &&
                selectionEnd == other.selectionEnd
            )

    override fun hashCode(): Int {
        var result = text.hashCode()
        result = 31 * result + selectionStart
        result = 31 * result + selectionEnd
        return result
    }

    override fun toString(): String =
        "ComposerText(text=$text, selection=$selectionStart..$selectionEnd)"

    companion object {
        /** Empty composer with the caret at the start. */
        val Empty = ComposerText("", 0, 0)

        /**
         * Creates a value, clamping both selection edges into `0..text.length`.
         *
         * Defaults put the caret at the end of [text]; pass [selectionEnd] for a range or a
         * reversed selection.
         */
        fun of(
            text: String,
            selectionStart: Int = text.length,
            selectionEnd: Int = selectionStart,
        ): ComposerText = ComposerText(
            text = text,
            selectionStart = selectionStart.coerceIn(0, text.length),
            selectionEnd = selectionEnd.coerceIn(0, text.length),
        )
    }
}
