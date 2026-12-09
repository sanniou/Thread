package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Pinned category tabs (reference `pinned_categories_provider.dart` + `category_tab_manager_sheet.dart`).
 *
 * “全部” is always first, the pinned categories follow in their stored order, and the manager
 * chip opens the pin editor. Selecting a tab scopes the read to
 * `/c/{slug}/{id}/l/{filter}.json`; the pinned order is the only local state.
 */
@Composable
internal fun FeedCategoryTabs(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadFilterChip(
                label = "全部",
                selected = state.categoryId == null,
                onClick = { onEvent(FeedEvent.SelectCategory(null)) },
            )
            state.pinnedCategories.forEach { category ->
                ThreadFilterChip(
                    label = category.name,
                    selected = state.categoryId == category.id,
                    onClick = {
                        onEvent(FeedEvent.SelectCategory(category.id, category.slug))
                    },
                )
            }
            if (state.pinnedCategories.isEmpty()) {
                ThreadChip(
                    label = "固定分类…",
                    onClick = { onEvent(FeedEvent.OpenCategorySheet) },
                )
            }
        }
        ThreadButton(
            onClick = { onEvent(FeedEvent.OpenCategorySheet) },
            text = "管理",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}
