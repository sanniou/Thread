package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val SEARCH_PAGE_TAG = "v2-search-page"

/**
 * Search. The shell already owns the list header, so this page starts with a
 * search toolbar (no page title): field, submit/clear, source scope chips, result
 * tabs with counts and real rows.
 *
 * The page is stateless. [state] comes from [SearchStoreV2] and every interaction
 * is a [SearchEventV2]; navigation is reported through the dependency port.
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
private fun SearchToolbarV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
    onBack: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadIconButton(
            contentDescription = "返回",
            onClick = onBack,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "‹", style = typography.sectionTitle, color = colors.ink)
        }
        ThreadSearchField(
            value = state.query,
            onValueChange = { onEvent(SearchEventV2.QueryChanged(it)) },
            onSearch = { onEvent(SearchEventV2.Submit) },
            modifier = Modifier.weight(1f),
            placeholder = "搜索帖子、回复或用户",
            clearContentDescription = "清除",
            focusRequester = focusRequester,
        )
        ThreadButton(
            onClick = { onEvent(SearchEventV2.Submit) },
            text = "搜索",
            size = ThreadButtonSize.Compact,
        )
    }
}

@Composable
private fun SearchScopeRowV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadFilterChip(
            label = "全部来源",
            selected = state.selectedSourceId == null,
            onClick = { onEvent(SearchEventV2.SelectSource(null)) },
        )
        state.sources.forEach { source ->
            ThreadFilterChip(
                label = source.name,
                selected = state.selectedSourceId == source.id,
                onClick = { onEvent(SearchEventV2.SelectSource(source.id)) },
                leadingIcon = {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = source.accent)
                },
            )
        }
    }
}

@Composable
private fun SearchBannerV2(message: String, onDismiss: () -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.meta,
            color = colors.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "×", style = typography.label, color = colors.inkMuted)
        }
    }
}

@Composable
private fun SearchIssuesV2(
    state: SearchStateV2,
    message: String,
    onEvent: (SearchEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val failed = state.failedIssues.isNotEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (failed) colors.warnSoft else colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.meta,
            color = if (failed) colors.warn else colors.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (failed) {
            ThreadButton(
                onClick = { onEvent(SearchEventV2.Retry) },
                text = "重试",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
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
                    minHeight = 56.dp,
                    contentDescription = "最近搜索：$term",
                )
            }
        } else if (state.query.isBlank()) {
            ThreadEmptyState(
                reason = ThreadEmptyReasonV2.NoContent,
                title = "搜索帖子、回复和用户",
                body = "输入关键词后按 Enter；结果会按主题、回复、用户和标签分组。",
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
    ThreadEmptyState(
        reason = if (failed) ThreadEmptyReasonV2.Error else ThreadEmptyReasonV2.NoContent,
        title = when {
            failed -> "搜索失败"
            unsupported -> "来源不支持分组搜索"
            state.sources.isEmpty() -> "没有可搜索的来源"
            else -> "没有找到结果"
        },
        body = when {
            failed -> state.errorMessage ?: "来源搜索失败，请重试。"
            unsupported -> "$unsupportedNames 未提供分组搜索接口，无法在此展示结果。"
            state.sources.isEmpty() -> "添加一个支持搜索的来源后再试。"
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
                            ThreadSectionHeader(
                                title = "主题",
                                count = state.topics.size.toString(),
                            )
                        }
                        items(state.topics, key = { "topic:${it.key}" }) { hit ->
                            val row = SearchRowV2.Topic(hit)
                            TopicRowV2(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                            )
                        }
                    }
                    if (state.posts.isNotEmpty()) {
                        item(key = "section-posts") {
                            ThreadSectionHeader(
                                title = "回复",
                                count = state.posts.size.toString(),
                            )
                        }
                        items(state.posts, key = { "post:${it.key}" }) { hit ->
                            val row = SearchRowV2.Post(hit)
                            PostRowV2(
                                hit = hit,
                                selected = indexByKey[row.key] == state.selectedIndex,
                                onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
                            )
                        }
                    }
                    if (state.users.isNotEmpty()) {
                        item(key = "section-users") {
                            ThreadSectionHeader(
                                title = "用户",
                                count = state.users.size.toString(),
                            )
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
                            ThreadSectionHeader(
                                title = "板块",
                                count = state.channels.size.toString(),
                            )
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
                            ThreadSectionHeader(
                                title = "标签",
                                count = state.tags.size.toString(),
                            )
                        }
                        item(key = "tag-chips") {
                            TagChipsV2(
                                tags = state.tags,
                                selectedKey = state.selectedRow?.key,
                                onSelect = { onEvent(SearchEventV2.ActivateRow(SearchRowV2.Tag(it))) },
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
                    )
                }

                SearchTabV2.Posts -> items(state.posts, key = { "post:${it.key}" }) { hit ->
                    val row = SearchRowV2.Post(hit)
                    PostRowV2(
                        hit = hit,
                        selected = indexByKey[row.key] == state.selectedIndex,
                        onClick = { onEvent(SearchEventV2.ActivateRow(row)) },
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

                SearchTabV2.Tags -> {
                    item(key = "tag-chips") {
                        TagChipsV2(
                            tags = state.tags,
                            selectedKey = state.selectedRow?.key,
                            onSelect = { onEvent(SearchEventV2.ActivateRow(SearchRowV2.Tag(it))) },
                        )
                    }
                }
            }
            item(key = "search-footer") {
                SearchFooterV2(state, onEvent)
            }
        }
    }
}

@Composable
private fun TopicRowV2(
    hit: SearchTopicV2,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val meta = listOf(hit.sourceName, hit.authorName, hit.excerpt)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    ThreadListRow(
        title = hit.title.ifBlank { "（无标题）" },
        meta = meta,
        onClick = onClick,
        avatarName = hit.authorName.ifBlank { null },
        avatarSource = hit.accent,
        badges = {
            ThreadBadge(
                text = hit.sourceName,
                tone = ThreadBadgeTone.Source,
                source = hit.accent,
            )
        },
        trailing = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${compactCountLabelV2(hit.replyCount)} 回复",
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                Text(
                    text = hit.timeLabel,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        },
        selected = selected,
        minHeight = if (ThreadThemeV2.window.isPhone) 72.dp else 76.dp,
        contentDescription = "主题：${hit.title}，${hit.sourceName}",
    )
}

@Composable
private fun PostRowV2(
    hit: SearchPostV2,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val topic = hit.topicTitle?.takeIf { it.isNotBlank() } ?: "主题 #${hit.topicId}"
    val meta = listOf(hit.sourceName, topic, hit.authorName, hit.timeLabel)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    ThreadListRow(
        title = hit.excerpt.ifBlank { "（空回复）" },
        meta = meta,
        onClick = onClick,
        avatarName = hit.authorName.ifBlank { null },
        avatarSource = hit.accent,
        selected = selected,
        minHeight = 64.dp,
        contentDescription = "回复：${hit.excerpt}",
    )
}

@Composable
private fun UserRowV2(
    hit: SearchUserV2,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ThreadListRow(
        title = hit.name,
        meta = "用户 · ${hit.sourceName}",
        onClick = onClick,
        avatarName = hit.name,
        avatarSource = hit.accent,
        selected = selected,
        minHeight = 56.dp,
        contentDescription = "用户：${hit.name}",
    )
}

@Composable
private fun ChannelRowV2(
    hit: SearchChannelV2,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ThreadListRow(
        title = hit.name,
        meta = hit.description.ifBlank { "板块 · ${hit.sourceName}" },
        onClick = onClick,
        badges = {
            ThreadBadge(
                text = hit.sourceName,
                tone = ThreadBadgeTone.Source,
                source = hit.accent,
            )
        },
        selected = selected,
        minHeight = 56.dp,
        contentDescription = "板块：${hit.name}",
    )
}

@Composable
private fun TagChipsV2(
    tags: List<SearchTagV2>,
    selectedKey: String?,
    onSelect: (SearchTagV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        tags.forEach { tag ->
            ThreadFilterChip(
                label = tag.tag,
                selected = selectedKey == SearchRowV2.Tag(tag).key,
                onClick = { onSelect(tag) },
            )
        }
    }
}

@Composable
private fun SearchFooterV2(state: SearchStateV2, onEvent: (SearchEventV2) -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.isLoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(SearchEventV2.LoadMore) },
                text = "加载更多",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )

            else -> Text("没有更多了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

private fun searchIssuesMessageV2(state: SearchStateV2): String? {
    if (state.issues.isEmpty()) return null
    val parts = buildList {
        if (state.failedIssues.isNotEmpty()) {
            add(
                "${state.failedIssues.size} 个来源搜索失败：" +
                    state.failedIssues.joinToString("、") { it.sourceName },
            )
        }
        if (state.unsupportedIssues.isNotEmpty()) {
            add(
                "${state.unsupportedIssues.size} 个来源不支持分组搜索：" +
                    state.unsupportedIssues.joinToString("、") { it.sourceName },
            )
        }
    }
    return parts.joinToString(" · ")
}

/** Keyboard: Up/Down select, Enter opens/submits, Esc clears then leaves. */
private fun searchKeyV2(
    state: SearchStateV2,
    event: androidx.compose.ui.input.key.KeyEvent,
    onEvent: (SearchEventV2) -> Unit,
    onBack: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.DirectionDown -> {
            onEvent(SearchEventV2.MoveSelection(1))
            true
        }

        Key.DirectionUp -> {
            onEvent(SearchEventV2.MoveSelection(-1))
            true
        }

        Key.Enter, Key.NumPadEnter -> {
            val row = state.selectedRow
            if (row != null) {
                onEvent(SearchEventV2.ActivateRow(row))
            } else {
                onEvent(SearchEventV2.Submit)
            }
            true
        }

        Key.Escape -> {
            when {
                state.suggestions.isNotEmpty() -> onEvent(SearchEventV2.DismissSuggestions)
                state.selectedIndex >= 0 -> onEvent(SearchEventV2.ClearSelection)
                state.query.isNotEmpty() -> onEvent(SearchEventV2.ClearQuery)
                else -> onBack()
            }
            true
        }

        else -> false
    }
}
