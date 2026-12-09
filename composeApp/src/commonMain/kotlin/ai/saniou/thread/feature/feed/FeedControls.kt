package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment

/**
 * The header's sort control, the `top` period control and the `new` subset switch.
 *
 * All three are capability-resolved before they reach this file: an empty
 * [FeedState.availableSorts] renders nothing, [FeedState.supportsPeriod] is only true for a
 * `top` read of a source that honours `period`, and [FeedState.supportsSubset] only for a
 * `new` read of a source that honours `subset`.
 */
@Composable
internal fun FeedSortControl(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    val options = state.availableSorts
    if (options.size <= 1) return
    var open by remember { mutableStateOf(false) }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = options.map { sort ->
            ThreadPopoverEntry.Item(
                label = (if (sort == state.sort) "✓ " else "   ") + sort.label,
                onClick = {
                    open = false
                    onEvent(FeedEvent.SelectSort(sort))
                },
            )
        },
        anchor = {
            ThreadChip(
                label = "${state.sort.label} ▾",
                onClick = { open = true },
            )
        },
    )
}

/** `top` period: the six windows Discourse documents, with the site default as “默认”. */
@Composable
internal fun FeedPeriodControl(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    if (!state.supportsPeriod) return
    var open by remember { mutableStateOf(false) }
    val label = feedPeriods.firstOrNull { it.first == state.period }?.second
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = buildList {
            add(
                ThreadPopoverEntry.Item(
                    label = (if (state.period == null) "✓ " else "   ") + "默认",
                    onClick = {
                        open = false
                        onEvent(FeedEvent.SelectPeriod(null))
                    },
                ),
            )
            add(ThreadPopoverEntry.Divider)
            feedPeriods.forEach { (value, name) ->
                add(
                    ThreadPopoverEntry.Item(
                        label = (if (state.period == value) "✓ " else "   ") + name,
                        onClick = {
                            open = false
                            onEvent(FeedEvent.SelectPeriod(value))
                        },
                    ),
                )
            }
        },
        anchor = {
            ThreadChip(
                label = (label ?: "时段") + " ▾",
                onClick = { open = true },
            )
        },
    )
}

/** `new` subset: topics only or replies only. */
@Composable
internal fun FeedSubsetControl(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    if (!state.supportsSubset) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        FeedSubset.entries.forEach { subset ->
            ThreadFilterChip(
                label = subset.label,
                selected = state.subset == subset,
                onClick = {
                    // A second tap on the active subset restores the server default.
                    onEvent(FeedEvent.SelectSubset(if (state.subset == subset) null else subset))
                },
            )
        }
    }
}
