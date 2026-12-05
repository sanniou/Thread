package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Filter bar above the stream: reply count, the dialect's own filters, the Q&A 排序 switch and
 * the jump chip.
 *
 * Kept apart from the reading header because every entry here is a list-level filter: the header
 * survives window transitions and must not own them.
 */
@Composable
internal fun ThreadFilterBarV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val dialect = state.dialect
    val focusFloor = state.focusPostId?.let { state.post(it)?.floor }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "全部回复 ${state.header?.replyCount ?: 0}",
            style = typography.label,
            color = colors.inkSecondary,
            maxLines = 1,
        )
        if (dialect.supportsPoOnly) {
            ThreadChip(
                label = "只看楼主",
                selected = state.poOnly,
                onClick = { onEvent(ThreadEventV2.TogglePoOnly) },
            )
        }
        if (dialect.supportsReverse) {
            ThreadChip(
                label = "倒序",
                selected = state.reverse,
                onClick = { onEvent(ThreadEventV2.ToggleReverse) },
            )
        }
        if (dialect.showsNestedReplies) {
            ThreadChip(
                label = "含楼中楼",
                selected = state.nestedVisible,
                onClick = { onEvent(ThreadEventV2.ToggleNestedVisible) },
            )
        }
        VoteOrderChipsV2(state = state, onEvent = onEvent)
        Spacer(Modifier.width(spacing.s4))
        if (dialect.supportsJump) {
            val floor = focusFloor ?: 1
            val label = state.totalFloors?.let { total -> "#$floor / $total" } ?: "#$floor"
            ThreadChip(label = label, onClick = { onEvent(ThreadEventV2.OpenJumpDialog) })
        }
    }
}
