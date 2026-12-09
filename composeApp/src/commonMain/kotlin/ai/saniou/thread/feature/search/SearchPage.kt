package ai.saniou.thread.feature.search

import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val SEARCH_PAGE_TAG = "thread-search-page"

/**
 * Search. The shell already owns the list header, so this page starts with a
 * search toolbar (no page title): field, submit/clear, source scope chips, the
 * capability-driven control row, result tabs with counts and real rows.
 *
 * The page is stateless. [state] comes from [SearchStore] and every interaction
 * is a [SearchEvent]; navigation is reported through the dependency port.
 *
 * A numeric query additionally offers 「跳转到 No.x」 from [SearchState.jumpOffer], which
 * is a real navigation through the thread route (honouring the source's declared
 * [ai.saniou.thread.domain.paging.JumpCapability]) rather than a fabricated result row.
 */
@Composable
fun SearchPage(
    state: SearchState,
    onEvent: (SearchEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(SEARCH_PAGE_TAG)
            .onPreviewKeyEvent { event -> searchKey(state, event, onEvent, onBack) },
    ) {
        SearchToolbar(state, onEvent, onBack, focusRequester)
        SearchScopeRow(state, onEvent)
        SearchControlsRow(state, onEvent)
        val banner = state.bannerMessage
        if (banner != null) {
            SearchBanner(
                message = banner,
                onDismiss = { onEvent(SearchEvent.DismissBanner) },
            )
        }
        val issues = searchIssuesMessage(state)
        // When nothing loaded, the empty/error pane already explains the source
        // problem; the banner is for partial results.
        if (issues != null && !state.resultsEmpty) {
            SearchIssues(state, issues, onEvent)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.showsSuggestions -> SearchSuggestions(state, onEvent)
                state.submittedQuery.isBlank() -> SearchIdle(state, onEvent)
                state.isInitialLoading -> SearchSkeleton()
                state.errorMessage != null && state.resultsEmpty -> ThreadErrorState(
                    title = "搜索失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(SearchEvent.Retry) },
                    modifier = Modifier.fillMaxWidth(),
                )

                state.resultsEmpty -> SearchEmpty(state, onEvent)
                else -> SearchResults(state, onEvent)
            }
        }
    }
    SearchFiltersSheet(state, onEvent)
}

/**
 * Stateful entry. A new route query creates a new store, so submitting from the
 * shell always starts from a clean page.
 */
