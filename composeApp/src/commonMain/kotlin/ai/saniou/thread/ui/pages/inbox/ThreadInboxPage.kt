package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.style.TextOverflow
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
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

private const val PAGE_SIZE = 40
private const val CLEAR_BATCH_SIZE = 100
private const val CLEAR_MAX_BATCHES = 20

/**
 * The four board tabs, each one a real repository filter.
 *
 * 回复 / 点赞 / 提及 are [InboxKind] reads (`REPLY`, `LIKE`, `MENTION`). 点赞 used to be
 * `SYSTEM` + a title marker, which matched unrelated system text and missed every
 * Discourse like; [InboxKind.LIKE] is now written by the Discourse notification mapper
 * (types 5 `liked`, 19 `liked_consolidated`) and by Tieba's agree feed, so the tab asks
 * the database for that kind instead of grepping a title.
 *
 * Every tab passes `includeMuted = true`: a muted source is a preference about noise, not
 * a reason to make its stored rows unreachable. Those rows render the 已静音 badge, which
 * is the control that clears the source's mute.
 */
private enum class InboxTab(
    val id: String,
    val label: String,
    val filter: InboxFilter,
) {
    All("all", "全部", InboxFilter(includeMuted = true)),
    Replies("replies", "回复", InboxFilter(kind = InboxKind.REPLY, includeMuted = true)),
    Likes("likes", "点赞", InboxFilter(kind = InboxKind.LIKE, includeMuted = true)),
    Mentions("mentions", "提及", InboxFilter(kind = InboxKind.MENTION, includeMuted = true)),
}

