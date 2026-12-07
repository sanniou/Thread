package ai.saniou.thread.v2.compose

import androidx.compose.runtime.Immutable

/** One restorable point of the composer buffer: the text and the caret that came with it. */
@Immutable
data class ComposerSnapshotV2(val text: String, val selection: ComposerSelectionV2)

/** Undo steps kept per composer; older steps are dropped, never silently merged. */
const val COMPOSER_HISTORY_LIMIT_V2: Int = 100

/**
 * How long a run of character typing keeps folding into the same undo step.
 *
 * Typing a sentence is one `Ctrl/Cmd+Z`, not forty: every keystroke inside this window
 * replaces the step on top instead of pushing a new one. A pause longer than the window (or
 * any non-typing edit: a tool, a paste, a cut, a caret jump) opens the next step.
 */
const val COMPOSER_HISTORY_BURST_MS_V2: Long = 700L

/**
 * A bounded undo/redo stack over the composer's text state.
 *
 * Pure Kotlin with an explicit clock so the burst rule is testable without a composition or
 * a real `System.currentTimeMillis`. Entries are *pre-edit* snapshots: [undo] returns what
 * the buffer looked like before the step, and [record] stores the same shape.
 *
 * Why not per keystroke: the audit row asks for a coalescing history ("coalescing by typing
 * burst rather than per keystroke") — per-keystroke undo is unusable in a 3000-character post.
 */
class ComposerHistoryV2(private val limit: Int = COMPOSER_HISTORY_LIMIT_V2) {
    private val undoStack = ArrayDeque<ComposerSnapshotV2>()
    private val redoStack = ArrayDeque<ComposerSnapshotV2>()

    private var lastEditAtMs: Long = 0L

    /** The step on top came from character typing and may absorb the next keystroke. */
    private var burstOpen: Boolean = false

    val undoDepth: Int get() = undoStack.size

    val redoDepth: Int get() = redoStack.size

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /**
     * Records [before] as a restorable step unless it equals [after].
     *
     * [typing] marks a character-level edit; when the previous step was also typing and the
     * gap is inside [burstMs] the new edit folds into it, so one undo returns to the text the
     * user started typing from.
     */
    fun record(
        before: ComposerSnapshotV2,
        after: ComposerSnapshotV2,
        typing: Boolean,
        nowMs: Long,
        burstMs: Long = COMPOSER_HISTORY_BURST_MS_V2,
    ) {
        if (before == after) return
        redoStack.clear()
        val folds = typing && burstOpen && nowMs - lastEditAtMs <= burstMs
        if (folds) {
            // Same step: the stack already holds the state this burst started from.
            lastEditAtMs = nowMs
            return
        }
        undoStack.addLast(before)
        while (undoStack.size > limit) undoStack.removeFirst()
        burstOpen = typing
        lastEditAtMs = nowMs
    }

    /** Returns the state to restore, or null when there is nothing to undo. */
    fun undo(current: ComposerSnapshotV2): ComposerSnapshotV2? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        closeBurst()
        return previous
    }

    /** Returns the state to restore, or null when there is nothing to redo. */
    fun redo(current: ComposerSnapshotV2): ComposerSnapshotV2? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        closeBurst()
        return next
    }

    /**
     * Ends the typing burst without touching the stacks.
     *
     * Called on a caret jump: the next keystroke starts its own step instead of folding into
     * text the reader has visibly moved away from.
     */
    fun closeBurst() {
        burstOpen = false
        lastEditAtMs = 0L
    }

    /**
     * Forgets every step.
     *
     * An external replacement (the 编辑 prefill, a restored draft, the reducer clearing the
     * buffer) is not something the reader typed, so undoing back into it would resurrect text
     * the composer never had on screen.
     */
    fun clear() {
        undoStack.clear()
        redoStack.clear()
        closeBurst()
    }
}
