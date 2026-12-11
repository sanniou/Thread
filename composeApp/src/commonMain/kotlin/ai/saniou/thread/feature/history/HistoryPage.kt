package ai.saniou.thread.feature.history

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
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

const val HISTORY_PAGE_TAG = "thread-history-page"
private const val LOAD_MORE_DWELL_MS = 400L

/**
 * T8 / History: the keyset-paged reading history.
 *
 * Stateless: [state] comes from [HistoryStore] and every interaction is a
 * [HistoryEvent]. Rows are grouped by the day they were read; the trailing
 * footer requests the next opaque token once it is reached, and a failed page
 * keeps the loaded rows and offers a retry there.
 *
 * The "清空历史" action is confirmed before it writes, and the confirmation names
 * what is cleared (local history only, source content untouched).
 */
@Composable
fun HistoryPage(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val focusRequester = remember { FocusRequester() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(HISTORY_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> when {
                        state.pendingRemovalId != null -> {
                            onEvent(HistoryEvent.CancelRemove)
                            true
                        }

                        state.clearConfirmOpen -> {
                            onEvent(HistoryEvent.CancelClear)
                            true
                        }

                        state.selectedId != null -> {
                            onEvent(HistoryEvent.ClearSelection)
                            true
                        }

                        else -> false
                    }

                    else -> false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            HistoryHeader(state, onEvent)
            HistoryChannelRow(state, onEvent)
            HistoryFilterRow(state, onEvent)
            val banner = state.bannerMessage
            if (banner != null) {
                HistoryInlineBanner(
                    message = banner,
                    onDismiss = { onEvent(HistoryEvent.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> HistorySkeleton()
                    state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                        title = "加载历史失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(HistoryEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.items.isEmpty() -> HistoryEmpty(state, onEvent)
                    else -> HistoryList(state, onEvent)
                }
            }
        }

        HistoryRemoveSheet(state, onEvent)
        HistoryClearSheet(state, onEvent)
    }
}

@Composable
private fun HistoryList(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        state.items
            .groupByDay()
            .forEach { (dayLabel, rows) ->
                item(key = "day-$dayLabel") {
                    ThreadSectionHeader(
                        title = dayLabel,
                        count = rows.size.toString(),
                    )
                }
                rows.forEach { row ->
                    item(key = row.id) {
                        HistoryRowItem(row, state, onEvent)
                    }
                }
            }
        item(key = "history-footer") {
            HistoryFooter(state, onEvent)
        }
    }
}

@Composable
private fun HistoryRowItem(
    row: HistoryRow,
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    ThreadListRow(
        title = row.title,
        meta = "${row.sourceName} · ${row.relativeLabel} · ${row.absoluteLabel}",
        onClick = { onEvent(HistoryEvent.RowClicked(row.id)) },
        selected = state.selectedId == row.id,
        unread = row.unread,
        avatarName = row.title,
        avatarSource = row.source,
        badges = {
            ThreadBadge(
                text = when {
                    row.opensArticle -> "文章"
                    row.isReply -> "发言"
                    else -> "帖子"
                },
                tone = ThreadBadgeTone.Neutral,
            )
            val postLabel = row.postLabel
            if (postLabel != null) {
                ThreadBadge(text = postLabel, tone = ThreadBadgeTone.Neutral)
            } else {
                row.positionLabel?.let { floor ->
                    ThreadBadge(text = "#$floor 楼", tone = ThreadBadgeTone.Neutral)
                }
            }
            if (row.unread) {
                ThreadBadge(text = "未读", tone = ThreadBadgeTone.Accent)
            }
        },
        trailing = {
            // 稍后读 is only offered when the host bound a real writer: a button
            // that cannot write would promise a feature the app does not have.
            if (state.readLaterAvailable && row.canOpen) {
                val saved = row.id in state.savedForLaterIds
                ThreadIconButton(
                    contentDescription = if (saved) "已加入稍后读" else "稍后读",
                    onClick = { onEvent(HistoryEvent.SaveForLater(row.id)) },
                    selected = saved,
                    loading = state.savingForLaterId == row.id,
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Icon(
                        imageVector = if (saved) {
                            Icons.Outlined.Bookmark
                        } else {
                            Icons.Outlined.BookmarkBorder
                        },
                        contentDescription = null,
                    )
                }
            }
            // Removal is only offered for a stored row: a row without a history id
            // cannot be deleted, and a button that cannot work is a lie. A 发言 row
            // is stored in MyReply, so it has its own delete path.
            if (row.historyId > 0L || row.isReply) {
                ThreadIconButton(
                    contentDescription = "移除这条历史",
                    onClick = { onEvent(HistoryEvent.RequestRemove(row.id)) },
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                }
            }
        },
        minHeight = 64.dp,
        contentDescription = "${row.title}，${row.sourceName}，${row.relativeLabel}",
    )
}

@Composable
private fun HistoryFooter(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    LaunchedEffect(state.nextToken, state.phase, state.appendError) {
        if (state.hasMore && state.nextToken != null &&
            state.appendError == null &&
            state.phase == HistoryPhase.Ready
        ) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(HistoryEvent.LoadMore)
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
            state.phase == HistoryPhase.LoadingMore -> {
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
                    onClick = { onEvent(HistoryEvent.Retry) },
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
                text = "没有更多历史了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun HistorySkeleton() {
    val spacing = ThreadTheme.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(6) {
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
private fun HistoryEmpty(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReason.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = if (filtered) {
            "当前类型没有历史记录；切回「全部」可查看所有条目。"
        } else {
            "打开帖子或文章后，阅读记录会按时间出现在这里。"
        },
        primaryAction = {
            if (filtered) {
                ThreadButton(
                    onClick = { onEvent(HistoryEvent.SelectFilter(HistoryFilter.All)) },
                    text = "查看全部",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(HistoryEvent.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Day buckets for the section headers. The label is the row's own day label, so
 * grouping never invents a date the row does not have; rows keep repository order
 * (`accessTime DESC`), which already groups same-day rows together.
 */
private fun List<HistoryRow>.groupByDay(): List<Pair<String, List<HistoryRow>>> =
    buildList {
        var currentLabel: String? = null
        var bucket = mutableListOf<HistoryRow>()
        fun flush() {
            val label = currentLabel ?: return
            if (bucket.isNotEmpty()) add(label to bucket.toList())
            bucket = mutableListOf()
        }
        this@groupByDay.forEach { row ->
            val label = row.relativeLabel.takeIf { it.endsWith("前") } ?: row.absoluteLabel.take(10)
            if (label != currentLabel) {
                flush()
                currentLabel = label
            }
            bucket.add(row)
        }
        flush()
    }
