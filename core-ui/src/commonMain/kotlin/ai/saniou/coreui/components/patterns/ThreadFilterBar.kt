package ai.saniou.coreui.components.patterns

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadMinTouchTarget
import ai.saniou.coreui.components.theme.ThreadTheme

/** One filter option for [ThreadFilterBar]. */
@Immutable
data class ThreadFilter(
    val id: String,
    val label: String,
    val count: Int? = null,
    val enabled: Boolean = true,
)

/**
 * C14 FilterBar: one row on phone (horizontal scroll) and wrapped rows on wider
 * classes. "Clear" is always visible outside the scroll area — the old filter bar
 * let it scroll off-screen.
 *
 * Selection is controlled: [selectedIds] + [onToggle]. Chips expose Checkbox
 * semantics, so `Selected` is announced per filter.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThreadFilterBar(
    filters: List<ThreadFilter>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    clearLabel: String = "Clear",
    showClear: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val window = ThreadTheme.window
    val spacing = ThreadTheme.spacing
    val clear: @Composable () -> Unit = {
        if (showClear) {
            ThreadButton(
                onClick = onClear,
                text = clearLabel,
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = selectedIds.isNotEmpty(),
            )
        }
    }

    if (window.isPhone) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = ThreadMinTouchTarget)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                filters.forEach { filter ->
                    ThreadFilterChip(
                        label = filter.label,
                        selected = filter.id in selectedIds,
                        count = filter.count,
                        enabled = filter.enabled,
                        onClick = { onToggle(filter.id) },
                    )
                }
                trailing?.let {
                    Row(verticalAlignment = Alignment.CenterVertically, content = it)
                }
            }
            clear()
        }
    } else {
        FlowRow(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5),
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            filters.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = filter.id in selectedIds,
                    count = filter.count,
                    enabled = filter.enabled,
                    onClick = { onToggle(filter.id) },
                )
            }
            clear()
            trailing?.let { it() }
        }
    }
}
