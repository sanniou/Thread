package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.paging.LocalPageRequests
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
    /**
     * Host-supplied user-facing name for a source id (`discourse` → `Discourse`).
     *
     * Null omits the detail pane's 来源 line instead of printing the raw storage id.
     */
    val sourceLabel: ((String) -> String?)? = null,
)

private const val PAGE_SIZE = 40
private const val CLEAR_BATCH_SIZE = 100
private const val CLEAR_MAX_BATCHES = 20

/**
 * 消息：真实的 Inbox 事件，按状态过滤并按天分组。
 *
 * At ≥1024dp the page paints three columns — the kind rail, the event list and the
 * selected event's detail — with the same 1dp hairline separators the Channels workspace
 * uses. Below that it keeps one column: title, kind tabs, list. Both layouts read the same
 * state; only the arrangement changes, never which rows exist.
 *
 * Reads are keyset-paged; a row's click marks that row read on the server-backed store,
 * 全部已读 calls the repository's real mark-all for the active filter, and 清空 deletes
 * every row of that filter through the repository. Both writes are real: no row is hidden
 * client-side to fake either action.
 */
@Composable
fun ThreadInboxPage(
    dependencies: ThreadInboxDependencies,
    modifier: Modifier = Modifier,
    /** ⌘R / F5 from the workspace key handler: re-read the open tab. */
    refreshRequest: Int = 0,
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
    var selectedId by remember { mutableStateOf<String?>(null) }
    val filter = tab.filter

    suspend fun load(append: Boolean) {
        if (loading) return
        loading = true
        error = null
        try {
            // Canonical fingerprint from the same helper the repository validates with:
            // a page-local "inbox-<tab>" string never matched and rejected the first page.
            val request = LocalPageRequests.inbox(
                filter = filter,
                anchor = if (append && next != null) PageAnchor.After(next!!) else PageAnchor.Start,
                limit = PAGE_SIZE,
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
                    LocalPageRequests.inbox(
                        filter = activeTab.filter,
                        anchor = PageAnchor.Start,
                        limit = CLEAR_BATCH_SIZE,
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

    LaunchedEffect(refreshRequest) {
        if (refreshRequest != 0) load(append = false)
    }
    LaunchedEffect(tab) {
        events = emptyList()
        next = null
        selectedId = null
        load(append = false)
    }

    val nowMs = remember(events) { Clock.System.now().toEpochMilliseconds() }
    val sections = remember(events, nowMs) { inboxSections(events, nowMs) }
    val selected = remember(events, selectedId) { events.firstOrNull { it.id == selectedId } }
    val sourceLabel = dependencies.sourceLabel

    /**
     * Selects the row and marks it read.
     *
     * [navigate] is false in the wide layout: there the row click's job is to fill the
     * detail column, and the pane's own 打开原帖 button is the action that leaves the page.
     * In the compact layout the row *is* the open action, so it navigates as before.
     */
    fun openEvent(event: InboxEvent, navigate: Boolean) {
        selectedId = event.id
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
                    if (it.id == event.id) it.copy(readAt = Clock.System.now()) else it
                }
            }
            // Navigation happens after the write: leaving this composable cancels
            // [scope], so doing it first could drop the mark-read. A failed write still
            // opens.
            if (navigate) open?.invoke(event)
        }
    }

    fun callbacks(navigateOnRowClick: Boolean) = InboxListCallbacks(
        onSelectTab = { tab = it },
        onOpenEvent = { event -> openEvent(event, navigate = navigateOnRowClick) },
        onUnmuteClick = { event -> unmuteSource = event.sourceId },
        onMarkAllRead = {
            scope.launch {
                val failureMessage = try {
                    dependencies.inboxRepository.markAllRead(filter)
                    null
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (cause: Throwable) {
                    cause.message ?: "操作失败"
                }
                // Reload first: load() clears the error slot, so a failed mark-all is
                // restored after the refreshed page settles.
                load(append = false)
                if (failureMessage != null) error = failureMessage
            }
        },
        onClearClick = { confirmClear = true },
        onLoadMore = { scope.launch { load(append = true) } },
        onRetry = { scope.launch { load(append = false) } },
    )

    Box(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= ThreadLayout.breakpointThreePane) {
                Row(Modifier.fillMaxSize()) {
                    InboxKindRail(selected = tab, onSelect = { tab = it })
                    InboxHairline()
                    InboxEventList(
                        tab = tab,
                        events = events,
                        sections = sections,
                        nowMs = nowMs,
                        loading = loading,
                        clearing = clearing,
                        error = error,
                        hasMore = next != null,
                        selectedId = selectedId,
                        // The rail already carries the page title; only the actions and
                        // the day-grouped rows belong in this column.
                        showTitle = false,
                        showTabs = false,
                        callbacks = callbacks(navigateOnRowClick = false),
                        modifier = Modifier
                            .width(ThreadLayout.topicListWidth)
                            .fillMaxHeight()
                            .padding(horizontal = spacing.s16)
                            .testTag(ThreadInboxTestTags.List),
                    )
                    InboxHairline()
                    InboxDetailPane(
                        event = selected,
                        nowMs = nowMs,
                        sourceName = selected?.let { sourceLabel?.invoke(it.sourceId) },
                        onOpen = selected?.takeIf { dependencies.onOpen != null }?.let {
                            { dependencies.onOpen?.invoke(it) }
                        },
                        onUnmuteClick = selected?.let { event -> { unmuteSource = event.sourceId } },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    InboxEventList(
                        tab = tab,
                        events = events,
                        sections = sections,
                        nowMs = nowMs,
                        loading = loading,
                        clearing = clearing,
                        error = error,
                        hasMore = next != null,
                        selectedId = null,
                        showTitle = true,
                        showTabs = true,
                        callbacks = callbacks(navigateOnRowClick = true),
                        modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s24),
                    )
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
