package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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

internal const val SEARCH_PAGE_TAG = "v2-search-page"

/**
 * Search. The shell already owns the list header, so this page starts with a
 * search toolbar (no page title): field, submit/clear, source scope chips, the
 * capability-driven control row, result tabs with counts and real rows.
 *
 * The page is stateless. [state] comes from [SearchStoreV2] and every interaction
 * is a [SearchEventV2]; navigation is reported through the dependency port.
 *
 * A numeric query additionally offers 「跳转到 No.x」 from [SearchStateV2.jumpOffer], which
 * is a real navigation through the thread route (honouring the source's declared
 * [ai.saniou.thread.domain.paging.JumpCapability]) rather than a fabricated result row.
 */
@Composable
fun SearchPageV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val colors = ThreadThemeV2.colors
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(SEARCH_PAGE_TAG)
            .onPreviewKeyEvent { event -> searchKeyV2(state, event, onEvent, onBack) },
    ) {
        SearchToolbarV2(state, onEvent, onBack, focusRequester)
        SearchScopeRowV2(state, onEvent)
        SearchControlsRowV2(state, onEvent)
        val banner = state.bannerMessage
        if (banner != null) {
            SearchBannerV2(
                message = banner,
                onDismiss = { onEvent(SearchEventV2.DismissBanner) },
            )
        }
        val issues = searchIssuesMessageV2(state)
        // When nothing loaded, the empty/error pane already explains the source
        // problem; the banner is for partial results.
        if (issues != null && !state.resultsEmpty) {
            SearchIssuesV2(state, issues, onEvent)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.showsSuggestions -> SearchSuggestionsV2(state, onEvent)
                state.submittedQuery.isBlank() -> SearchIdleV2(state, onEvent)
                state.isInitialLoading -> SearchSkeletonV2()
                state.errorMessage != null && state.resultsEmpty -> ThreadErrorState(
                    title = "搜索失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(SearchEventV2.Retry) },
                    modifier = Modifier.fillMaxWidth(),
                )

                state.resultsEmpty -> SearchEmptyV2(state, onEvent)
                else -> SearchResultsV2(state, onEvent)
            }
        }
    }
    SearchFiltersSheetV2(state, onEvent)
}

/**
 * Stateful entry. A new route query creates a new store, so submitting from the
 * shell always starts from a clean page.
 */
@Composable
fun SearchScreenV2(
    dependencies: SearchDependenciesV2,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    onBack: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val query = remember(initialQuery) { initialQuery.trim() }
    val store = remember(dependencies, query) {
        SearchStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = SearchStateV2(query = query, submittedQuery = query),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    SearchPageV2(state = state, onEvent = store::dispatch, modifier = modifier, onBack = onBack)
}

@Composable
private fun SearchIdleV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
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
                        onClick = { onEvent(SearchEventV2.ClearRecent) },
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
                    onClick = { onEvent(SearchEventV2.RecentClicked(term)) },
                    trailing = {
                        // Per-row delete is a real delete of that one term, not a
                        // client-side filter over a list the store cannot prune.
                        ThreadButton(
                            onClick = { onEvent(SearchEventV2.RemoveRecent(term)) },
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
                reason = ThreadEmptyReasonV2.NoContent,
                title = "搜索帖子、回复和用户",
                body = "输入关键词后按 Enter；结果会按主题、回复、用户和标签分组。" +
                    "纯数字会提供「跳转到 No.x」。",
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SearchSuggestionsV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("v2-search-suggestions"),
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
                onClick = { onEvent(SearchEventV2.SuggestionClicked(suggestion.text)) },
                minHeight = 56.dp,
                contentDescription = "搜索建议：${suggestion.text}",
            )
        }
    }
}