/**
 * 消息：真实的 Inbox 事件，按状态过滤并按天分组。
 *
 * Reads are keyset-paged; a row's click marks that row read on the server-backed
 * store, 全部已读 calls the repository's real mark-all for the active filter, and
 * 清空 deletes every row of that filter through the repository. Both writes are
 * real: no row is hidden client-side to fake either action.
 *
 * The repository pages in `priority DESC, occurredAt DESC`; this page sorts only the
 * window it has loaded by `occurredAt DESC` before grouping it into 今天/昨天/更早, so a
 * day header never repeats. The reorder is display-only — the SQL order and the page
 * tokens are untouched, and priority still decides which rows are fetched first.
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
    var clearing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var unmuteSource by remember { mutableStateOf<String?>(null) }
    var unmuting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val filter = tab.filter

    suspend fun load(append: Boolean) {
        if (loading) return
        loading = true
        error = null
        try {
            val request = PageRequest(
                anchor = if (append && next != null) PageAnchor.After(next!!) else PageAnchor.Start,
                limit = PAGE_SIZE,
                queryFingerprint = "inbox-${tab.id}",
            )
            dependencies.inboxPagingRepository.getInboxPage(filter, request).fold(
                onSuccess = { page ->
                    events = if (append) events + page.items else page.items
                    next = page.next
                },
                onFailure = { failure -> error = failure.message ?: "读取失败" },
            )
        } finally {
            // Cancellation (a tab switch) still lands here, so the next load is never
            // blocked by a loading flag the cancelled call set and never cleared.
            loading = false
        }
    }

    /**
     * Deletes every stored row of the active filter, page by page.
     *
     * [InboxRepository] exposes a single-row delete and no bulk clear, so the page
     * empties the filter through that real write. The batch cap keeps one dialog
     * press bounded; reaching it is reported instead of silently leaving rows.
     */
    suspend fun clearFiltered() {
        if (clearing) return
        clearing = true
        var failureMessage: String? = null
        val activeTab = tab
        try {
            var fullyCleared = false
            var batches = 0
            while (!fullyCleared && batches < CLEAR_MAX_BATCHES) {
                val page = dependencies.inboxPagingRepository.getInboxPage(
                    activeTab.filter,
                    PageRequest(
                        anchor = PageAnchor.Start,
                        limit = CLEAR_BATCH_SIZE,
                        queryFingerprint = "inbox-${activeTab.id}",
                    ),
                ).getOrThrow()
                if (page.items.isEmpty()) {
                    fullyCleared = true
                    break
                }
                page.items.forEach { event -> dependencies.inboxRepository.delete(event.id) }
                fullyCleared = page.next == null
                batches += 1
            }
            if (!fullyCleared) {
                failureMessage = "消息太多，只清空了前面一部分，请再次清空。"
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            failureMessage = failure.message ?: "清空失败"
        } finally {
            clearing = false
            events = emptyList()
            next = null
            // Reload first: load() clears the error slot, so a clear failure is
            // restored after the refreshed page has settled.
            load(append = false)
            if (failureMessage != null) error = failureMessage
        }
    }

    LaunchedEffect(tab) {
        events = emptyList()
        next = null
        load(append = false)
    }

    val nowMs = remember(events) { Clock.System.now().toEpochMilliseconds() }
    val sections = remember(events, nowMs) { inboxSections(events, nowMs) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = spacing.s24)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                BasicText(
                    text = "消息",
                    style = typography.display.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    text = "全部已读",
                    onClick = {
                        scope.launch {
                            val failureMessage = try {
                                dependencies.inboxRepository.markAllRead(filter)
                                null
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (cause: Throwable) {
                                cause.message ?: "操作失败"
                            }
                            // Reload first: load() clears the error slot, so a failed
                            // mark-all is restored after the refreshed page settles.
                            load(append = false)
                            if (failureMessage != null) error = failureMessage
                        }
                    },
                    enabled = !clearing,
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
                ThreadButton(
                    text = "清空",
                    onClick = { confirmClear = true },
                    enabled = events.isNotEmpty() && !clearing,
                    loading = clearing,
                    variant = ThreadButtonVariant.Ghost,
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
                contentPadding = PaddingValues(vertical = spacing.s8),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (events.isEmpty() && !loading && error == null) {
                    item {
                        ThreadSurface(
                            level = ThreadSurfaceLevel.Sunken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            BasicText(
                                text = when (tab) {
                                    InboxTab.All -> "消息箱是空的。"
                                    InboxTab.Likes -> "没有点赞消息。"
                                    else -> "没有${tab.label}消息。"
                                },
                                style = typography.body.copy(color = colors.inkSecondary),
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
                            onUnmuteClick = { unmuteSource = event.sourceId },
                            onClick = {
                                val open = dependencies.onOpen
                                scope.launch {
                                    val marked = try {
                                        dependencies.inboxRepository.markRead(event.id, true)
                                        true
                                    } catch (cancellation: CancellationException) {
                                        throw cancellation
                                    } catch (ignored: Throwable) {
                                        false
                                    }
                                    if (marked) {
                                        events = events.map {
                                            if (it.id == event.id) {
                                                it.copy(readAt = Clock.System.now())
                                            } else {
                                                it
                                            }
                                        }
                                    }
                                    // Navigation happens after the write: leaving this
                                    // composable cancels [scope], so doing it first could
                                    // drop the mark-read. A failed write still opens.
                                    open?.invoke(event)
                                }
                            },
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
                                onClick = { scope.launch { load(append = false) } },
                                variant = ThreadButtonVariant.Secondary,
                                size = ThreadButtonSize.Small,
                            )
                        }

                        loading -> BasicText(
                            text = "正在读取…",
                            style = typography.meta.copy(color = colors.inkMuted),
                        )

                        next != null -> ThreadButton(
                            text = "加载更多",
                            onClick = { scope.launch { load(append = true) } },
                            variant = ThreadButtonVariant.Secondary,
                            size = ThreadButtonSize.Small,
                        )

                        events.isNotEmpty() -> BasicText(
                            text = "没有更多了",
                            style = typography.meta.copy(color = colors.inkMuted),
                        )
                    }
                }
            }
        }

        ThreadDialog(
            visible = confirmClear,
            onDismiss = { if (!clearing) confirmClear = false },
            title = "清空消息？",
            actions = {
                ThreadButton(
                    text = "取消",
                    onClick = { confirmClear = false },
                    enabled = !clearing,
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
                ThreadButton(
                    text = "清空",
                    onClick = {
                        scope.launch {
                            clearFiltered()
                            confirmClear = false
                        }
                    },
                    loading = clearing,
                    variant = ThreadButtonVariant.Danger,
                    size = ThreadButtonSize.Small,
                )
            },
        ) {
            BasicText(
                text = "当前筛选下的消息会从本机删除，且无法恢复。",
                style = typography.body.copy(color = colors.inkSecondary),
            )
        }

        InboxUnmuteDialog(
            visible = unmuteSource != null,
            busy = unmuting,
            onDismiss = { if (!unmuting) unmuteSource = null },
            onConfirm = {
                val source = unmuteSource
                if (source != null) {
                    scope.launch {
                        unmuting = true
                        val failureMessage = try {
                            dependencies.inboxRepository.setSourceMuted(source, false)
                            null
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (cause: Throwable) {
                            cause.message ?: "操作失败"
                        } finally {
                            unmuting = false
                        }
                        unmuteSource = null
                        // Reload first: load() clears the error slot, so a failed unmute is
                        // restored after the refreshed page has settled.
                        load(append = false)
                        if (failureMessage != null) error = failureMessage
                    }
                }
            },
        )
    }
}
