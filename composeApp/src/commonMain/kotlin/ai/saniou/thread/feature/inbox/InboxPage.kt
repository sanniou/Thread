package ai.saniou.thread.feature.inbox

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

const val INBOX_PAGE_TAG = "thread-inbox-page"
private const val INBOX_LOAD_MORE_DWELL_MS = 400L

/**
 * T2 / Inbox. Repository-paged rows with DB-side filter chips, real counts,
 * load-more with retry, a notification detail sheet and per-source mute.
 * Stateless: [state] comes from [InboxStore], every interaction is an
 * [InboxEvent].
 */
@Composable
fun InboxPage(
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val focusRequester = remember { FocusRequester() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(INBOX_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val command = event.isCtrlPressed || event.isMetaPressed
                when {
                    event.key == Key.J -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEvent.FocusNext)
                        true
                    }

                    event.key == Key.K -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEvent.FocusPrevious)
                        true
                    }

                    event.key == Key.DirectionDown -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEvent.FocusNext)
                        true
                    }

                    event.key == Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEvent.FocusPrevious)
                        true
                    }

                    event.key == Key.MoveHome -> {
                        onEvent(InboxEvent.FocusFirst)
                        true
                    }

                    event.key == Key.MoveEnd -> {
                        onEvent(InboxEvent.FocusLast)
                        true
                    }

                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                        onEvent(InboxEvent.OpenFocused)
                        true
                    }

                    event.key == Key.O && !command -> {
                        onEvent(InboxEvent.OpenFocusedInPane)
                        true
                    }

                    event.key == Key.Escape && state.muteSheetOpen -> {
                        onEvent(InboxEvent.CloseMutes)
                        true
                    }

                    event.key == Key.Escape && state.detailId != null -> {
                        onEvent(InboxEvent.CloseDetail)
                        true
                    }

                    event.key == Key.Escape && state.deleted != null -> {
                        onEvent(InboxEvent.DismissUndo)
                        true
                    }

                    else -> false
                }
            },
    ) {
        InboxHeader(state, onEvent)
        val notice = state.visibleNotice
        if (notice != null) {
            InboxNoticeBanner(
                notice = notice,
                dismissing = state.noticeDismissing,
                error = state.noticeError,
                onDismiss = { onEvent(InboxEvent.DismissNotice) },
            )
        }
        InboxFilterRow(state, onEvent)
        InboxServerReadBanner(
            failures = state.serverReadFailures,
            retryingSourceIds = state.retryingServerReadSourceIds,
            onRetry = { onEvent(InboxEvent.RetryServerRead(it)) },
            onDismiss = { onEvent(InboxEvent.DismissServerReadFailure(it)) },
        )
        val deleted = state.deleted
        if (deleted != null) {
            InboxUndoBar(
                title = deleted.item.title,
                onUndo = { onEvent(InboxEvent.UndoDelete) },
                onDismiss = { onEvent(InboxEvent.DismissUndo) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> InboxSkeleton()
                state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                    title = "加载收件箱失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(InboxEvent.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.visibleItems.isEmpty() -> InboxEmpty(state, onEvent)
                else -> InboxList(state, onEvent)
            }
        }
    }

    InboxDetailSheet(state, onEvent)
    InboxMuteSheet(state, onEvent)
}

@Composable
private fun InboxList(
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        // Headers are derived runs of the real day buckets. The repository order is
        // priority-first, so a high-priority older row starts a new run; rows are
        // never reordered to make a bucket contiguous.
        state.sections.forEach { section ->
            item(key = "inbox-day-header:${section.key}") {
                InboxDayHeader(section.bucket)
            }
            items(section.items, key = { it.id }) { item ->
                InboxRow(item, state, onEvent)
            }
        }
        item(key = "inbox-footer") {
            InboxFooter(state, onEvent)
        }
    }
}

@Composable
private fun InboxRow(
    item: InboxItem,
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
) {
    val meta = listOfNotNull(
        item.sourceName.takeIf { it.isNotBlank() },
        item.actorName,
        item.timeLabel.takeIf { it.isNotBlank() },
        item.summary.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")

    ThreadListRow(
        title = item.title,
        meta = meta,
        onClick = { onEvent(InboxEvent.ItemClicked(item.id)) },
        modifier = Modifier.testTag("inbox-row-${item.id}"),
        highlighted = item.id == state.focusedId,
        contextMenuItems = buildList {
            add(
                ThreadPopoverEntry.Item(
                    label = "打开",
                    onClick = { onEvent(InboxEvent.ItemClicked(item.id)) },
                ),
            )
            if (!item.read) {
                add(
                    ThreadPopoverEntry.Item(
                        label = "标为已读",
                        onClick = { onEvent(InboxEvent.MarkRead(item.id)) },
                    ),
                )
            }
            add(ThreadPopoverEntry.Divider)
            add(
                ThreadPopoverEntry.Item(
                    label = "删除通知",
                    destructive = true,
                    onClick = { onEvent(InboxEvent.Delete(item.id)) },
                ),
            )
        },
        avatar = {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = item.source,
                size = 10.dp,
            )
        },
        badges = {
            ThreadBadge(
                text = item.kind.label,
                tone = when {
                    item.mention -> ThreadBadgeTone.Accent
                    item.system -> ThreadBadgeTone.Warn
                    else -> ThreadBadgeTone.Neutral
                },
            )
            if (!item.read) {
                ThreadBadge(text = "未读", tone = ThreadBadgeTone.Accent)
            }
        },
        trailing = {
            ThreadIconButton(
                contentDescription = "删除通知",
                onClick = { onEvent(InboxEvent.Delete(item.id)) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
            }
        },
        unread = !item.read,
        minHeight = 56.dp,
        contentDescription = "${item.sourceName}: ${item.title}",
    )
}

@Composable
private fun InboxFooter(
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == InboxLoadPhase.Ready
        ) {
            delay(INBOX_LOAD_MORE_DWELL_MS)
            onEvent(InboxEvent.LoadMore)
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
                    onClick = { onEvent(InboxEvent.Retry) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.loadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> Text(
                text = "继续滚动加载更多",
                style = typography.meta,
                color = colors.inkMuted,
            )

            state.items.isNotEmpty() -> Text(
                text = "没有更多通知了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun InboxSkeleton() {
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
private fun InboxEmpty(
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReason.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = when {
            filtered -> "当前筛选没有通知；切换到「全部」可查看已读内容。"
            else -> "订阅、回复和系统通知会出现在这里。"
        },
        primaryAction = {
            if (filtered) {
                ThreadButton(
                    onClick = { onEvent(InboxEvent.SelectFilter(InboxFilterKind.All)) },
                    text = "查看全部",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(InboxEvent.Retry) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
