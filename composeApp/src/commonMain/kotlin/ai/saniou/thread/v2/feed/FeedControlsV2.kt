package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * [FeedStateV2.availableSorts] renders nothing, [FeedStateV2.supportsPeriod] is only true for a
 * `top` read of a source that honours `period`, and [FeedStateV2.supportsSubset] only for a
 * `new` read of a source that honours `subset`.
 */
@Composable
internal fun FeedSortControlV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val options = state.availableSorts
    if (options.size <= 1) return
    var open by remember { mutableStateOf(false) }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = options.map { sort ->
            ThreadPopoverEntryV2.Item(
                label = (if (sort == state.sort) "✓ " else "   ") + sort.label,
                onClick = {
                    open = false
                    onEvent(FeedEventV2.SelectSort(sort))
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
internal fun FeedPeriodControlV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    if (!state.supportsPeriod) return
    var open by remember { mutableStateOf(false) }
    val label = feedPeriodsV2.firstOrNull { it.first == state.period }?.second
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = buildList {
            add(
                ThreadPopoverEntryV2.Item(
                    label = (if (state.period == null) "✓ " else "   ") + "默认",
                    onClick = {
                        open = false
                        onEvent(FeedEventV2.SelectPeriod(null))
                    },
                ),
            )
            add(ThreadPopoverEntryV2.Divider)
            feedPeriodsV2.forEach { (value, name) ->
                add(
                    ThreadPopoverEntryV2.Item(
                        label = (if (state.period == value) "✓ " else "   ") + name,
                        onClick = {
                            open = false
                            onEvent(FeedEventV2.SelectPeriod(value))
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
internal fun FeedSubsetControlV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    if (!state.supportsSubset) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        FeedSubsetV2.entries.forEach { subset ->
            ThreadFilterChip(
                label = subset.label,
                selected = state.subset == subset,
                onClick = {
                    // A second tap on the active subset restores the server default.
                    onEvent(FeedEventV2.SelectSubset(if (state.subset == subset) null else subset))
                },
            )
        }
    }
}