@Composable
fun SearchScreen(
    dependencies: SearchDependencies,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    onBack: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val query = remember(initialQuery) { initialQuery.trim() }
    val store = remember(dependencies, query) {
        SearchStore(
            dependencies = dependencies,
            scope = scope,
            initialState = SearchState(query = query, submittedQuery = query),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    SearchPage(state = state, onEvent = store::dispatch, modifier = modifier, onBack = onBack)
}

@Composable
private fun SearchIdle(
    state: SearchState,
    onEvent: (SearchEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        if (state.query.isNotBlank()) {
            Text(
                text = "按 Enter 搜索「${state.query.trim()}」",
                style = typography.uiBody,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s4),
            )
        }
        if (state.recentSearches.isNotEmpty()) {
            ThreadSectionHeader(
                title = "最近",
                count = state.recentSearches.size.toString(),
                action = {
                    ThreadButton(
                        onClick = { onEvent(SearchEvent.ClearRecent) },
                        text = "清除",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                },
            )
            state.recentSearches.forEach { term ->
                ThreadListRow(
                    title = term,
                    meta = "最近搜索",
                    onClick = { onEvent(SearchEvent.RecentClicked(term)) },
                    trailing = {
                        // Per-row delete is a real delete of that one term, not a
                        // client-side filter over a list the store cannot prune.
                        ThreadButton(
                            onClick = { onEvent(SearchEvent.RemoveRecent(term)) },
                            text = "删除",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    },
                    minHeight = 56.dp,
                    contentDescription = "最近搜索：$term",
                )
            }
        } else if (state.query.isBlank()) {
            ThreadEmptyState(
                reason = ThreadEmptyReason.NoContent,
                title = "搜索帖子、回复和用户",
                body = "输入关键词后按 Enter；结果会按主题、回复、用户和标签分组。" +
                    "纯数字会提供「跳转到 No.x」。",
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SearchSuggestions(
    state: SearchState,
    onEvent: (SearchEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("thread-search-suggestions"),
    ) {
        Text(
            text = "按 Enter 搜索「${state.query.trim()}」",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s3),
        )
        state.suggestions.forEach { suggestion ->
            ThreadListRow(
                title = suggestion.text,
                meta = if (suggestion.isForum) {
                    "板块 · ${suggestion.sourceName}"
                } else {
                    "关键词 · ${suggestion.sourceName}"
                },
                onClick = { onEvent(SearchEvent.SuggestionClicked(suggestion.text)) },
                minHeight = 56.dp,
                contentDescription = "搜索建议：${suggestion.text}",
            )
        }
    }
}

@Composable
private fun SearchSkeleton() {
    val spacing = ThreadTheme.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(6) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 76.dp)
                    .padding(horizontal = spacing.s5),
            )
        }
    }
}

@Composable
private fun SearchEmpty(state: SearchState, onEvent: (SearchEvent) -> Unit) {
    val failed = state.failedIssues.isNotEmpty() || state.errorMessage != null
    val unsupported = state.failedIssues.isEmpty() && state.unsupportedIssues.isNotEmpty()
    val unsupportedNames = state.unsupportedIssues.joinToString("、") { it.sourceName }
    val localOnly = state.selectedSource?.localOnly == true
    ThreadEmptyState(
        reason = if (failed) ThreadEmptyReason.Error else ThreadEmptyReason.NoContent,
        title = when {
            failed -> "搜索失败"
            unsupported -> "来源不支持搜索"
            state.sources.isEmpty() -> "没有可搜索的来源"
            localOnly -> "本地缓存里没有匹配"
            else -> "没有找到结果"
        },
        body = when {
            failed -> state.errorMessage ?: "来源搜索失败，请重试。"
            unsupported -> "$unsupportedNames 未提供搜索接口，无法在此展示结果。"
            state.sources.isEmpty() -> "添加一个支持搜索的来源后再试。"
            // A local-cache source can only answer what was cached; saying so is the
            // difference between "no results" and "nothing cached yet".
            localOnly -> "该来源只检索已缓存的帖子；先浏览相关板块再搜索。"
            else -> "换个关键词，或切换来源范围。"
        },
        primaryAction = if (failed) {
            {
                ThreadButton(
                    onClick = { onEvent(SearchEvent.Retry) },
                    text = "重试",
                    size = ThreadButtonSize.Compact,
                )
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SearchResults(state: SearchState, onEvent: (SearchEvent) -> Unit) {
    val spacing = ThreadTheme.spacing
    val rows = state.visibleRows
    val highlightTerms = remember(state.submittedQuery) { state.submittedQuery.highlightTerms() }
    val indexByKey = remember(rows) {
        rows.mapIndexed { index, row -> row.key to index }.toMap()
    }
    Column(Modifier.fillMaxSize()) {
        ThreadSegmentedTabs(
            options = SearchTab.entries,
            selected = state.tab,
            onSelect = { onEvent(SearchEvent.SelectTab(it)) },
            label = { tab -> "${tab.label} ${state.count(tab)}" },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2)
                .testTag("thread-search-tabs"),
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("thread-search-results"),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            when (state.tab) {
                SearchTab.All -> {
                    if (state.topics.isNotEmpty()) {
                        item(key = "section-topics") {
                            ThreadSectionHeader("主题", count = state.topics.size.toString())
                        }
                        items(state.topics, key = { "topic:${it.key}" }) { hit ->
                            val row = SearchRow.Topic(hit)
                            TopicRow(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                                highlightTerms = highlightTerms,
                            )
                        }
                    }
                    if (state.posts.isNotEmpty()) {
                        item(key = "section-posts") {
                            ThreadSectionHeader("回复", count = state.posts.size.toString())
                        }
                        items(state.posts, key = { "post:${it.key}" }) { hit ->
                            val row = SearchRow.Post(hit)
                            PostRow(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                                highlightTerms = highlightTerms,
                            )
                        }
                    }
                    if (state.users.isNotEmpty()) {
                        item(key = "section-users") {
                            ThreadSectionHeader("用户", count = state.users.size.toString())
                        }
                        items(state.users, key = { "user:${it.key}" }) { hit ->
                            val row = SearchRow.User(hit)
                            UserRow(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                            )
                        }
                    }
                    if (state.channels.isNotEmpty()) {
                        item(key = "section-channels") {
                            ThreadSectionHeader("板块", count = state.channels.size.toString())
                        }
                        items(state.channels, key = { "channel:${it.key}" }) { hit ->
                            val row = SearchRow.Channel(hit)
                            ChannelRow(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                            )
                        }
                    }
                    if (state.tags.isNotEmpty()) {
                        item(key = "section-tags") {
                            ThreadSectionHeader("标签", count = state.tags.size.toString())
                        }
                        item(key = "tag-chips") {
                            TagChips(
                                tags = state.tags,
                                selectedKey = state.selectedRow?.key,
                                onSelect = {
                                    onEvent(SearchEvent.ActivateRow(SearchRow.Tag(it)))
                                },
                            )
                        }
                    }
                }

                SearchTab.Topics -> items(state.topics, key = { "topic:${it.key}" }) { hit ->
                    val row = SearchRow.Topic(hit)
                    TopicRow(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                        highlightTerms = highlightTerms,
                    )
                }

                SearchTab.Posts -> items(state.posts, key = { "post:${it.key}" }) { hit ->
                    val row = SearchRow.Post(hit)
                    PostRow(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                        highlightTerms = highlightTerms,
                    )
                }

                SearchTab.Users -> items(state.users, key = { "user:${it.key}" }) { hit ->
                    val row = SearchRow.User(hit)
                    UserRow(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEvent.ActivateRow(row)) },
                    )
                }

                SearchTab.Tags -> item(key = "tag-chips") {
                    TagChips(
                        tags = state.tags,
                        selectedKey = state.selectedRow?.key,
                        onSelect = { onEvent(SearchEvent.ActivateRow(SearchRow.Tag(it))) },
                    )
                }
            }
            item(key = "search-footer") {
                SearchFooter(state, onEvent)
            }
        }
    }
}
