package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.LocalPageRequests
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.feature.library.LibraryQuery
import ai.saniou.thread.feature.wiring.sourceIdOrEmpty
import ai.saniou.thread.domain.model.forum.Topic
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The three local stores the shelf reads; the paged pair is keyset, no Pager needed. */
class ThreadLibraryDependencies(
    val historyRepository: HistoryRepository,
    val readLaterRepository: ReadLaterRepository,
    val postDraftRepository: PostDraftRepository? = null,
    /**
     * Host-supplied user-facing name for a source id (`discourse` → `Discourse`).
     *
     * A stored forum topic carries its source id in `sourceName`, so that field is
     * never printed. Returning null means the host knows no display name, and the
     * row omits its source line instead of showing an identifier.
     */
    val sourceLabel: (String) -> String? = { null },
    /**
     * The source's own declarations for a stored row's source id.
     *
     * History rows are snapshots of a forum topic, so an A岛 row can still store the payload
     * sentinels 无标题. The shelf resolves them through the source's capabilities instead of
     * printing them; an unknown source keeps the conservative default.
     */
    val capabilitiesOf: (String) -> SourceCapabilities = { SourceCapabilities.Default },
    /**
     * Resumes one stored draft in the real editor. The page does not build a
     * composer; without this callback the 继续编辑 action is hidden.
     */
    val onResumeDraft: ((SavedPostDraft) -> Unit)? = null,
    /**
     * Deletes one stored draft, normally through `PostDraftRepository.discard`.
     * Without this callback the page calls `discard(draft.key)` on
     * [postDraftRepository]; the 删除 action is hidden only when neither is
     * available, rather than no-oping.
     */
    val onDeleteDraft: ((SavedPostDraft) -> Unit)? = null,
    /**
     * Opens one history row's target when the host can route it.
     *
     * The item is handed over as-is: a post carries its board and topic ids, a reply
     * carries a topic id but no board, and an article is not a forum topic at all. Only the
     * two forum kinds are made clickable; an article row stays inert rather than offering a
     * button that could not open anything. Read-later rows deliberately stay
     * non-navigable because the dependency carries no route for them.
     */
    val onOpen: ((HistoryItem) -> Unit)? = null,
    /** NMB's cloud subscription set; null keeps the 订阅 rail row absent. */
    val subscriptionRepository: SubscriptionRepository? = null,
    /** Opens one subscription row's topic in the reader; null keeps rows inert. */
    val onOpenSubscription: ((Topic) -> Unit)? = null,
    /**
     * Real saved bookmarks (收藏), keyset-paged by the same repository the old Library
     * used. Null hides the 收藏 section so a host without the binding never paints an
     * empty shelf that looks like "no bookmarks".
     */
    val bookmarkDependencies: LibraryDependencies? = null,
    /** Opens one bookmark row (a topic/floor/article); null keeps the row static. */
    val onOpenBookmark: ((LibraryItem) -> Unit)? = null,
    /** Opens one read-later row when its stored target is routable; null keeps it static. */
    val onOpenReadLater: ((ReadLaterItem) -> Unit)? = null,
)

private sealed interface LibraryRow {
    data class History(val item: HistoryItem) : LibraryRow
    data class Saved(val item: ReadLaterItem) : LibraryRow
}

/**
 * 书架：历史 / 稍后读 / 草稿箱，三栏都读持久化数据。
 *
 * Paging is the repository's own opaque token: the page asks for the next token and
 * never computes a page number. A failed read shows the failure, not an empty shelf.
 * Draft deletion asks first and then hands the row to the host's real discard
 * callback; the row disappears only when the draft store emits a new list.
 */
