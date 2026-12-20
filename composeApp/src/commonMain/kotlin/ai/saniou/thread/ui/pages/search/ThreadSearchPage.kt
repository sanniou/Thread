package ai.saniou.thread.ui.pages.search

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.repository.SearchHistoryRepository
import ai.saniou.thread.domain.source.ForumSearchConnector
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import kotlin.time.Clock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** A search connector paired with the source id it was registered under. */
class SourceSearchConnector(
    val sourceId: String,
    val connector: ForumSearchConnector,
    /**
     * The source's own declarations, so its result rows print the same identity the rest
     * of the app does (NMB = author hash, no portrait disc, no 无名氏/无标题 sentinels).
     */
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
)

/**
 * What the search page needs. Every member is plain data or a plain callback: the page
 * owns the coroutine that fans out to the connectors on submit.
 *
 * [sourceLabel] is the host's user-facing name for a source id (`discourse` → `Discourse`);
 * connectors stay label-free so no UI text leaks into the data layer.
 *
 * [searchHistory] is the device's own query log. It is the only honest source for the
 * empty state's 热门搜索 row: when it is null or empty that row is omitted entirely, because
 * the app persists no other query signal.
 */
class ThreadSearchDependencies(
    val connectors: List<SourceSearchConnector> = emptyList(),
    val sourceLabel: (String) -> String = { it },
    val onOpenTopic: (sourceId: String, topic: Topic) -> Unit = { _, _ -> },
    val onOpenComment: (sourceId: String, comment: Comment) -> Unit = { _, _ -> },
    val onOpenUser: (sourceId: String, author: Author) -> Unit = { _, _ -> },
    val onOpenChannel: (sourceId: String, channel: Channel) -> Unit = { _, _ -> },
    /** A 标签 row opens the tag page of the source that answered it. */
    val onOpenTag: (sourceId: String, tag: String) -> Unit = { _, _ -> },
    /** Leaves the search surface; null clears the query in place instead. */
    val onCancel: (() -> Unit)? = null,
    val searchHistory: SearchHistoryRepository? = null,
    /** Boards offered in the empty-state 相关版块 block; empty omits the block. */
    val relatedChannels: List<Channel> = emptyList(),
)

internal enum class SearchTab(
    val id: String,
    val label: String,
    val typeFilter: SearchTypeFilter?,
) {
    All("all", "全部", null),
    Topics("topics", "帖子", SearchTypeFilter.TOPIC),
    Users("users", "用户", SearchTypeFilter.USER),
    Channels("channels", "板块", SearchTypeFilter.CATEGORY),
    Tags("tags", "标签", SearchTypeFilter.TAG),
}

/**
 * 搜索：顶部搜索框 + 全部 / 帖子 / 用户 / 板块 / 标签，结果来自每个已配置来源的真实
 * [ForumSearchConnector]。
 *
 * A source is queried with its rich token page first (`searchPage`) and falls back to the
 * grouped first page (`search`) only when the rich route reports "unsupported". Any other
 * failure is printed under that source's own name, so a dead tunnel never looks like
 * "no results". Results from every source are merged and de-duplicated by source + id.
 *
 * Search runs on submit and on a tab change; typing alone never fires a request.
 */
