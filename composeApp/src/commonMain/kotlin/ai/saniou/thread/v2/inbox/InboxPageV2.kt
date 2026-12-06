package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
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

const val INBOX_PAGE_TAG = "v2-inbox-page"
private const val INBOX_LOAD_MORE_DWELL_MS = 400L

/**
 * T2 / Inbox. Repository-paged rows with DB-side filter chips, real counts,
 * load-more with retry, a notification detail sheet and per-source mute.
 * Stateless: [state] comes from [InboxStoreV2], every interaction is an
 * [InboxEventV2].
 */
@Composable
fun InboxPageV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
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
                        onEvent(InboxEventV2.FocusNext)
                        true
                    }

                    event.key == Key.K -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEventV2.FocusPrevious)
                        true
                    }

                    event.key == Key.DirectionDown -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEventV2.FocusNext)
                        true
                    }

                    event.key == Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(InboxEventV2.FocusPrevious)
                        true
                    }

                    event.key == Key.MoveHome -> {
                        onEvent(InboxEventV2.FocusFirst)
                        true
                    }

                    event.key == Key.MoveEnd -> {
                        onEvent(InboxEventV2.FocusLast)
                        true
                    }

                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                        onEvent(InboxEventV2.OpenFocused)
                        true
                    }

                    event.key == Key.O && !command -> {
                        onEvent(InboxEventV2.OpenFocusedInPane)
                        true
                    }

                    event.key == Key.Escape && state.muteSheetOpen -> {
                        onEvent(InboxEventV2.CloseMutes)
                        true
                    }

                    event.key == Key.Escape && state.detailId != null -> {
                        onEvent(InboxEventV2.CloseDetail)
                        true
                    }

                    event.key == Key.Escape && state.deleted != null -> {
                        onEvent(InboxEventV2.DismissUndo)
                        true
                    }

                    else -> false
                }
            },
    ) {
        InboxHeaderV2(state, onEvent)
        val notice = state.visibleNotice
        if (notice != null) {
            InboxNoticeBannerV2(
                notice = notice,
                dismissing = state.noticeDismissing,
                error = state.noticeError,
                onDismiss = { onEvent(InboxEventV2.DismissNotice) },
            )
        }
        InboxFilterRowV2(state, onEvent)
        InboxServerReadBannerV2(
            failures = state.serverReadFailures,
            retryingSourceIds = state.retryingServerReadSourceIds,
            onRetry = { onEvent(InboxEventV2.RetryServerRead(it)) },
            onDismiss = { onEvent(InboxEventV2.DismissServerReadFailure(it)) },
        )
        val deleted = state.deleted
        if (deleted != null) {
            InboxUndoBarV2(
                title = deleted.item.title,
                onUndo = { onEvent(InboxEventV2.UndoDelete) },
                onDismiss = { onEvent(InboxEventV2.DismissUndo) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> InboxSkeletonV2()
                state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                    title = "加载收件箱失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(InboxEventV2.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.visibleItems.isEmpty() -> InboxEmptyV2(state, onEvent)
                else -> InboxListV2(state, onEvent)
            }
        }
    }

    InboxDetailSheetV2(state, onEvent)
    InboxMuteSheetV2(state, onEvent)
}

@Composable
private fun InboxListV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        // Headers are derived runs of the real day buckets. The repository order is
        // priority-first, so a high-priority older row starts a new run; rows are
        // never reordered to make a bucket contiguous.
        state.sections.forEach { section ->
            item(key = "inbox-day-header:${section.key}") {
                InboxDayHeaderV2(section.bucket)
            }
            items(section.items, key = { it.id }) { item ->
                InboxRowV2(item, state, onEvent)
            }
        }
        item(key = "inbox-footer") {
            InboxFooterV2(state, onEvent)
        }
    }
}

@Composable
private fun InboxRowV2(
    item: InboxItemV2,
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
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
        onClick = { onEvent(InboxEventV2.ItemClicked(item.id)) },
        modifier = Modifier.testTag("inbox-row-${item.id}"),
        highlighted = item.id == state.focusedId,
        contextMenuItems = buildList {
            add(
                ThreadPopoverEntryV2.Item(
                    label = "打开",
                    onClick = { onEvent(InboxEventV2.ItemClicked(item.id)) },
                ),
            )
            if (!item.read) {
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "标为已读",
                        onClick = { onEvent(InboxEventV2.MarkRead(item.id)) },
                    ),
                )
            }
            add(ThreadPopoverEntryV2.Divider)
            add(
                ThreadPopoverEntryV2.Item(
                    label = "删除通知",
                    destructive = true,
                    onClick = { onEvent(InboxEventV2.Delete(item.id)) },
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
                onClick = { onEvent(InboxEventV2.Delete(item.id)) },
                size = ThreadIconButtonSizeV2.Compact,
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
private fun InboxFooterV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == InboxLoadPhaseV2.Ready
        ) {
            delay(INBOX_LOAD_MORE_DWELL_MS)
            onEvent(InboxEventV2.LoadMore)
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
                    onClick = { onEvent(InboxEventV2.Retry) },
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
private fun InboxSkeletonV2() {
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
private fun InboxEmptyV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReasonV2.FilteredEmpty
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
                    onClick = { onEvent(InboxEventV2.SelectFilter(InboxFilterKindV2.All)) },
                    text = "查看全部",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(InboxEventV2.Retry) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
