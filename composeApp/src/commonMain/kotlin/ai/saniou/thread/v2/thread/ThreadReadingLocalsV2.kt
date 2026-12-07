package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/**
 * What a post row may do beyond its own actions, provided by the reading page.
 *
 * A composition local instead of four new parameters on [ThreadPostItemV2]: the tree view and
 * the flat stream both render rows, and threading the same lambdas through both would be a
 * drift risk. The defaults are deliberate no-ops, so a preview or a test that composes a row
 * without a reading page still renders.
 */
@Immutable
class ThreadReadingActionsV2(
    /** Immersive mode: hide avatars/metadata and present only the OP author. */
    val immersive: Boolean = false,
    /** Jump to a floor named by an in-body `>>No.N` reference. */
    val quoteRefJump: (Long) -> Unit = {},
    val openNestedSheet: (ThreadPostV2) -> Unit = {},
    /** True when a real nested sheet exists (the row hides the entry otherwise). */
    val nestedSheetAvailable: Boolean = false,
    val openRevisions: (ThreadPostV2) -> Unit = {},
    /** The heading the TOC just asked for; the OP body marks its text. */
    val headingFocus: ThreadHeadingFocusV2? = null,
    /**
     * Reading-scoped body size (A−/A+ in the filter bar).
     *
     * It travels through the same local as the other reading tools so the tree and the flat
     * stream cannot drift: both render post bodies, both read this one value.
     */
    val bodyScale: ThreadReadingTypeScaleV2 = ThreadReadingTypeScaleV2(),
)

val LocalThreadReadingV2 = compositionLocalOf { ThreadReadingActionsV2() }
