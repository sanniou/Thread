package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.foundation.ThreadBorderStrength
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.jump_page
import thread.feature_forum.generated.resources.page_indicator
import thread.feature_forum.generated.resources.reply_count
import thread.feature_forum.generated.resources.view_po_only
import thread.feature_forum.generated.resources.view_reverse_order

/**
 * Sticky reply toolbar: floor count plus ordering/page filters.
 *
 * Replaces the hand-built `FilterChip` row with the shared [ThreadFilterBar], so
 * selection, touch targets (44dp) and horizontal overflow stay consistent with
 * every other forum surface.
 */
@Composable
fun TopicFilterBar(
    replyCount: String,
    isPoOnly: Boolean,
    isReverse: Boolean,
    showJumpPage: Boolean,
    currentPage: Int,
    totalPages: Int,
    onTogglePoOnly: () -> Unit,
    onToggleReverse: () -> Unit,
    onJumpPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val jumpLabel = if (totalPages > 1) {
        stringResource(Res.string.page_indicator, currentPage, totalPages)
    } else {
        stringResource(Res.string.jump_page)
    }
    val items = buildList {
        add(
            ThreadFilterItem(
                id = "reverse",
                label = stringResource(Res.string.view_reverse_order),
                selected = isReverse,
            ),
        )
        add(
            ThreadFilterItem(
                id = "po",
                label = stringResource(Res.string.view_po_only),
                selected = isPoOnly,
            ),
        )
    }

    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            horizontal = spacing.md,
            vertical = spacing.xs,
        ),
        borderStrength = ThreadBorderStrength.Subtle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(Res.string.reply_count, replyCount),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(start = spacing.xs)
                    .semantics { heading() },
            )
            ThreadFilterBar(
                items = items,
                onSelect = { item ->
                    when (item.id) {
                        "reverse" -> onToggleReverse()
                        "po" -> onTogglePoOnly()
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = spacing.xs),
                trailing = if (showJumpPage) {
                    {
                        ThreadChip(
                            label = jumpLabel,
                            onClick = onJumpPage,
                            variant = ThreadChipVariant.Assist,
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}