@Composable
fun ThreadLibraryPage(
    dependencies: ThreadLibraryDependencies,
    modifier: Modifier = Modifier,
    /** ⌘R / F5 from the workspace key handler: re-read the open section. */
    refreshRequest: Int = 0,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var section by remember { mutableStateOf(LibrarySection.History) }
    var rows by remember { mutableStateOf(emptyList<LibraryRow>()) }
    var next by remember { mutableStateOf<PageToken?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<SavedPostDraft?>(null) }
    var draftError by remember { mutableStateOf<String?>(null) }
    // Real page totals reported by the stores; absent until the first page settles.
    var historyTotal by remember { mutableStateOf<Long?>(null) }
    var readLaterTotal by remember { mutableStateOf<Long?>(null) }
    var bookmarkRows by remember { mutableStateOf(emptyList<LibraryItem>()) }
    var bookmarkToken by remember { mutableStateOf<PageToken?>(null) }
    var bookmarkTotal by remember { mutableStateOf<Long?>(null) }
    var bookmarkLoading by remember { mutableStateOf(false) }
    var bookmarkError by remember { mutableStateOf<String?>(null) }
    // The store's own count is readable without loading the first page, so the rail can
    // show 稍后读's real size before that section is ever opened.
    val readLaterCount by androidx.compose.runtime.produceState<Long?>(null) {
        dependencies.readLaterRepository.observeCount().collect { value = it }
    }
    val canDeleteDraft = dependencies.onDeleteDraft != null ||
        dependencies.postDraftRepository != null
    val drafts by (dependencies.postDraftRepository?.observeAll()
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(initial = emptyList<SavedPostDraft>())
    val nowMs = remember(rows, drafts) { Clock.System.now().toEpochMilliseconds() }

    suspend fun load(append: Boolean) {
        if (loading) return
        loading = true
        try {
            error = null
            val anchor = if (append && next != null) PageAnchor.After(next!!) else PageAnchor.Start
            // The fingerprint is the repository's own canonical one, produced by the same
            // helper the validator uses; a page-local string here is always a StalePageToken.
            val result = when (section) {
                LibrarySection.History -> dependencies.historyRepository
                    .getHistoryPage(
                        typeFilter = null,
                        request = LocalPageRequests.history(typeFilter = null, anchor = anchor),
                    )
                    .map { page ->
                        Triple(page.items.map { LibraryRow.History(it) }, page.next, page.totalItems)
                    }
                LibrarySection.ReadLater -> dependencies.readLaterRepository
                    .getPage(LocalPageRequests.readLater(anchor = anchor))
                    .map { page ->
                        Triple(page.items.map { LibraryRow.Saved(it) }, page.next, page.totalItems)
                    }
                LibrarySection.Drafts, LibrarySection.Subscription, LibrarySection.Bookmarks -> return
            }
            result.fold(
                onSuccess = { (pageRows, token, total) ->
                    rows = if (append) rows + pageRows else pageRows
                    next = token
                    if (section == LibrarySection.History) {
                        historyTotal = total
                    } else if (section == LibrarySection.ReadLater) {
                        readLaterTotal = total
                    }
                },
                onFailure = { failure -> error = failure.message ?: "读取失败" },
            )
        } finally {
            // A tab switch cancels this coroutine; the flag must not stay set and
            // block the new tab's load.
            loading = false
        }
    }

    suspend fun loadBookmarks(append: Boolean) {
        val deps = dependencies.bookmarkDependencies ?: return
        if (bookmarkLoading) return
        bookmarkLoading = true
        bookmarkError = null
        try {
            val query = LibraryQuery(
                anchor = if (append && bookmarkToken != null) PageAnchor.After(bookmarkToken!!) else PageAnchor.Start,
            )
            deps.load(query).fold(
                onSuccess = { page ->
                    bookmarkRows = if (append) bookmarkRows + page.items else page.items
                    bookmarkToken = page.nextToken
                    bookmarkTotal = page.totalCount.toLong()
                },
                onFailure = { failure -> bookmarkError = failure.message ?: "读取收藏失败" },
            )
        } finally {
            bookmarkLoading = false
        }
    }

    LaunchedEffect(refreshRequest) {
        if (refreshRequest != 0 && section != LibrarySection.Drafts &&
            section != LibrarySection.Subscription
        ) {
            if (section == LibrarySection.Bookmarks) loadBookmarks(append = false) else load(append = false)
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(section) {
        rows = emptyList()
        next = null
        draftError = null
        listState.scrollToItem(0)
        when (section) {
            LibrarySection.Bookmarks -> {
                bookmarkRows = emptyList()
                bookmarkToken = null
                loadBookmarks(append = false)
            }
            LibrarySection.Drafts, LibrarySection.Subscription -> Unit
            else -> load(append = false)
        }
    }
    // Reading down to the last row fetches the next page instead of requiring a trip to
    // the 加载更多 button; the button stays for a failed page and for keyboard users.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (last, total) ->
                if (section == LibrarySection.Bookmarks) {
                    if (total > 0 && last >= total - 2 && bookmarkToken != null &&
                        !bookmarkLoading && bookmarkError == null
                    ) {
                        loadBookmarks(append = true)
                    }
                } else if (total > 0 && last >= total - 2 && next != null && !loading && error == null) {
                    load(append = true)
                }
            }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            LibrarySectionRail(
                selected = section,
                hideBookmarks = dependencies.bookmarkDependencies == null,
                counts = buildMap {
                    bookmarkTotal?.let { put(LibrarySection.Bookmarks, it) }
                    historyTotal?.let { put(LibrarySection.History, it) }
                    (readLaterCount ?: readLaterTotal)?.let { put(LibrarySection.ReadLater, it) }
                    // Drafts are observed as a whole list, so its size is the real count.
                    put(LibrarySection.Drafts, drafts.size.toLong())
                },
                onSelect = { next -> section = next },
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(ThreadTheme.colors.hairline),
            )
            Column(Modifier.fillMaxSize().padding(horizontal = spacing.s24)) {
                LibrarySectionHeader(
                    section = section,
                    count = when (section) {
                        LibrarySection.Bookmarks -> bookmarkTotal
                        LibrarySection.History -> historyTotal
                        LibrarySection.ReadLater -> readLaterCount ?: readLaterTotal
                        LibrarySection.Drafts -> drafts.size.toLong()
                        LibrarySection.Subscription -> null
                    },
                )
                if (section == LibrarySection.Subscription) {
                    SubscriptionLibrarySection(
                        repository = dependencies.subscriptionRepository,
                        onOpen = dependencies.onOpenSubscription,
                        capabilitiesOf = dependencies.capabilitiesOf,
                    )
                } else LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = spacing.s8),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    when (section) {
                        LibrarySection.Subscription -> Unit

                        LibrarySection.Bookmarks -> {
                            if (bookmarkRows.isEmpty() && !bookmarkLoading && bookmarkError == null) {
                                item {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        ThreadEmpty(
                                            title = "还没有收藏",
                                            message = "在帖子里收藏主题或楼层后会出现在这里。",
                                        )
                                    }
                                }
                            }
                            items(
                                count = bookmarkRows.size,
                                key = { index -> "bookmark:${bookmarkRows[index].bookmark.id}" },
                            ) { index ->
                                val row = bookmarkRows[index]
                                BookmarkLibraryRow(
                                    item = row,
                                    sourceLabel = dependencies.sourceLabel,
                                    nowMs = nowMs,
                                    onClick = dependencies.onOpenBookmark?.let { open -> { open(row) } },
                                )
                            }
                            item {
                                when {
                                    bookmarkError != null -> Column {
                                        BasicText(
                                            text = "读取失败：$bookmarkError",
                                            style = typography.meta.copy(color = colors.danger),
                                        )
                                        ThreadButton(
                                            text = "重试",
                                            onClick = { scope.launch { loadBookmarks(append = false) } },
                                            variant = ThreadButtonVariant.Secondary,
                                            size = ThreadButtonSize.Small,
                                        )
                                    }

                                    bookmarkLoading -> BasicText(
                                        text = "正在读取…",
                                        style = typography.meta.copy(color = colors.inkMuted),
                                    )

                                    bookmarkToken != null -> ThreadButton(
                                        text = "加载更多",
                                        onClick = { scope.launch { loadBookmarks(append = true) } },
                                        variant = ThreadButtonVariant.Secondary,
                                        size = ThreadButtonSize.Small,
                                    )

                                    bookmarkRows.isNotEmpty() -> BasicText(
                                        text = "没有更多了",
                                        style = typography.meta.copy(color = colors.inkMuted),
                                    )
                                }
                            }
                        }

                        LibrarySection.Drafts -> {
                            if (draftError != null) {
                                item {
                                    BasicText(
                                        text = "删除失败：$draftError",
                                        style = typography.meta.copy(color = colors.danger),
                                    )
                                }
                            }
                            if (drafts.isEmpty()) {
                                item {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        ThreadEmpty(
                                            title = "草稿箱是空的",
                                            message = "发帖时写了一半的内容会自动保存在这里。",
                                        )
                                    }
                                }
                            } else {
                                items(drafts, key = { it.key.stableKey }) { draft ->
                                    DraftLibraryRow(
                                        draft = draft,
                                        nowMs = nowMs,
                                        onResume = dependencies.onResumeDraft,
                                        onRequestDelete = if (canDeleteDraft) {
                                            { target: SavedPostDraft -> pendingDelete = target }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }

                        LibrarySection.History, LibrarySection.ReadLater -> {
                            if (rows.isEmpty() && !loading && error == null) {
                                item {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        if (section == LibrarySection.History) {
                                            ThreadEmpty(
                                                title = "还没有阅读记录",
                                                message = "打开帖子或文章后会出现在这里。",
                                            )
                                        } else {
                                            ThreadEmpty(
                                                title = "稍后读是空的",
                                                message = "在帖子里点收藏旁边的稍后读即可保存。",
                                            )
                                        }
                                    }
                                }
                            }
                            items(
                                count = rows.size,
                                key = { index ->
                                    when (val row = rows[index]) {
                                        is LibraryRow.History -> "history:${row.item.uniqueId}"
                                        is LibraryRow.Saved -> "saved:${row.item.id}"
                                    }
                                },
                            ) { index ->
                                when (val row = rows[index]) {
                                    is LibraryRow.History -> HistoryLibraryRow(
                                        item = row.item,
                                        capabilities = dependencies.capabilitiesOf(
                                            row.item.sourceIdOrEmpty(),
                                        ),
                                        sourceLabel = dependencies.sourceLabel,
                                        nowMs = nowMs,
                                        onClick = dependencies.onOpen?.let { open ->
                                            if (row.item is HistoryPost || row.item is HistoryReply) {
                                                { open(row.item) }
                                            } else {
                                                null
                                            }
                                        },
                                    )

                                    is LibraryRow.Saved -> ReadLaterLibraryRow(
                                        item = row.item,
                                        sourceLabel = dependencies.sourceLabel,
                                        nowMs = nowMs,
                                        onClick = dependencies.onOpenReadLater?.let { open ->
                                            { open(row.item) }
                                        },
                                    )
                                }
                            }
                            item {
                                when {
                                    error != null -> Column {
                                        BasicText(
                                            text = "读取失败：$error",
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

                                    rows.isNotEmpty() -> BasicText(
                                        text = "没有更多了",
                                        style = typography.meta.copy(color = colors.inkMuted),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val draft = pendingDelete
        ThreadDialog(
            visible = draft != null,
            onDismiss = { pendingDelete = null },
            title = "删除草稿？",
            actions = {
                ThreadButton(
                    text = "取消",
                    onClick = { pendingDelete = null },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
                ThreadButton(
                    text = "删除",
                    onClick = {
                        val target = draft
                        pendingDelete = null
                        if (target != null) {
                            val hostDelete = dependencies.onDeleteDraft
                            val repository = dependencies.postDraftRepository
                            if (hostDelete != null) {
                                hostDelete(target)
                            } else if (repository != null) {
                                scope.launch {
                                    draftError = null
                                    try {
                                        repository.discard(target.key)
                                    } catch (cancellation: CancellationException) {
                                        throw cancellation
                                    } catch (failure: Throwable) {
                                        draftError = failure.message ?: "删除草稿失败"
                                    }
                                }
                            }
                        }
                    },
                    variant = ThreadButtonVariant.Danger,
                    size = ThreadButtonSize.Small,
                )
            },
        ) {
            BasicText(
                text = "这份草稿会从本机删除，且无法恢复。",
                style = typography.body.copy(color = colors.inkSecondary),
            )
        }
    }
}
