package ai.saniou.thread.feature.block

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap

/**
 * The one reveal state of a page.
 *
 * A blocked row is never destroyed by the reader's rules: it keeps its place and prints a
 * placeholder. Revealing is therefore a pure presentation decision, which is why this holder
 * lives beside the page instead of inside a reducer — the same instance drives the row
 * placeholders and the page-level "已屏蔽 N 条" banner, so tapping the banner and tapping one
 * row agree by construction.
 *
 * [revealAll] is the banner toggle; [revealed] holds the rows revealed one by one. Both are
 * snapshots state, so a reveal repaints without a reload and without touching the data layer.
 */
@Stable
class BlockReveal {
    var revealAll by mutableStateOf(false)
        private set

    private val revealed: SnapshotStateMap<String, Boolean> = mutableStateMapOf()

    /** True when [rowId]'s hidden content may be laid out. */
    fun isRevealed(rowId: String): Boolean = revealAll || revealed[rowId] == true

    fun reveal(rowId: String) {
        revealed[rowId] = true
    }

    fun hide(rowId: String) {
        revealed.remove(rowId)
    }

    /** Per-row toggle used by the placeholder's own button. */
    fun toggle(rowId: String) {
        if (isRevealed(rowId)) hide(rowId) else reveal(rowId)
    }

    /** Banner toggle: reveal (or re-hide) every blocked row on the page at once. */
    fun toggleAll() {
        revealAll = !revealAll
        revealed.clear()
    }
}

/**
 * The page's reveal state.
 *
 * A page provides one instance; rows read it so per-row reveal and reveal-all are the same
 * decision. A row rendered outside a page (a preview, a test) still gets its own fallback, so
 * nothing crashes on a missing provider.
 */
val LocalBlockReveal = compositionLocalOf<BlockReveal?> { null }

@Composable
fun rememberBlockReveal(): BlockReveal = remember { BlockReveal() }

/** The page-level holder plus the provider; call once at the top of a page. */
@Composable
fun ProvideBlockReveal(
    reveal: BlockReveal = rememberBlockReveal(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBlockReveal provides reveal) { content() }
}

/** The reveal state a row must use: the page's when provided, else a private fallback. */
@Composable
fun rowBlockReveal(): BlockReveal = LocalBlockReveal.current ?: rememberBlockReveal()

/**
 * The persisted hide mode, provided once by the app root.
 *
 * It is a preference, not page state: the reader sets it in Settings and every surface obeys it.
 * A composition local keeps it out of every reducer and every state object, so adding the mode
 * did not change a single page's state shape.
 */
val LocalBlockHideMode = compositionLocalOf { ai.saniou.thread.domain.model.block.BlockHideMode.TIP }
