package ai.saniou.coreui.patterns

import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.foundation.spacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** One selectable filter entry rendered by [ThreadFilterBar]. */
@Immutable
data class ThreadFilterItem(
    val id: String,
    val label: String,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val leadingIcon: ImageVector? = null,
)

/**
 * Horizontally scrolling filter row.
 *
 * Never wraps or squeezes chips on narrow windows; the row scrolls instead.
 * [trailing] is a stable slot for a "clear filters" action or a result count, so
 * pages do not append their own chip.
 */
@Composable
fun ThreadFilterBar(
    items: List<ThreadFilterItem>,
    onSelect: (ThreadFilterItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    trailing: (@Composable () -> Unit)? = null,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items = items, key = { it.id }) { item ->
            ThreadChip(
                label = item.label,
                onClick = { onSelect(item) },
                variant = ThreadChipVariant.Filter,
                selected = item.selected,
                enabled = item.enabled,
                leadingIcon = item.leadingIcon?.let { icon ->
                    {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                },
            )
        }
        if (trailing != null) {
            item(key = "thread-filter-trailing") {
                Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
            }
        }
    }
}
