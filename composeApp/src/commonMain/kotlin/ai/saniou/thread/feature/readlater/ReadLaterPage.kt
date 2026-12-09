package ai.saniou.thread.feature.readlater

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

const val READ_LATER_PAGE_TAG = "thread-read-later-page"
private const val LOAD_MORE_DWELL_MS = 400L

/**
 * 稍后读 list: the real saved-for-later rows, keyset-paged.
 *
 * Stateless: [state] comes from [ReadLaterStore] and every interaction is a
 * [ReadLaterEvent]. It is rendered inside the Library destination's third tab,
 * so it owns no header of its own beyond the count line.
 */
@Composable
fun ReadLaterPage(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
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
            state.isInitialLoading -> ReadLaterSkeleton()
            state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                title = "加载稍后读失败",
                message = state.errorMessage,
                onRetry = { onEvent(ReadLaterEvent.Retry) },
                modifier = Modifier.align(Alignment.TopCenter),
            )

            state.items.isEmpty() -> ReadLaterEmpty(state, onEvent)
            else -> ReadLaterList(state, onEvent)
        }
        ReadLaterRemoveSheet(state, onEvent)
        ReadLaterBulkRemoveSheet(state, onEvent)
    }
}

@Composable
private fun ReadLaterList(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        item(key = "read-later-toolbar") { ReadLaterToolbar(state, onEvent) }
        state.items.forEach { row ->
            item(key = row.id) { ReadLaterRowItem(row, state, onEvent) }
        }
        item(key = "read-later-footer") { ReadLaterFooter(state, onEvent) }
    }
}

@Composable
private fun ReadLaterRowItem(
    row: ReadLaterRow,
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    val excerpt = row.item.excerpt.orEmpty().replace('\n', ' ').take(80)
    ThreadListRow(
        title = row.item.title,
        meta = listOfNotNull(
            row.sourceName,
            row.relativeLabel.takeIf { it.isNotBlank() },
            excerpt.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        onClick = { onEvent(ReadLaterEvent.RowClicked(row.id)) },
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
                    onClick = { onEvent(ReadLaterEvent.RequestRemove(row.id)) },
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
private fun ReadLaterToolbar(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val selected = state.selectedRows.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag("thread-read-later-toolbar")
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (state.selectionMode) {
            ThreadIconButton(
                contentDescription = "退出多选",
                onClick = { onEvent(ReadLaterEvent.ToggleSelectionMode) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null)
            }
            Text(text = "已选 $selected 条", style = typography.sectionTitle, color = colors.ink)
            Spacer(Modifier.weight(1f))
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.SelectAllLoaded) },
                text = if (selected == state.items.size) "取消全选" else "全选",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.RequestBulkRemove) },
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
                onClick = { onEvent(ReadLaterEvent.ToggleSelectionMode) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Checklist, contentDescription = null)
            }
        }
    }
}

/** Bulk delete confirmation, naming the real count and what is deleted. */
@Composable
private fun ReadLaterBulkRemoveSheet(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    if (!state.bulkConfirmOpen) return
    val count = state.selectedRows.size
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "移除选中的 $count 条稍后读？",
        onDismiss = { onEvent(ReadLaterEvent.CancelBulkRemove) },
        dismissContentDescription = "取消批量移除",
        modifier = Modifier.testTag("thread-read-later-bulk-sheet"),
        actions = {
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.CancelBulkRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.ConfirmBulkRemove) },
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
private fun ReadLaterFooter(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == ReadLaterPhase.Ready
        ) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(ReadLaterEvent.LoadMore)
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
            state.phase == ReadLaterPhase.LoadingMore -> {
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
                    onClick = { onEvent(ReadLaterEvent.Retry) },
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
private fun ReadLaterSkeleton() {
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
private fun ReadLaterEmpty(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = "在帖子或文章上点「稍后读」，内容会出现在这里。",
        primaryAction = {
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.Refresh) },
                text = "刷新",
                size = ThreadButtonSize.Compact,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
