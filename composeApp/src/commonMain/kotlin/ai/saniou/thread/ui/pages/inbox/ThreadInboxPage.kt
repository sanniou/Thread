package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.launch

/** Inbox storage and the one navigation callback a row needs. */
class ThreadInboxDependencies(
    val inboxRepository: InboxRepository,
    val inboxPagingRepository: InboxPagingRepository,
    /**
     * Opens the event's real target when one exists.
     *
     * The page still marks the row read first; opening is an additional action, never a
     * replacement for that write. The host decides which [InboxEvent.reference] kinds map
     * to a forum topic and simply does nothing for a kind it cannot route.
     */
    val onOpen: ((InboxEvent) -> Unit)? = null,
)

private enum class InboxTab(val id: String, val label: String, val unreadOnly: Boolean) {
    All("all", "全部", false),
    Unread("unread", "未读", true),
}

/**
 * 消息：真实的 Inbox 事件，按状态过滤并按天分组。
 *
 * Reads are keyset-paged; a row's click marks that row read on the server-backed
 * store, and 全部已读 calls the repository's real mark-all for the current filter.
 */
@Composable
fun ThreadInboxPage(
    dependencies: ThreadInboxDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(InboxTab.All) }
    var events by remember { mutableStateOf(emptyList<InboxEvent>()) }
    var next by remember { mutableStateOf<PageToken?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val filter = InboxFilter(unreadOnly = tab.unreadOnly)

    suspend fun load(append: Boolean) {
        if (loading) return
        loading = true
        error = null
        val request = PageRequest(
            anchor = if (append && next != null) PageAnchor.After(next!!) else PageAnchor.Start,
            limit = 40,
            queryFingerprint = "inbox-${tab.id}",
        )
        dependencies.inboxPagingRepository.getInboxPage(filter, request).fold(
            onSuccess = { page ->
                events = if (append) events + page.items else page.items
                next = page.next
            },
            onFailure = { failure -> error = failure.message ?: "读取失败" },
        )
        loading = false
    }

    LaunchedEffect(tab) {
        events = emptyList()
        next = null
        load(append = false)
    }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = spacing.s24)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("消息", style = typography.display.copy(color = colors.ink))
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            ThreadButton(
                text = "全部已读",
                onClick = {
                    scope.launch {
                        dependencies.inboxRepository.markAllRead(filter)
                        load(append = false)
                    }
                },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
            )
        }
        ThreadTabs(
            items = InboxTab.entries.map { ThreadTabItem(it.id, it.label) },
            selectedId = tab.id,
            onSelect = { id -> tab = InboxTab.entries.first { it.id == id } },
            stretch = false,
            modifier = Modifier.padding(top = spacing.s8),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = spacing.s12),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (events.isEmpty() && !loading && error == null) {
                item {
                    ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
                        BasicText(
                            if (tab == InboxTab.Unread) "没有未读消息。" else "消息箱是空的。",
                            style = typography.body.copy(color = colors.inkSecondary),
                        )
                    }
                }
            }
            items(events, key = { it.id }) { event ->
                InboxRow(
                    event = event,
                    onClick = {
                        val open = dependencies.onOpen
                        scope.launch {
                            try {
                                dependencies.inboxRepository.markRead(event.id, true)
                                events = events.map {
                                    if (it.id == event.id) it.copy(readAt = Clock.System.now()) else it
                                }
                            } finally {
                                // Navigation happens after the write: leaving this composable
                                // cancels [scope], so doing it first could drop the mark-read.
                                // `finally` still opens the row if the write itself failed.
                                open?.invoke(event)
                            }
                        }
                    },
                )
            }
            item {
                when {
                    error != null -> Column {
                        BasicText(
                            "读取失败：$error",
                            style = typography.meta.copy(color = colors.danger),
                        )
                        ThreadButton(
                            text = "重试",
                            onClick = { scope.launch { load(append = false) } },
                            variant = ThreadButtonVariant.Secondary,
                            size = ThreadButtonSize.Small,
                        )
                    }

                    loading -> BasicText("正在读取…", style = typography.meta.copy(color = colors.inkMuted))

                    next != null -> ThreadButton(
                        text = "加载更多",
                        onClick = { scope.launch { load(append = true) } },
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Small,
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxRow(event: InboxEvent, onClick: () -> Unit) {
    val meta = buildString {
        append(event.sourceId)
        append(" · ")
        append(
            relativeTimeLabelV2(
                nowEpochMs = Clock.System.now().toEpochMilliseconds(),
                thenEpochMs = event.occurredAt.toEpochMilliseconds(),
            ) ?: "",
        )
        event.actorName?.let { append(" · $it") }
    }
    ThreadRow(
        title = event.title,
        variant = ThreadRowVariant.Notification,
        meta = meta,
        description = event.summary,
        unread = event.readAt == null,
        onClick = onClick,
        trailing = {
            if (event.muted) {
                BasicText(
                    "已静音",
                    style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        },
    )
}
