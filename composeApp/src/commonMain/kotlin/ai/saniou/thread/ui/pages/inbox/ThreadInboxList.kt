package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.ui.app.ThreadListAutoLoad
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Row actions the list pane raises; the page owns the coroutines behind them. */
internal class InboxListCallbacks(
    val onSelectTab: (InboxTab) -> Unit,
    val onOpenEvent: (InboxEvent) -> Unit,
    val onUnmuteClick: (InboxEvent) -> Unit,
    val onMarkAllRead: () -> Unit,
    val onClearClick: () -> Unit,
    val onLoadMore: () -> Unit,
    val onRetry: () -> Unit,
)

/**
 * The list column: title, real 全部已读 / 清空 actions, kind tabs (compact only), the day
 * sections and the paging footer.
 *
 * The tabs are dropped in the wide layout because the rail already carries the same five
 * filters; two live selectors for one filter would only disagree.
 */
@Composable
internal fun InboxEventList(
    tab: InboxTab,
    events: List<InboxEvent>,
    sections: List<InboxSection>,
    nowMs: Long,
    loading: Boolean,
    clearing: Boolean,
    error: String?,
    hasMore: Boolean,
    selectedId: String?,
    showTitle: Boolean,
    showTabs: Boolean,
    callbacks: InboxListCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val listState = rememberLazyListState()
    ThreadListAutoLoad(
        listState = listState,
        enabled = hasMore && !loading && error == null,
        loadKey = tab.id,
        onLoad = callbacks.onLoadMore,
    )
    Column(modifier = modifier) {
        // The wide layout's rail already prints 消息, so the list only adds the actions
        // there; the compact layout keeps the page title in this row.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            if (showTitle) {
                BasicText(
                    text = "消息",
                    style = typography.display.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(Modifier.weight(1f))
            }
            ThreadButton(
                text = "全部已读",
                onClick = callbacks.onMarkAllRead,
                enabled = !clearing,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "清空",
                onClick = callbacks.onClearClick,
                enabled = events.isNotEmpty() && !clearing,
                loading = clearing,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
        if (showTabs) {
            ThreadTabs(
                items = InboxTab.entries.map { ThreadTabItem(it.id, it.label) },
                selectedId = tab.id,
                onSelect = { id -> callbacks.onSelectTab(InboxTab.entries.first { it.id == id }) },
                stretch = false,
                modifier = Modifier.padding(top = spacing.s8),
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = spacing.s8),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (events.isEmpty() && !loading && error == null) {
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        ThreadEmpty(
                            title = when (tab) {
                                InboxTab.All -> "消息箱是空的"
                                InboxTab.Likes -> "没有点赞消息"
                                else -> "没有${tab.label}消息"
                            },
                            message = "收到新的互动后会出现在这里。",
                        )
                    }
                }
            }
            sections.forEach { section ->
                item(key = "day-${section.events.first().id}") {
                    InboxDayHeader(section.bucket)
                }
                items(section.events, key = { event -> event.id }) { event ->
                    InboxRow(
                        event = event,
                        nowMs = nowMs,
                        selected = event.id == selectedId,
                        onUnmuteClick = { callbacks.onUnmuteClick(event) },
                        onClick = { callbacks.onOpenEvent(event) },
                    )
                }
            }
            item {
                when {
                    error != null -> Column {
                        BasicText(
                            text = "操作失败：$error",
                            style = typography.meta.copy(color = colors.danger),
                        )
                        ThreadButton(
                            text = "重试",
                            onClick = callbacks.onRetry,
                            variant = ThreadButtonVariant.Secondary,
                            size = ThreadButtonSize.Small,
                        )
                    }

                    loading -> BasicText(
                        text = "正在读取…",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )

                    hasMore -> ThreadSkeletonRow()

                    events.isNotEmpty() -> BasicText(
                        text = "没有更多了",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
            }
        }
    }
}

/** The 1dp pane separator of the shell, never a card edge. */
@Composable
internal fun InboxHairline() {
    Box(
        Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ThreadTheme.colors.hairline),
    )
}
