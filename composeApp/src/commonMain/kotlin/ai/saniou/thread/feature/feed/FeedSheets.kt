package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

internal const val FEED_TAG_SHEET_TAG = "thread-feed-tag-sheet"
internal const val FEED_CATEGORY_SHEET_TAG = "thread-feed-category-sheet"

/** Renders exactly the sheet [FeedState.sheet] names; the page keeps one open at a time. */
@Composable
internal fun FeedSheets(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    when (state.sheet) {
        FeedSheet.Tags -> FeedTagSheet(state, onEvent)
        FeedSheet.Categories -> FeedCategorySheet(state, onEvent)
        FeedSheet.Blocked -> FeedBlockSheet(state, onEvent)
        is FeedSheet.Dismiss -> FeedDismissSheet(state, onEvent)
        null -> Unit
    }
}

/**
 * Tag scope editor.
 *
 * The server owns the tag namespace; the shortcuts below are the tags the loaded rows actually
 * carry, so a chip is always a tag the source just sent. Free text is allowed because a tag that
 * does not occur on page one is still a legitimate filter.
 */
@Composable
private fun FeedTagSheet(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "标签筛选",
        subtitle = "选中后按标签读取，AND / OR 由服务端判断",
        onDismiss = { onEvent(FeedEvent.CloseSheet) },
        dismissContentDescription = "关闭标签筛选",
        modifier = Modifier.testTag(FEED_TAG_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(FeedEvent.CloseSheet) },
                text = "完成",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        if (state.tags.isNotEmpty()) {
            Text(
                text = "已选",
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                state.tags.forEach { tag ->
                    ThreadChip(
                        label = tag,
                        onClick = { onEvent(FeedEvent.SetTags(state.tags - tag)) },
                        selected = true,
                        onDismiss = { onEvent(FeedEvent.SetTags(state.tags - tag)) },
                        dismissContentDescription = "移除标签 $tag",
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadFilterChip(
                    label = "任一符合",
                    selected = !state.matchAllTags,
                    onClick = { onEvent(FeedEvent.SetMatchAllTags(false)) },
                )
                ThreadFilterChip(
                    label = "全部符合",
                    selected = state.matchAllTags,
                    enabled = state.tags.size > 1,
                    onClick = { onEvent(FeedEvent.SetMatchAllTags(true)) },
                )
            }
            Spacer(Modifier.height(spacing.s4))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadTextField(
                value = input,
                onValueChange = { input = it },
                label = "添加标签",
                placeholder = "标签名",
                singleLine = true,
                modifier = Modifier.weight(1f),
                onImeAction = {
                    if (input.isNotBlank()) {
                        onEvent(FeedEvent.SetTags(state.tags + input.trim()))
                        input = ""
                    }
                },
            )
            ThreadButton(
                onClick = {
                    if (input.isNotBlank()) {
                        onEvent(FeedEvent.SetTags(state.tags + input.trim()))
                        input = ""
                    }
                },
                text = "添加",
                size = ThreadButtonSize.Compact,
                enabled = input.isNotBlank(),
            )
        }
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = "当前列表中的标签",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
        )
        val options = state.tagOptions
        if (options.isEmpty()) {
            ThreadEmptyState(
                reason = ThreadEmptyReason.NoContent,
                title = "没有可用的标签",
                body = "从当前结果里没有读到标签，可以直接输入。",
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                options.forEach { tag ->
                    ThreadFilterChip(
                        label = tag,
                        selected = false,
                        onClick = { onEvent(FeedEvent.SetTags(state.tags + tag)) },
                    )
                }
            }
        }
    }
}

/**
 * Pinned category tabs editor: pin/unpin and reorder.
 *
 * Only a pinned category can be a tab, and the tab order is the pin order — the reference's
 * `category_tab_manager_sheet.dart` semantics without a drag gesture (two move buttons are
 * usable with a keyboard and testable).
 */
@Composable
private fun FeedCategorySheet(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val pinned = state.pinnedCategories.map { it.id }.toSet()
    ThreadSheetScaffold(
        title = "分类标签",
        subtitle = state.selectedSource?.name ?: "来源",
        onDismiss = { onEvent(FeedEvent.CloseSheet) },
        dismissContentDescription = "关闭分类标签",
        modifier = Modifier.testTag(FEED_CATEGORY_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(FeedEvent.CloseSheet) },
                text = "完成",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "固定的分类会出现在筛选栏，“全部”始终在第一位。",
            style = typography.meta,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.s4))
        // The sheet scaffold is already scrollable; a nested lazy list would be measured with an
        // infinite height. A source's category catalog is bounded, so a plain column is right.
        Column(modifier = Modifier.fillMaxWidth()) {
            state.categoryOptions.forEach { category ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.s1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadFilterChip(
                        label = category.name,
                        selected = category.id in pinned,
                        onClick = { onEvent(FeedEvent.ToggleCategoryPin(category.id)) },
                        modifier = Modifier.weight(1f),
                    )
                    if (category.id in pinned) {
                        ThreadButton(
                            onClick = { onEvent(FeedEvent.MoveCategoryPin(category.id, -1)) },
                            text = "←",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                        ThreadButton(
                            onClick = { onEvent(FeedEvent.MoveCategoryPin(category.id, 1)) },
                            text = "→",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }
                }
            }
        }
    }
}
