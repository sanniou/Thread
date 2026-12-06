package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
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
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.rememberThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

const val LIBRARY_PAGE_TAG = "v2-library-page"
private const val LOAD_MORE_DWELL_MS = 400L

/**
 * T2 / Library. Repository-paged bookmark rows grouped by kind, with DB-side
 * type/tag/keyword filters, a real detail sheet, and remove-with-undo.
 *
 * Stateless: [state] comes from [LibraryStoreV2] and every interaction is a
 * [LibraryEventV2]. The trailing footer requests the next token once it is
 * reached; a failed page keeps the loaded rows and offers a retry there.
 */
@Composable
fun LibraryPageV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onOpenReader: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val focusRequester = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTrackerV2()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(LIBRARY_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // The search field owns characters; only Escape still leaves the field.
                if (textInputFocus.isFocused && event.key != Key.Escape) {
                    return@onPreviewKeyEvent false
                }
                val command = event.isCtrlPressed || event.isMetaPressed
                when (event.key) {
                    Key.J -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEventV2.FocusNext)
                        true
                    }

                    Key.K -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEventV2.FocusPrevious)
                        true
                    }

                    Key.DirectionDown -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEventV2.FocusNext)
                        true
                    }

                    Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEventV2.FocusPrevious)
                        true
                    }

                    Key.MoveHome -> {
                        onEvent(LibraryEventV2.FocusFirst)
                        true
                    }

                    Key.MoveEnd -> {
                        onEvent(LibraryEventV2.FocusLast)
                        true
                    }

                    Key.Enter, Key.NumPadEnter -> {
                        onEvent(LibraryEventV2.OpenFocused)
                        true
                    }

                    Key.O -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEventV2.OpenFocusedInPane)
                        true
                    }

                    Key.Escape -> {
                        when {
                            state.bulkConfirmOpen -> {
                                onEvent(LibraryEventV2.CancelBulkRemove)
                                true
                            }

                            state.selectionMode -> {
                                onEvent(LibraryEventV2.ToggleSelectionMode)
                                true
                            }

                            state.pendingRemovalId != null -> {
                                onEvent(LibraryEventV2.CancelRemove)
                                true
                            }

                            state.detailId != null -> {
                                onEvent(LibraryEventV2.CloseDetail)
                                true
                            }

                            state.searchOpen -> {
                                onEvent(LibraryEventV2.SearchDismissed)
                                true
                            }

                            else -> false
                        }
                    }

                    Key.Slash -> {
                        if (!state.searchOpen) onEvent(LibraryEventV2.ToggleSearch)
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (state.selectionMode) {
                LibrarySelectionBarV2(state, onEvent)
            } else {
                LibraryHeaderV2(state, onEvent, onOpenReader)
                LibraryDueReminderBannerV2(state, onEvent)
            }
            LibraryFilterRowV2(state, onEvent)
            val banner = state.bannerMessage
            if (banner != null) {
                LibraryInlineBannerV2(
                    message = banner,
                    onDismiss = { onEvent(LibraryEventV2.DismissBanner) },
                )
            }
            LibraryUndoBarV2(state, onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> LibrarySkeletonV2()
                    state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                        title = "加载收藏失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(LibraryEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.visibleItems.isEmpty() -> LibraryEmptyV2(state, onEvent)
                    else -> LibraryListV2(state, onEvent)
                }
            }
        }

        LibraryRemoveSheetV2(state, onEvent)
        LibraryDetailSheetV2(state, onEvent)
        LibraryMetaSheetV2(state, onEvent)
        LibraryBulkRemoveSheetV2(state, onEvent)
        LibrarySyncSheetV2(state, onEvent)
    }
}

@Composable
private fun LibraryListV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        state.groupedItems.forEach { (type, rows) ->
            item(key = "section-${type.name}") {
                ThreadSectionHeader(
                    title = type.label,
                    count = rows.size.toString(),
                )
            }
            rows.forEach { item ->
                item(key = item.id) {
                    LibraryRowV2(item, state, onEvent)
                }
            }
        }
        item(key = "library-footer") {
            LibraryFooterV2(state, onEvent)
        }
    }
}

@Composable
private fun LibraryRowV2(
    item: LibraryItemV2,
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val meta = listOfNotNull(
        item.meta.takeIf { it.isNotBlank() },
        item.snippet.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")

    val selected = if (state.selectionMode) item.id in state.selectedIds else state.selectedId == item.id
    ThreadListRow(
        title = item.displayTitle,
        meta = meta,
        onClick = { onEvent(LibraryEventV2.ItemClicked(item.id)) },
        // Middle click is "open in the reading pane", not the row's detail sheet.
        onMiddleClick = { onEvent(LibraryEventV2.OpenInPane(item.id)) },
        modifier = Modifier.testTag("library-row-${item.id}"),
        selected = selected,
        highlighted = item.id == state.focusedId,
        contextMenuItems = listOf(
            ThreadPopoverEntryV2.Item(
                label = "打开",
                onClick = { onEvent(LibraryEventV2.ItemClicked(item.id)) },
            ),
            ThreadPopoverEntryV2.Item(
                label = "名称与提醒",
                onClick = { onEvent(LibraryEventV2.OpenMeta(item.id)) },
            ),
            ThreadPopoverEntryV2.Item(
                label = "选择",
                onClick = { onEvent(LibraryEventV2.ToggleSelection(item.id)) },
            ),
            ThreadPopoverEntryV2.Divider,
            ThreadPopoverEntryV2.Item(
                label = "移除收藏",
                destructive = true,
                onClick = { onEvent(LibraryEventV2.RequestRemove(item.id)) },
            ),
        ),
        unread = item.opensArticle && !item.read,
        avatarName = item.title,
        avatarSource = item.source,
        badges = {
            ThreadBadge(text = item.type.label, tone = ThreadBadgeTone.Neutral)
            if (item.floor != null) {
                ThreadBadge(text = "#${item.floor} 楼", tone = ThreadBadgeTone.Neutral)
            }
            if (item.reminderDue) {
                ThreadBadge(text = "提醒", tone = ThreadBadgeTone.Accent)
            }
            if (item.opensArticle && item.read) {
                ThreadBadge(text = "已读", tone = ThreadBadgeTone.Neutral)
            }
            item.tags.take(2).forEach { tag -> ThreadTag(text = tag) }
        },
        trailing = if (state.selectionMode) {
            null
        } else {
            {
                ThreadIconButton(
                    contentDescription = "移除收藏",
                    onClick = { onEvent(LibraryEventV2.RequestRemove(item.id)) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                }
            }
        },
        minHeight = 56.dp,
        contentDescription = "${item.type.label}: ${item.displayTitle}",
    )
}

@Composable
private fun LibraryFooterV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == LibraryLoadPhaseV2.Ready
        ) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(LibraryEventV2.LoadMore)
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
            state.phase == LibraryLoadPhaseV2.LoadingMore -> {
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
                    onClick = { onEvent(LibraryEventV2.Retry) },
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
                text = "没有更多收藏了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun LibrarySkeletonV2() {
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
private fun LibraryEmptyV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReasonV2.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = if (filtered) {
            "当前筛选没有收藏；清除筛选后可查看全部。"
        } else {
            "在帖子或文章上点收藏，内容会出现在这里。"
        },
        primaryAction = {
            if (filtered && state.hasActiveFilters) {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.ClearFilters) },
                    text = "清除筛选",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