@Composable
fun ThreadSearchPage(
    dependencies: ThreadSearchDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val searchFocus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(SearchTab.All) }
    var rows by remember { mutableStateOf(emptyList<SearchRow>()) }
    // Per-tab counts of the *current* result set. Empty until an answer really carries
    // them: a tab without an entry prints its bare label instead of a made-up number.
    var counts by remember { mutableStateOf(emptyMap<SearchTab, Int>()) }
    var failures by remember { mutableStateOf(emptyList<SourceFailure>()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var requestSeq by remember { mutableStateOf(0) }
    // 本机查询历史；空历史时 热门搜索 整段不渲染，而不是拿别的东西凑。
    val recentQueries by (dependencies.searchHistory?.observeRecent()
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(initial = emptyList<String>())

    fun clearResults() {
        requestSeq += 1
        rows = emptyList()
        counts = emptyMap()
        failures = emptyList()
        searched = false
        loading = false
    }

    suspend fun performSearch(term: String, targetTab: SearchTab) {
        val normalized = term.trim()
        if (normalized.isEmpty()) return
        val seq = requestSeq + 1
        requestSeq = seq
        submitted = normalized
        loading = true
        searched = true
        // 真实提交才写历史；打字不写，避免把半截输入当查询记录。
        dependencies.searchHistory?.let { history ->
            runCatching { history.record(normalized) }
        }
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val outcomes = supervisorScope {
            dependencies.connectors.map { entry ->
                async {
                    entry to searchSource(
                        entry = entry,
                        sourceName = dependencies.sourceLabel(entry.sourceId),
                        capabilities = entry.capabilities,
                        query = normalized,
                        tab = targetTab,
                        nowMs = nowMs,
                    )
                }
            }.awaitAll()
        }
        if (seq != requestSeq) return
        val merged = mutableListOf<SearchRow>()
        val failed = mutableListOf<SourceFailure>()
        val tally = mutableMapOf<SearchTab, Int>()
        var counted = 0
        outcomes.forEach { (entry, result) ->
            result.fold(
                onSuccess = { hits ->
                    merged += hits.rows
                    // Sum only the tabs every answer could speak for; one silent source
                    // makes that tab unknown instead of quietly undercounting it.
                    hits.counts.forEach { (tab, size) -> tally[tab] = (tally[tab] ?: 0) + size }
                    counted += 1
                },
                onFailure = { error ->
                    failed += SourceFailure(
                        sourceId = entry.sourceId,
                        sourceName = dependencies.sourceLabel(entry.sourceId),
                        message = searchFailureText(error),
                    )
                },
            )
        }
        rows = merged.distinctBy { it.key }
        counts = if (counted > 0 && counted == outcomes.size) tally else emptyMap()
        failures = failed
        loading = false
    }

    fun submit() {
        if (query.isNotBlank()) scope.launch { performSearch(query, tab) }
    }

    // The surface exists to search: focus the field on open so a keyboard user can type
    // immediately instead of tabbing through the page chrome first.
    LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.s24),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            ThreadField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                type = ThreadFieldType.Search,
                placeholder = "搜索帖子、用户或板块…",
                onSearch = { submit() },
                onClear = {
                    query = ""
                    clearResults()
                },
                fieldContentDescription = "搜索关键词",
                fieldFocusRequester = searchFocus,
            )
            ThreadIconButton(
                contentDescription = "搜索",
                onClick = { submit() },
                variant = ThreadIconButtonVariant.Tonal,
                size = ThreadIconButtonSize.Medium,
                enabled = query.isNotBlank(),
                loading = loading,
            ) {
                ThreadIcon(
                    name = ThreadIconName.Search,
                    size = ThreadLayout.iconSmall,
                    tint = if (query.isNotBlank()) colors.accent else colors.inkDisabled,
                )
            }
            ThreadButton(
                text = "取消",
                onClick = {
                    val onCancel = dependencies.onCancel
                    if (onCancel != null) {
                        onCancel()
                    } else {
                        query = ""
                        clearResults()
                    }
                },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }

        ThreadTabs(
            items = SearchTab.entries.map { ThreadTabItem(it.id, it.label, counts[it]) },
            selectedId = tab.id,
            onSelect = { id ->
                val next = SearchTab.entries.first { it.id == id }
                if (next != tab) {
                    tab = next
                    if (submitted.isNotBlank()) {
                        scope.launch { performSearch(submitted, next) }
                    }
                }
            },
            stretch = false,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            items(failures, key = { "failure:${it.sourceId}" }) { failure ->
                SourceFailureRow(failure)
            }

            if (loading) {
                items(3) { ThreadSkeletonRow() }
            }

            if (!loading && !searched) {
                item {
                    SearchPrompt(
                        sources = dependencies.connectors
                            .map { dependencies.sourceLabel(it.sourceId) }
                            .distinct(),
                        recentQueries = recentQueries,
                        onPickRecent = { term ->
                            query = term
                            scope.launch { performSearch(term, tab) }
                        },
                        relatedChannels = dependencies.relatedChannels,
                        onOpenChannel = dependencies.onOpenChannel,
                    )
                }
            }

            items(rows, key = { it.key }) { row ->
                SearchResultRow(row = row, onClick = {
                    // 标签 rows and chips now share one destination: the real tag page.
                    openRow(row, dependencies)
                })
            }

            if (!loading && searched && rows.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = spacing.s24),
                        contentAlignment = Alignment.Center,
                    ) {
                        ThreadEmpty(
                            title = "没有找到结果",
                            message = if (failures.isEmpty()) {
                                "「${submitted}」在已配置的来源里没有匹配。换个关键词，或切换 tab 再试。"
                            } else {
                                "「${submitted}」没有可用结果；失败来源的原因见上方。"
                            },
                            actionLabel = "清空搜索",
                            onAction = {
                                query = ""
                                clearResults()
                            },
                        )
                    }
                }
            }
        }
    }
}