@Composable
private fun SearchSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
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
private fun SearchEmptyV2(state: SearchStateV2, onEvent: (SearchEventV2) -> Unit) {
    val failed = state.failedIssues.isNotEmpty() || state.errorMessage != null
    val unsupported = state.failedIssues.isEmpty() && state.unsupportedIssues.isNotEmpty()
    val unsupportedNames = state.unsupportedIssues.joinToString("、") { it.sourceName }
    val localOnly = state.selectedSource?.localOnly == true
    ThreadEmptyState(
        reason = if (failed) ThreadEmptyReasonV2.Error else ThreadEmptyReasonV2.NoContent,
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
                    onClick = { onEvent(SearchEventV2.Retry) },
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
private fun SearchResultsV2(state: SearchStateV2, onEvent: (SearchEventV2) -> Unit) {
    val spacing = ThreadThemeV2.spacing
    val rows = state.visibleRows
    val highlightTerms = remember(state.submittedQuery) { state.submittedQuery.highlightTermsV2() }
    val indexByKey = remember(rows) {
        rows.mapIndexed { index, row -> row.key to index }.toMap()
    }
    Column(Modifier.fillMaxSize()) {
        ThreadSegmentedTabs(
            options = SearchTabV2.entries,
            selected = state.tab,
            onSelect = { onEvent(SearchEventV2.SelectTab(it)) },
            label = { tab -> "${tab.label} ${state.count(tab)}" },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2)
                .testTag("v2-search-tabs"),
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("v2-search-results"),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            when (state.tab) {
                SearchTabV2.All -> {
                    if (state.topics.isNotEmpty()) {
                        item(key = "section-topics") {
                            ThreadSectionHeader("主题", count = state.topics.size.toString())
                        }
                        items(state.topics, key = { "topic:${it.key}" }) { hit ->
                            val row = SearchRowV2.Topic(hit)
                            TopicRowV2(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                                highlightTerms = highlightTerms,
                            )
                        }
                    }
                    if (state.posts.isNotEmpty()) {
                        item(key = "section-posts") {
                            ThreadSectionHeader("回复", count = state.posts.size.toString())
                        }
                        items(state.posts, key = { "post:${it.key}" }) { hit ->
                            val row = SearchRowV2.Post(hit)
                            PostRowV2(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                                highlightTerms = highlightTerms,
                            )
                        }
                    }
                    if (state.users.isNotEmpty()) {
                        item(key = "section-users") {
                            ThreadSectionHeader("用户", count = state.users.size.toString())
                        }
                        items(state.users, key = { "user:${it.key}" }) { hit ->
                            val row = SearchRowV2.User(hit)
                            UserRowV2(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                            )
                        }
                    }
                    if (state.channels.isNotEmpty()) {
                        item(key = "section-channels") {
                            ThreadSectionHeader("板块", count = state.channels.size.toString())
                        }
                        items(state.channels, key = { "channel:${it.key}" }) { hit ->
                            val row = SearchRowV2.Channel(hit)
                            ChannelRowV2(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                            )
                        }
                    }
                    if (state.tags.isNotEmpty()) {
                        item(key = "section-tags") {
                            ThreadSectionHeader("标签", count = state.tags.size.toString())
                        }
                        item(key = "tag-chips") {
                            TagChipsV2(
                                tags = state.tags,
                                selectedKey = state.selectedRow?.key,
                                onSelect = {
                                    onEvent(SearchEventV2.ActivateRow(SearchRowV2.Tag(it)))
                                },
                            )
                        }
                    }
                }

                SearchTabV2.Topics -> items(state.topics, key = { "topic:${it.key}" }) { hit ->
                    val row = SearchRowV2.Topic(hit)
                    TopicRowV2(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                        highlightTerms = highlightTerms,
                    )
                }

                SearchTabV2.Posts -> items(state.posts, key = { "post:${it.key}" }) { hit ->
                    val row = SearchRowV2.Post(hit)
                    PostRowV2(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                        highlightTerms = highlightTerms,
                    )
                }

                SearchTabV2.Users -> items(state.users, key = { "user:${it.key}" }) { hit ->
                    val row = SearchRowV2.User(hit)
                    UserRowV2(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                    )
                }

                SearchTabV2.Tags -> item(key = "tag-chips") {
                    TagChipsV2(
                        tags = state.tags,
                        selectedKey = state.selectedRow?.key,
                        onSelect = { onEvent(SearchEventV2.ActivateRow(SearchRowV2.Tag(it))) },
                    )
                }
            }
            item(key = "search-footer") {
                SearchFooterV2(state, onEvent)
            }
        }
    }
}
