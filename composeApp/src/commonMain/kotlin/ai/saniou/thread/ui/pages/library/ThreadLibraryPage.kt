package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.launch

/** The two local stores the shelf reads; both are keyset-paged, no Pager needed. */
class ThreadLibraryDependencies(
    val historyRepository: HistoryRepository,
    val readLaterRepository: ReadLaterRepository,
    val postDraftRepository: PostDraftRepository? = null,
    /**
     * Opens one history row's target when the host can route it.
     *
     * The item is handed over as-is: a post carries its board and topic ids, a reply
     * carries a topic id but no board, and an article is not a forum topic at all. Only the
     * two forum kinds are made clickable; an article row stays inert rather than offering a
     * button that could not open anything. Drafts and 稍后读 deliberately stay
     * non-navigable.
     */
    val onOpen: ((HistoryItem) -> Unit)? = null,
)

private enum class LibraryTab(val label: String, val id: String) {
    History("历史", "history"),
    ReadLater("稍后读", "read-later"),
    Drafts("草稿箱", "drafts"),
}

private sealed interface LibraryRow {
    data class History(val item: HistoryItem) : LibraryRow
    data class Saved(val item: ReadLaterItem) : LibraryRow
}

/**
 * 书架：历史 / 稍后读，两栏都读持久化数据。
 *
 * Paging is the repository's own opaque token: the page asks for the next token and
 * never computes a page number. A failed read shows the failure, not an empty shelf.
 */
@Composable
fun ThreadLibraryPage(
    dependencies: ThreadLibraryDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(LibraryTab.History) }
    var rows by remember { mutableStateOf(emptyList<LibraryRow>()) }
    var next by remember { mutableStateOf<PageToken?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val drafts by (dependencies.postDraftRepository?.observeAll()
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(initial = emptyList<SavedPostDraft>())

    suspend fun load(append: Boolean) {
        if (loading) return
        loading = true
        error = null
        val anchor = if (append && next != null) PageAnchor.After(next!!) else PageAnchor.Start
        val request = PageRequest(
            anchor = anchor,
            limit = 30,
            queryFingerprint = "library-${tab.id}",
        )
        val result = when (tab) {
            LibraryTab.History -> dependencies.historyRepository
                .getHistoryPage(typeFilter = null, request = request)
                .map { page -> page.items.map { LibraryRow.History(it) } to page.next }
            LibraryTab.ReadLater -> dependencies.readLaterRepository
                .getPage(request)
                .map { page -> page.items.map { LibraryRow.Saved(it) } to page.next }
            LibraryTab.Drafts -> return
        }
        result.fold(
            onSuccess = { (pageRows, token) ->
                rows = if (append) rows + pageRows else pageRows
                next = token
            },
            onFailure = { failure -> error = failure.message ?: "读取失败" },
        )
        loading = false
    }

    LaunchedEffect(tab) {
        rows = emptyList()
        next = null
        if (tab != LibraryTab.Drafts) load(append = false)
    }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = spacing.s24)) {
        BasicText(
            "书架",
            style = typography.display.copy(color = colors.ink),
            modifier = Modifier.padding(top = spacing.s16, bottom = spacing.s12),
        )
        ThreadTabs(
            items = LibraryTab.entries.map { ThreadTabItem(it.id, it.label) },
            selectedId = tab.id,
            onSelect = { id -> tab = LibraryTab.entries.first { it.id == id } },
            stretch = false,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            if (tab == LibraryTab.Drafts) {
                if (drafts.isEmpty()) {
                    item {
                        ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
                            BasicText(
                                "草稿箱是空的。发帖时写了一半的内容会自动保存在这里。",
                                style = typography.body.copy(color = colors.inkSecondary),
                            )
                        }
                    }
                } else {
                    items(drafts.size) { index -> DraftRow(drafts[index]) }
                }
                item { }
            } else if (rows.isEmpty() && !loading && error == null) {
                item {
                    ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
                        BasicText(
                            if (tab == LibraryTab.History) {
                                "还没有阅读记录。打开帖子或文章后会出现在这里。"
                            } else {
                                "稍后读是空的。在帖子里点收藏旁边的稍后读即可保存。"
                            },
                            style = typography.body.copy(color = colors.inkSecondary),
                        )
                    }
                }
            }
            if (tab != LibraryTab.Drafts) {
            items(rows.size) { index ->
                when (val row = rows[index]) {
                    is LibraryRow.History -> HistoryRow(
                        item = row.item,
                        onClick = dependencies.onOpen?.let { open ->
                            if (row.item is HistoryPost || row.item is HistoryReply) {
                                { open(row.item) }
                            } else {
                                null
                            }
                        },
                    )

                    is LibraryRow.Saved -> SavedRow(row.item)
                }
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

                    rows.isNotEmpty() -> BasicText(
                        "没有更多了",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun DraftRow(draft: SavedPostDraft) {
    val title = draft.draft.title?.takeIf { it.isNotBlank() }
        ?: draft.draft.content.lineSequence().firstOrNull()?.take(40)?.takeIf { it.isNotBlank() }
        ?: "未命名草稿"
    val meta = buildString {
        append(draft.key.sourceId)
        append(" · ")
        append(
            relativeTimeLabelV2(
                nowEpochMs = Clock.System.now().toEpochMilliseconds(),
                thenEpochMs = draft.updatedAtEpochMillis,
            ) ?: "",
        )
    }
    ThreadRow(
        title = title,
        meta = meta,
        description = draft.draft.content.take(80).ifBlank { null },
        onClick = null,
    )
}

@Composable
private fun HistoryRow(item: HistoryItem, onClick: (() -> Unit)?) {
    val colors = ThreadTheme.colors
    val title: String = when (item) {
        is HistoryPost -> item.post.title
        is HistoryArticle -> item.article.title
        is HistoryReply -> item.topicTitle
    } ?: ""
    val source = when (item) {
        is HistoryPost -> item.post.sourceName
        is HistoryArticle -> item.sourceName
        is HistoryReply -> item.sourceId
    }
    val meta = buildString {
        append(source)
        append(" · ")
        append(
            relativeTimeLabelV2(
                nowEpochMs = Clock.System.now().toEpochMilliseconds(),
                thenEpochMs = item.accessTime.toEpochMilliseconds(),
            ) ?: "",
        )
        if (item is HistoryPost && item.position != null) append(" · 第 ${item.position} 楼")
    }
    ThreadRow(
        title = title,
        variant = ThreadRowVariant.Thread,
        meta = meta,
        description = when (item) {
            is HistoryArticle -> item.article.description
            else -> null
        },
        leading = (item as? HistoryArticle)?.article?.imageUrl?.let { imageUrl ->
            {
                ThreadRemoteImage(
                    url = imageUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(width = 56.dp, height = 40.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun SavedRow(item: ReadLaterItem) {
    val meta = buildString {
        append(item.sourceId)
        append(" · ")
        append(
            relativeTimeLabelV2(
                nowEpochMs = Clock.System.now().toEpochMilliseconds(),
                thenEpochMs = item.createdAt.toEpochMilliseconds(),
            ) ?: "",
        )
    }
    Column {
        ThreadRow(
            title = item.title,
            meta = meta,
            description = item.excerpt,
            onClick = null,
        )
        val url = item.url
        if (url != null) {
            BasicText(
                url,
                style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
    }
}
