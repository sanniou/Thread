package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.design.primitives.rememberThreadTextInputFocusTracker
import ai.saniou.coreui.components.theme.ThreadTheme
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
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

const val LIBRARY_PAGE_TAG = "thread-library-page"
private const val LOAD_MORE_DWELL_MS = 400L

/**
 * T2 / Library. Repository-paged bookmark rows grouped by kind, with DB-side
 * type/tag/keyword filters, a real detail sheet, and remove-with-undo.
 *
 * Stateless: [state] comes from [LibraryStore] and every interaction is a
 * [LibraryEvent]. The trailing footer requests the next token once it is
 * reached; a failed page keeps the loaded rows and offers a retry there.
 */
@Composable
fun LibraryPage(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
    modifier: Modifier = Modifier,
    onOpenReader: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val focusRequester = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTracker()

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
                        onEvent(LibraryEvent.FocusNext)
                        true
                    }

                    Key.K -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEvent.FocusPrevious)
                        true
                    }

                    Key.DirectionDown -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEvent.FocusNext)
                        true
                    }

                    Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEvent.FocusPrevious)
                        true
                    }

                    Key.MoveHome -> {
                        onEvent(LibraryEvent.FocusFirst)
                        true
                    }

                    Key.MoveEnd -> {
                        onEvent(LibraryEvent.FocusLast)
                        true
                    }

                    Key.Enter, Key.NumPadEnter -> {
                        onEvent(LibraryEvent.OpenFocused)
                        true
                    }

                    Key.O -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(LibraryEvent.OpenFocusedInPane)
                        true
                    }

                    Key.Escape -> {
                        when {
                            state.bulkConfirmOpen -> {
                                onEvent(LibraryEvent.CancelBulkRemove)
                                true
                            }

                            state.selectionMode -> {
                                onEvent(LibraryEvent.ToggleSelectionMode)
                                true
                            }

                            state.pendingRemovalId != null -> {
                                onEvent(LibraryEvent.CancelRemove)
                                true
                            }

                            state.detailId != null -> {
                                onEvent(LibraryEvent.CloseDetail)
                                true
                            }

                            state.searchOpen -> {
                                onEvent(LibraryEvent.SearchDismissed)
                                true
                            }

                            else -> false
                        }
                    }

                    Key.Slash -> {
                        if (!state.searchOpen) onEvent(LibraryEvent.ToggleSearch)
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (state.selectionMode) {
                LibrarySelectionBar(state, onEvent)
            } else {
                LibraryHeader(state, onEvent, onOpenReader)
                LibraryDueReminderBanner(state, onEvent)
            }
            LibraryFilterRow(state, onEvent)
            val banner = state.bannerMessage
            if (banner != null) {
                LibraryInlineBanner(
                    message = banner,
                    onDismiss = { onEvent(LibraryEvent.DismissBanner) },
                )
            }
            LibraryUndoBar(state, onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> LibrarySkeleton()
                    state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                        title = "加载收藏失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(LibraryEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.visibleItems.isEmpty() -> LibraryEmpty(state, onEvent)
                    else -> LibraryList(state, onEvent)
                }
            }
        }

        LibraryRemoveSheet(state, onEvent)
        LibraryDetailSheet(state, onEvent)
        LibraryMetaSheet(state, onEvent)
        LibraryBulkRemoveSheet(state, onEvent)
        LibrarySyncSheet(state, onEvent)
    }
}

@Composable
private fun LibraryList(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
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
                    LibraryRow(item, state, onEvent)
                }
            }
        }
        item(key = "library-footer") {
            LibraryFooter(state, onEvent)
        }
    }
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val meta = listOfNotNull(
        item.meta.takeIf { it.isNotBlank() },
        item.snippet.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")

    val selected = if (state.selectionMode) item.id in state.selectedIds else state.selectedId == item.id
    ThreadListRow(
        title = item.displayTitle,
        meta = meta,
        onClick = { onEvent(LibraryEvent.ItemClicked(item.id)) },
        // Middle click is "open in the reading pane", not the row's detail sheet.
        onMiddleClick = { onEvent(LibraryEvent.OpenInPane(item.id)) },
        modifier = Modifier.testTag("library-row-${item.id}"),
        selected = selected,
        highlighted = item.id == state.focusedId,
        contextMenuItems = listOf(
            ThreadPopoverEntry.Item(
                label = "打开",
                onClick = { onEvent(LibraryEvent.ItemClicked(item.id)) },
            ),
            ThreadPopoverEntry.Item(
                label = "名称与提醒",
                onClick = { onEvent(LibraryEvent.OpenMeta(item.id)) },
            ),
            ThreadPopoverEntry.Item(
                label = "选择",
                onClick = { onEvent(LibraryEvent.ToggleSelection(item.id)) },
            ),
            ThreadPopoverEntry.Divider,
            ThreadPopoverEntry.Item(
                label = "移除收藏",
                destructive = true,
                onClick = { onEvent(LibraryEvent.RequestRemove(item.id)) },
            ),
        ),
        unread = item.opensArticle && !item.read,
        avatarName = item.title,
        avatarSource = item.source,
        badges = {
            ThreadBadge(text = item.type.label, tone = ThreadBadgeTone.Neutral)
            floorBadgeLabel(item.postLabel, item.floor)?.let { label ->
                ThreadBadge(text = label, tone = ThreadBadgeTone.Neutral)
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
                    onClick = { onEvent(LibraryEvent.RequestRemove(item.id)) },
                    size = ThreadIconButtonSize.Compact,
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
private fun LibraryFooter(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == LibraryLoadPhase.Ready
        ) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(LibraryEvent.LoadMore)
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
            state.phase == LibraryLoadPhase.LoadingMore -> {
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
                    onClick = { onEvent(LibraryEvent.Retry) },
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
private fun LibrarySkeleton() {
    val spacing = ThreadTheme.spacing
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
private fun LibraryEmpty(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReason.FilteredEmpty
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
                    onClick = { onEvent(LibraryEvent.ClearFilters) },
                    text = "清除筛选",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(LibraryEvent.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
