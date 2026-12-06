package ai.saniou.thread.v2.readlater

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

const val READ_LATER_PAGE_TAG = "v2-read-later-page"
private const val LOAD_MORE_DWELL_MS = 400L

/**
 * 稍后读 list: the real saved-for-later rows, keyset-paged.
 *
 * Stateless: [state] comes from [ReadLaterStoreV2] and every interaction is a
 * [ReadLaterEventV2]. It is rendered inside the Library destination's third tab,
 * so it owns no header of its own beyond the count line.
 */
@Composable
fun ReadLaterPageV2(
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(READ_LATER_PAGE_TAG),
    ) {
        when {
            state.isInitialLoading -> ReadLaterSkeletonV2()
            state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                title = "加载稍后读失败",
                message = state.errorMessage,
                onRetry = { onEvent(ReadLaterEventV2.Retry) },
                modifier = Modifier.align(Alignment.TopCenter),
            )

            state.items.isEmpty() -> ReadLaterEmptyV2(state, onEvent)
            else -> ReadLaterListV2(state, onEvent)
        }
        ReadLaterRemoveSheetV2(state, onEvent)
        ReadLaterBulkRemoveSheetV2(state, onEvent)
    }
}

@Composable
private fun ReadLaterListV2(
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        item(key = "read-later-toolbar") { ReadLaterToolbarV2(state, onEvent) }
        state.items.forEach { row ->
            item(key = row.id) { ReadLaterRowItemV2(row, state, onEvent) }
        }
        item(key = "read-later-footer") { ReadLaterFooterV2(state, onEvent) }
    }
}

@Composable
private fun ReadLaterRowItemV2(
    row: ReadLaterRowV2,
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
) {
    val excerpt = row.item.excerpt.orEmpty().replace('\n', ' ').take(80)
    ThreadListRow(
        title = row.item.title,
        meta = listOfNotNull(
            row.sourceName,
            row.relativeLabel.takeIf { it.isNotBlank() },
            excerpt.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        onClick = { onEvent(ReadLaterEventV2.RowClicked(row.id)) },
        selected = if (state.selectionMode) row.id in state.selectedIds else state.selectedId == row.id,
        avatarName = row.item.title,
        avatarSource = row.source,
        badges = {
            ThreadBadge(text = row.item.sourceType, tone = ThreadBadgeTone.Neutral)
        },
        trailing = if (state.selectionMode) {
            null
        } else {
            {
                ThreadIconButton(
                    contentDescription = "移除稍后读",
                    onClick = { onEvent(ReadLaterEventV2.RequestRemove(row.id)) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                }
            }
        },
        minHeight = 64.dp,
        contentDescription = "${row.item.title}，${row.sourceName}",
    )
}

/**
 * Toolbar: the real row count plus the multi-select entry.
 *
 * While selecting, the bar shows the selected count, 全选 (loaded rows only) and
 * 移除, which asks for the confirmation sheet before writing.
 */
@Composable
private fun ReadLaterToolbarV2(
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val selected = state.selectedRows.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag("v2-read-later-toolbar")
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (state.selectionMode) {
            ThreadIconButton(
                contentDescription = "退出多选",
                onClick = { onEvent(ReadLaterEventV2.ToggleSelectionMode) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null)
            }
            Text(text = "已选 $selected 条", style = typography.sectionTitle, color = colors.ink)
            Spacer(Modifier.weight(1f))
            ThreadButton(
                onClick = { onEvent(ReadLaterEventV2.SelectAllLoaded) },
                text = if (selected == state.items.size) "取消全选" else "全选",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ReadLaterEventV2.RequestBulkRemove) },
                text = "移除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = selected > 0,
            )
        } else {
            Text(
                text = "稍后读",
                style = typography.sectionTitle,
                color = colors.ink,
            )
            Text(text = "(${state.totalItems})", style = typography.meta, color = colors.inkMuted)
            Spacer(Modifier.weight(1f))
            ThreadIconButton(
                contentDescription = "多选稍后读",
                onClick = { onEvent(ReadLaterEventV2.ToggleSelectionMode) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Checklist, contentDescription = null)
            }
        }
    }
}

/** Bulk delete confirmation, naming the real count and what is deleted. */
@Composable
private fun ReadLaterBulkRemoveSheetV2(
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
) {
    if (!state.bulkConfirmOpen) return
    val count = state.selectedRows.size
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "移除选中的 $count 条稍后读？",
        onDismiss = { onEvent(ReadLaterEventV2.CancelBulkRemove) },
        dismissContentDescription = "取消批量移除",
        modifier = Modifier.testTag("v2-read-later-bulk-sheet"),
        actions = {
            ThreadButton(
                onClick = { onEvent(ReadLaterEventV2.CancelBulkRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ReadLaterEventV2.ConfirmBulkRemove) },
                text = "移除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "这 $count 条稍后读会从本机删除，帖子与文章本身不会被删除。",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(horizontal = spacing.s6, vertical = spacing.s4),
        )
    }
}

@Composable
private fun ReadLaterFooterV2(
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == ReadLaterPhaseV2.Ready
        ) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(ReadLaterEventV2.LoadMore)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.phase == ReadLaterPhaseV2.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.appendError != null -> {
                Text(
                    text = state.appendError,
                    style = typography.meta,
                    color = colors.warn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(spacing.s3))
                ThreadButton(
                    onClick = { onEvent(ReadLaterEventV2.Retry) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.hasMore -> Text(
                text = "继续滚动加载更多",
                style = typography.meta,
                color = colors.inkMuted,
            )

            state.items.isNotEmpty() -> Text(
                text = "没有更多稍后读了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun ReadLaterSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(5) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = spacing.s5),
            )
        }
    }
}

@Composable
private fun ReadLaterEmptyV2(
    state: ReadLaterStateV2,
    onEvent: (ReadLaterEventV2) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = "在帖子或文章上点「稍后读」，内容会出现在这里。",
        primaryAction = {
            ThreadButton(
                onClick = { onEvent(ReadLaterEventV2.Refresh) },
                text = "刷新",
                size = ThreadButtonSize.Compact,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
