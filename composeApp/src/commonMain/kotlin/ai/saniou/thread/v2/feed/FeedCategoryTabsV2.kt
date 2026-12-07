package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun FeedCategoryTabsV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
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
                onClick = { onEvent(FeedEventV2.SelectCategory(null)) },
            )
            state.pinnedCategories.forEach { category ->
                ThreadFilterChip(
                    label = category.name,
                    selected = state.categoryId == category.id,
                    onClick = {
                        onEvent(FeedEventV2.SelectCategory(category.id, category.slug))
                    },
                )
            }
            if (state.pinnedCategories.isEmpty()) {
                ThreadChip(
                    label = "固定分类…",
                    onClick = { onEvent(FeedEventV2.OpenCategorySheet) },
                )
            }
        }
        ThreadButton(
            onClick = { onEvent(FeedEventV2.OpenCategorySheet) },
            text = "管理",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}
