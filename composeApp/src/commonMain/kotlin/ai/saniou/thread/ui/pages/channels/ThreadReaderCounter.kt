package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Compact `12 / 38` current floor over its declared total, or `3/52` on a source whose
 * replies have no floor (NMB). The pill slot is ~36dp wide, so no `页` suffix is drawn;
 * [readerCounterDescription] carries the full wording for talkback/tooltip. The label
 * never prints a post id as a number.
 */
internal val CounterColumnWidth = 64.dp

internal fun readerCounterLabel(state: ThreadState, currentPost: ThreadPost?): String? =
    if (state.identity == PostIdentity.ThreadNo) {
        val page = state.pageIndex ?: return null
        state.totalPages?.takeIf { it > 0 }?.let { "$page/$it" } ?: "$page"
    } else {
        val floor = currentPost?.floor?.takeIf { it > 0 } ?: return null
        state.totalFloors?.let { "$floor / $it" } ?: "$floor"
    }

/** Full spoken wording of [readerCounterLabel]; the pill prints the compact form. */
internal fun readerCounterDescription(state: ThreadState, currentPost: ThreadPost?): String? =
    if (state.identity == PostIdentity.ThreadNo) {
        val page = state.pageIndex ?: return null
        state.totalPages?.takeIf { it > 0 }?.let { "第 $page 页，共 $it 页" } ?: "第 $page 页"
    } else {
        val floor = currentPost?.floor?.takeIf { it > 0 } ?: return null
        state.totalFloors?.let { "第 $floor 楼，共 $it 楼" } ?: "第 $floor 楼"
    }

@Composable
internal fun FloorCounterPill(
    state: ThreadState,
    currentPost: ThreadPost?,
    modifier: Modifier = Modifier,
    /** Opens the jump dialog; null keeps the pill a label. */
    onOpen: (() -> Unit)? = null,
) {
    val label = readerCounterLabel(state, currentPost) ?: return
    val description = readerCounterDescription(state, currentPost) ?: label
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    BasicText(
        text = label,
        style = typography.meta.copy(
            color = colors.inkSecondary,
            fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            // A stable cap: a wider label must never widen the column and move the rail.
            .widthIn(max = CounterColumnWidth)
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceRaised.copy(alpha = 0.92f))
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.full))
            .then(
                if (onOpen != null) {
                    Modifier.clickable(role = Role.Button, onClick = onOpen)
                } else {
                    Modifier
                },
            )
            // The compact label fits the 36dp slot the fixed column leaves; the full
            // wording (`第 3 页，共 52 页`) stays available as the tooltip/talkback label.
            .semantics { contentDescription = description }
            .padding(horizontal = spacing.s8, vertical = spacing.s4),
    )
}

