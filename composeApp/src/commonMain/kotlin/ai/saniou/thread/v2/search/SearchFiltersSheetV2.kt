package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Advanced filter panel (`search.advanced`).
 *
 * Only the axes the scope declares are drawn. The panel edits a draft [SearchFilters] and
 * commits it on apply, so typing an author does not fire one request per keystroke; the
 * same draft also carries the tag autocomplete selection.
 */
@Composable
internal fun SearchFiltersSheetV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
) {
    if (!state.filtersOpen) return
    val spacing = ThreadThemeV2.spacing
    var draft by remember(state.filtersOpen) { mutableStateOf(state.filters) }
    ThreadSheetScaffold(
        title = "筛选",
        subtitle = "只显示当前来源支持的筛选项",
        onDismiss = { onEvent(SearchEventV2.ToggleFilters) },
        actions = {
            ThreadButton(
                onClick = {
                    onEvent(SearchEventV2.ClearFilters)
                    onEvent(SearchEventV2.ToggleFilters)
                },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = {
                    onEvent(SearchEventV2.FiltersChanged(draft))
                    onEvent(SearchEventV2.ToggleFilters)
                },
                text = "应用",
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        if (state.supportsAuthorFilter) {
            ThreadTextField(
                value = draft.author.orEmpty(),
                onValueChange = { draft = draft.copy(author = it.ifBlank { null }) },
                label = "作者",
                placeholder = "@用户名",
                singleLine = true,
            )
        }
        if (state.supportsCategoryFilter) {
            ThreadTextField(
                value = draft.categorySlug.orEmpty(),
                onValueChange = { draft = draft.copy(categorySlug = it.ifBlank { null }) },
                label = "分类",
                placeholder = "分类 slug，如 #dev",
                singleLine = true,
            )
        }
        if (state.supportsTitleOnly) {
            ThreadFilterChip(
                label = "仅标题",
                selected = draft.inTitle,
                onClick = { draft = draft.copy(inTitle = !draft.inTitle) },
                modifier = Modifier.padding(vertical = spacing.s2),
            )
        }
        if (state.supportsDateRange) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s3)) {
                ThreadTextField(
                    value = draft.afterDate.orEmpty(),
                    onValueChange = { draft = draft.copy(afterDate = it.ifBlank { null }) },
                    label = "起始",
                    placeholder = "YYYY-MM-DD",
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                ThreadTextField(
                    value = draft.beforeDate.orEmpty(),
                    onValueChange = { draft = draft.copy(beforeDate = it.ifBlank { null }) },
                    label = "结束",
                    placeholder = "YYYY-MM-DD",
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (state.supportsTagFilter) {
            ThreadTextField(
                value = draft.tags.joinToString(","),
                onValueChange = { text ->
                    draft = draft.copy(
                        tags = text.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                    )
                    onEvent(SearchEventV2.TagQueryChanged(text.substringAfterLast(',').trim()))
                },
                label = "标签",
                placeholder = "逗号分隔",
                singleLine = true,
                helper = state.tagSuggestions.takeIf { it.isNotEmpty() }?.joinToString(" · "),
            )
        }
    }
}

