package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerOrientation
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val READER_PAGE_TAG = "v2-reader-page"
private const val READER_SOURCE_COLUMN_TAG = "v2-reader-sources"
private const val READER_ARTICLE_LIST_TAG = "v2-reader-articles"

/** Below this pane width the source column turns into a chip selector. */
private val ReaderTwoPaneMinWidth = 600.dp
private val ReaderSourceColumnMin = 260.dp
private val ReaderSourceColumnMax = 320.dp

/**
 * Stateful Reader entry point. The page stays stateless; this holder owns the
 * store and its source subscription/paging lifetime.
 */
@Composable
fun ReaderScreenV2(
    dependencies: ReaderDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies) {
        ReaderStoreV2(dependencies = dependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    ReaderPageV2(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/**
 * T2 / Reader. Subscriptions plus the bounded recent-article window.
 *
 * Layout: a 260–320dp source column and an article list above 600dp of pane
 * width; below that the sources become a chip row and the filter becomes a
 * segmented control. The page owns its 56dp back header because the shell hides
 * its reading header for this route.
 */
@Composable
fun ReaderPageV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(READER_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ReaderHeaderV2(state = state, onEvent = onEvent, onBack = onBack)
            state.bannerMessage?.let { message ->
                ReaderBannerV2(
                    message = message,
                    isError = state.bannerIsError,
                    onDismiss = { onEvent(ReaderEventV2.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.noSources -> ReaderNoSourcesV2(onEvent)
                    state.sourcesError != null &&
                        !state.sourcesLoaded &&
                        state.articles.isEmpty() -> ThreadErrorState(
                        title = "加载订阅失败",
                        message = state.sourcesError,
                        onRetry = { onEvent(ReaderEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    else -> ReaderBodyV2(state = state, onEvent = onEvent)
                }
            }
        }

        state.sourceDialog?.let { dialog ->
            ReaderSourceSheetV2(dialog = dialog, onEvent = onEvent)
        }
        state.pendingDeleteSource?.let { source ->
            ReaderDeleteSheetV2(
                source = source,
                deleting = state.deleting,
                onEvent = onEvent,
            )
        }
        state.transfer?.let { transfer ->
            ReaderTransferSheetV2(
                transfer = transfer,
                busy = state.transferBusy,
                message = state.transferMessage,
                error = state.transferError,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun ReaderHeaderV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("‹", style = typography.sectionTitle, color = colors.ink)
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = "订阅",
                    style = if (window.usesLargePageTitle) {
                        typography.pageTitle
                    } else {
                        typography.sectionTitle
                    },
                    color = colors.ink,
                    maxLines = 1,
                )
                Text(
                    text = "(${state.visibleArticles.size})",
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            Text(
                text = state.activityLabel(),
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadIconButton(
            contentDescription = "刷新全部订阅",
            onClick = { onEvent(ReaderEventV2.RefreshAll) },
            loading = state.refreshingAll,
            enabled = state.sources.isNotEmpty() && !state.refreshingAll,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null)
        }
        ThreadIconButton(
            contentDescription = "添加订阅源",
            onClick = { onEvent(ReaderEventV2.ShowAddSource) },
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null)
        }
        ThreadPopoverMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            items = listOf(
                ThreadPopoverEntryV2.Item(
                    label = "导入订阅",
                    onClick = {
                        menuOpen = false
                        onEvent(ReaderEventV2.ShowImport)
                    },
                ),
                ThreadPopoverEntryV2.Item(
                    label = "导出订阅",
                    onClick = {
                        menuOpen = false
                        onEvent(ReaderEventV2.ShowExport)
                    },
                ),
            ),
            anchor = {
                ThreadIconButton(
                    contentDescription = "更多订阅操作",
                    onClick = { menuOpen = true },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("⋯", style = typography.label, color = colors.inkSecondary)
                }
            },
        )
    }
}

@Composable
private fun ReaderBannerV2(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (isError) colors.warnSoft else colors.infoSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = if (isError) colors.warn else colors.info,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = typography.label, color = colors.inkMuted)
        }
    }
}

@Composable
private fun ReaderBodyV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= ReaderTwoPaneMinWidth
        if (twoPane) {
            val sourceWidth = (maxWidth * 0.34f).coerceIn(
                ReaderSourceColumnMin,
                ReaderSourceColumnMax,
            )
            Row(Modifier.fillMaxSize()) {
                ReaderSourceColumnV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier
                        .width(sourceWidth)
                        .fillMaxHeight()
                        .testTag(READER_SOURCE_COLUMN_TAG),
                )
                ThreadDivider(orientation = ThreadDividerOrientation.Vertical)
                ReaderArticlePaneV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                    showDesktopHeader = true,
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ReaderPhoneSourceRowV2(state = state, onEvent = onEvent)
                ReaderPhoneFilterRowV2(state = state, onEvent = onEvent)
                ReaderArticlePaneV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                    showDesktopHeader = false,
                )
            }
        }
    }
}

@Composable
private fun ReaderSourceColumnV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var menuSourceId by remember { mutableStateOf<String?>(null) }

    Column(modifier.background(colors.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = "订阅源",
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = state.sources.size.toString(),
                style = typography.meta,
                color = colors.inkMuted,
            )
            ThreadIconButton(
                contentDescription = "添加订阅源",
                onClick = { onEvent(ReaderEventV2.ShowAddSource) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
            }
        }
        ThreadDivider()
        LazyColumn(Modifier.weight(1f)) {
            item(key = "all-sources") {
                val unread = state.unreadCountFor(null)
                ThreadListRow(
                    title = "全部文章",
                    meta = if (state.articles.isEmpty()) {
                        "还没有加载文章"
                    } else {
                        "${state.articles.size} 篇已加载"
                    },
                    onClick = { onEvent(ReaderEventV2.SelectSource(null)) },
                    selected = state.selectedSourceId == null,
                    avatarName = "订阅",
                    avatarSource = state.sources.firstOrNull()?.accent,
                    unread = unread > 0,
                    badges = if (unread > 0) {
                        {
                            ThreadBadge(text = "$unread 未读", tone = ThreadBadgeTone.Accent)
                        }
                    } else {
                        null
                    },
                    minHeight = 56.dp,
                    contentDescription = "全部文章",
                )
            }
            items(state.sources, key = { it.id }) { source ->
                ThreadPopoverMenu(
                    expanded = menuSourceId == source.id,
                    onDismissRequest = { menuSourceId = null },
                    items = sourceMenuItems(source, state, onEvent) {
                        menuSourceId = null
                    },
                    anchor = {
                        ReaderSourceRowV2(
                            source = source,
                            selected = state.selectedSourceId == source.id,
                            unread = state.unreadCountFor(source.id),
                            refreshing = source.id in state.refreshingSourceIds,
                            onClick = { onEvent(ReaderEventV2.SelectSource(source.id)) },
                            onMenu = { menuSourceId = source.id },
                        )
                    },
                )
            }
            item(key = "source-footer") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s3, vertical = spacing.s3),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadButton(
                        onClick = { onEvent(ReaderEventV2.ShowImport) },
                        text = "导入",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = { onEvent(ReaderEventV2.ShowExport) },
                        text = "导出",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSourceRowV2(
    source: ReaderSourceV2,
    selected: Boolean,
    unread: Int,
    refreshing: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    ThreadListRow(
        title = source.name,
        meta = listOf(source.type.label, source.lastUpdateLabel)
            .filter { it.isNotBlank() }
            .joinToString(" · "),
        onClick = onClick,
        selected = selected,
        avatarName = source.name,
        avatarSource = source.accent,
        unread = unread > 0,
        badges = {
            ThreadBadge(text = source.type.label, tone = ThreadBadgeTone.Neutral)
        },
        trailing = {
            if (refreshing) {
                ThreadSpinner(size = 14.dp, color = colors.accent)
            }
            ThreadIconButton(
                contentDescription = "订阅源操作",
                onClick = onMenu,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("⋯", style = typography.label, color = colors.inkSecondary)
            }
        },
        minHeight = 56.dp,
        contentDescription = "订阅源：${source.name}，${source.urlHost}",
    )
}

private fun sourceMenuItems(
    source: ReaderSourceV2,
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    close: () -> Unit,
): List<ThreadPopoverEntryV2> = listOf(
    ThreadPopoverEntryV2.Item(
        label = if (source.id in state.refreshingSourceIds) "刷新中…" else "刷新",
        onClick = {
            close()
            onEvent(ReaderEventV2.RefreshSource(source.id))
        },
        enabled = source.id !in state.refreshingSourceIds,
    ),
    ThreadPopoverEntryV2.Item(
        label = "编辑",
        onClick = {
            close()
            onEvent(ReaderEventV2.ShowEditSource(source.id))
        },
    ),
    ThreadPopoverEntryV2.Divider,
    ThreadPopoverEntryV2.Item(
        label = "删除",
        onClick = {
            close()
            onEvent(ReaderEventV2.RequestDeleteSource(source.id))
        },
        destructive = true,
    ),
)

@Composable
private fun ReaderPhoneSourceRowV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = ThreadThemeV2.spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s3),
    ) {
        ThreadChip(
            label = "全部",
            selected = state.selectedSourceId == null,
            onClick = { onEvent(ReaderEventV2.SelectSource(null)) },
            count = state.articles.size,
        )
        state.sources.forEach { source ->
            ThreadChip(
                label = source.name,
                selected = state.selectedSourceId == source.id,
                onClick = { onEvent(ReaderEventV2.SelectSource(source.id)) },
                count = state.articleCountFor(source.id),
            )
        }
    }
}

@Composable
private fun ReaderPhoneFilterRowV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    var menuOpen by remember { mutableStateOf(false) }
    val selected = state.selectedSource

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadSegmentedTabs(
            options = ReaderFilterV2.entries,
            selected = state.filter,
            onSelect = { onEvent(ReaderEventV2.SelectFilter(it)) },
            label = { it.label },
            modifier = Modifier.weight(1f),
        )
        if (selected != null) {
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = sourceMenuItems(selected, state, onEvent) { menuOpen = false },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "订阅源操作",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSizeV2.Compact,
                        loading = selected.id in state.refreshingSourceIds,
                    ) {
                        Text("⋯", style = ThreadThemeV2.typography.label)
                    }
                },
            )
        }
    }
}

@Composable
private fun ReaderArticlePaneV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    modifier: Modifier = Modifier,
    showDesktopHeader: Boolean,
) {
    Column(modifier.fillMaxSize()) {
        if (showDesktopHeader) {
            ReaderArticleHeaderV2(state = state, onEvent = onEvent)
            ReaderFilterRowV2(state = state, onEvent = onEvent)
            ThreadDivider()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> ReaderSkeletonV2()
                state.phase == ReaderPhaseV2.Error -> ThreadErrorState(
                    title = "加载订阅文章失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(ReaderEventV2.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.visibleArticles.isEmpty() -> ReaderEmptyV2(state = state, onEvent = onEvent)
                else -> ReaderArticleListV2(state = state, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun ReaderArticleHeaderV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val selected = state.selectedSource
    val title = selected?.name ?: "全部文章"
    val unread = state.unreadCountFor(selected?.id)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = spacing.s5, end = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${state.visibleArticles.size} 篇 · $unread 未读",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        if (selected != null) {
            ThreadIconButton(
                contentDescription = "刷新此订阅源",
                onClick = { onEvent(ReaderEventV2.RefreshSource(selected.id)) },
                loading = selected.id in state.refreshingSourceIds,
                enabled = !state.refreshingAll && selected.id !in state.refreshingSourceIds,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        } else {
            ThreadIconButton(
                contentDescription = "刷新全部订阅",
                onClick = { onEvent(ReaderEventV2.RefreshAll) },
                loading = state.refreshingAll,
                enabled = state.sources.isNotEmpty() && !state.refreshingAll,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ReaderFilterRowV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ReaderFilterV2.entries.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    onClick = { onEvent(ReaderEventV2.SelectFilter(filter)) },
                    count = state.filterCount(filter),
                )
            }
        }
        if (state.selectedSourceId != null) {
            Text(
                text = "最近 ${state.articles.size} 篇",
                style = ThreadThemeV2.typography.micro,
                color = ThreadThemeV2.colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReaderArticleListV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    var menuArticleId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag(READER_ARTICLE_LIST_TAG),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.visibleArticles, key = { it.id }) { article ->
            ThreadPopoverMenu(
                expanded = menuArticleId == article.id,
                onDismissRequest = { menuArticleId = null },
                items = listOf(
                    ThreadPopoverEntryV2.Item(
                        label = "打开",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEventV2.ArticleClicked(article.id))
                        },
                    ),
                    ThreadPopoverEntryV2.Divider,
                    ThreadPopoverEntryV2.Item(
                        label = "复制链接",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEventV2.CopyArticleLink(article.id))
                        },
                        enabled = article.link.isNotBlank(),
                    ),
                    ThreadPopoverEntryV2.Item(
                        label = "分享",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEventV2.ShareArticle(article.id))
                        },
                    ),
                ),
                anchor = {
                    ReaderArticleRowV2(
                        article = article,
                        onClick = { onEvent(ReaderEventV2.ArticleClicked(article.id)) },
                        onMenu = { menuArticleId = article.id },
                    )
                },
            )
        }
        item(key = "article-footer") {
            ReaderListFooterV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ReaderArticleRowV2(
    article: ReaderArticleV2,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadListRow(
        title = article.title,
        meta = article.excerpt.ifBlank { article.metaLabel },
        onClick = onClick,
        onLongClick = onMenu,
        avatarName = article.sourceName,
        avatarSource = article.accent,
        unread = !article.read,
        badges = {
            ThreadBadge(text = article.sourceName, tone = ThreadBadgeTone.Neutral)
            if (article.bookmarked) {
                ThreadBadge(text = "收藏", tone = ThreadBadgeTone.Accent)
            }
        },
        trailing = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = article.publishedLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                if (article.read) {
                    Text(
                        text = "已读",
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
            }
        },
        hoverActions = {
            ThreadIconButton(
                contentDescription = "文章操作",
                onClick = onMenu,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("⋯", style = typography.label, color = colors.inkSecondary)
            }
        },
        minHeight = 72.dp,
        contentDescription = "${article.sourceName}：${article.title}",
    )
}

@Composable
private fun ReaderListFooterV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.loadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载更多…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(ReaderEventV2.LoadMore) },
                text = "加载更多",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )

            state.articles.size >= ReaderMaxRecentArticlesV2 -> Text(
                text = "已加载最近 ${state.articles.size} 篇（上限）",
                style = typography.meta,
                color = colors.inkMuted,
            )

            state.articles.isNotEmpty() -> Text(
                text = "已加载全部最近文章",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun ReaderSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = spacing.s3),
    ) {
        repeat(6) {
            ThreadSkeletonRow(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ReaderNoSourcesV2(onEvent: (ReaderEventV2) -> Unit) {
    ThreadEmptyState(
        reason = ThreadEmptyReasonV2.NoContent,
        title = "还没有订阅源",
        body = "添加 RSS 订阅地址，或导入 OPML / JSON 订阅文件；抓取到的文章会出现在这里。",
        primaryAction = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.ShowAddSource) },
                text = "添加订阅源",
                size = ThreadButtonSize.Compact,
            )
        },
        secondaryAction = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.ShowImport) },
                text = "导入订阅",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReaderEmptyV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val filtered = state.emptyReason == ThreadEmptyReasonV2.FilteredEmpty
    val sourceName = state.selectedSource?.name
    val title: String
    val body: String
    when {
        state.articles.isEmpty() -> {
            title = "还没有文章"
            body = if (state.sources.isEmpty()) {
                "先添加订阅源，再刷新获取文章。"
            } else {
                "订阅源还没有抓取到内容；刷新后获取最新文章。"
            }
        }

        filtered && state.filter == ReaderFilterV2.Bookmarked -> {
            title = "没有收藏的文章"
            body = "最近加载的 ${state.articles.size} 篇中还没有收藏；在文章页点收藏后会出现在这里。"
        }

        filtered && sourceName != null -> {
            title = "「$sourceName」暂无文章"
            body = "最近加载的 ${state.articles.size} 篇中没有该订阅源的文章；" +
                "可加载更多或刷新订阅。"
        }

        filtered -> {
            title = "没有符合筛选的文章"
            body = "最近加载的 ${state.articles.size} 篇中没有匹配项；清除筛选或加载更多。"
        }

        else -> {
            title = "还没有文章"
            body = "刷新订阅源后获取最新文章。"
        }
    }

    ThreadEmptyState(
        reason = state.emptyReason ?: ThreadEmptyReasonV2.NoContent,
        title = title,
        body = body,
        primaryAction = {
            Row(horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2)) {
                if (filtered) {
                    ThreadButton(
                        onClick = {
                            onEvent(ReaderEventV2.SelectSource(null))
                            onEvent(ReaderEventV2.SelectFilter(ReaderFilterV2.All))
                        },
                        text = "清除筛选",
                        size = ThreadButtonSize.Compact,
                    )
                } else {
                    ThreadButton(
                        onClick = { onEvent(ReaderEventV2.RefreshAll) },
                        text = "刷新全部",
                        size = ThreadButtonSize.Compact,
                        enabled = state.sources.isNotEmpty() && !state.refreshingAll,
                        loading = state.refreshingAll,
                    )
                }
                if (state.hasMore) {
                    ThreadButton(
                        onClick = { onEvent(ReaderEventV2.LoadMore) },
                        text = "加载更多",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReaderSourceSheetV2(
    dialog: ReaderSourceDialogV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = if (dialog.isEdit) "编辑订阅源" else "添加订阅源",
        subtitle = if (dialog.isEdit) {
            dialog.url
        } else {
            "支持 RSS、JSON 与 HTML；JSON/HTML 需填写选择器"
        },
        onDismiss = { onEvent(ReaderEventV2.DismissSourceDialog) },
        dismissContentDescription = "关闭订阅源表单",
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.DismissSourceDialog) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !dialog.saving,
            )
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.SaveSource) },
                text = if (dialog.isEdit) "保存" else "添加",
                size = ThreadButtonSize.Compact,
                loading = dialog.saving,
                enabled = dialog.supportsSubmit && !dialog.saving,
            )
        },
    ) {
        ThreadTextField(
            value = dialog.name,
            onValueChange = { onEvent(ReaderEventV2.DialogNameChanged(it)) },
            label = "名称",
            placeholder = "例如：少数派",
            enabled = !dialog.saving,
            contentDescription = "订阅源名称",
        )
        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = dialog.url,
            onValueChange = { onEvent(ReaderEventV2.DialogUrlChanged(it)) },
            label = "订阅地址",
            placeholder = "https://example.com/feed.xml",
            enabled = !dialog.saving,
            contentDescription = "订阅地址",
        )
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = "类型",
            style = typography.meta,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(spacing.s2))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ReaderFeedTypeV2.entries.forEach { type ->
                ThreadChip(
                    label = type.label,
                    selected = dialog.type == type,
                    onClick = { onEvent(ReaderEventV2.DialogTypeChanged(type)) },
                )
            }
        }
        if (dialog.type.usesSelectors) {
            Spacer(Modifier.height(spacing.s4))
            ReaderSelectorEditorV2(dialog = dialog, onEvent = onEvent)
        }
        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = dialog.description,
            onValueChange = { onEvent(ReaderEventV2.DialogDescriptionChanged(it)) },
            label = "描述（可选）",
            placeholder = "给这个订阅一句说明",
            enabled = !dialog.saving,
            contentDescription = "订阅描述",
        )
        dialog.error?.let { error ->
            Spacer(Modifier.height(spacing.s3))
            Text(
                text = error,
                style = typography.uiBody,
                color = colors.danger,
            )
        }
    }
}

/**
 * Ordered key/value selector editor. A blank or half-filled row is deliberately
 * kept in state until save so a mistyped pair is rejected, never dropped.
 */
@Composable
private fun ReaderSelectorEditorV2(
    dialog: ReaderSourceDialogV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Text(
        text = "选择器（${dialog.type.label}）",
        style = typography.meta,
        color = colors.inkSecondary,
    )
    Spacer(Modifier.height(spacing.s1))
    Text(
        text = "常用键：${dialog.type.selectorHintKeys.joinToString("、")}",
        style = typography.micro,
        color = colors.inkMuted,
    )
    Spacer(Modifier.height(spacing.s3))
    val keyHint = dialog.type.selectorHintKeys.firstOrNull().orEmpty()
    val valueHint = if (dialog.type == ReaderFeedTypeV2.Json) "$.items" else ".item"
    dialog.selectors.forEachIndexed { index, row ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadTextField(
                value = row.key,
                onValueChange = { onEvent(ReaderEventV2.DialogSelectorKeyChanged(index, it)) },
                label = if (index == 0) "键" else null,
                placeholder = keyHint,
                enabled = !dialog.saving,
                modifier = Modifier.weight(0.42f),
                contentDescription = "第 ${index + 1} 行选择器键",
            )
            ThreadTextField(
                value = row.value,
                onValueChange = { onEvent(ReaderEventV2.DialogSelectorValueChanged(index, it)) },
                label = if (index == 0) "值" else null,
                placeholder = valueHint,
                enabled = !dialog.saving,
                modifier = Modifier.weight(0.58f),
                contentDescription = "第 ${index + 1} 行选择器值",
            )
            ThreadIconButton(
                contentDescription = "删除第 ${index + 1} 行选择器",
                onClick = { onEvent(ReaderEventV2.RemoveSelectorRow(index)) },
                enabled = !dialog.saving,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("×", style = typography.label)
            }
        }
        Spacer(Modifier.height(spacing.s2))
    }
    ThreadButton(
        onClick = { onEvent(ReaderEventV2.AddSelectorRow) },
        text = "添加选择器",
        variant = ThreadButtonVariant.Secondary,
        size = ThreadButtonSize.Compact,
        enabled = !dialog.saving,
    )
    if (dialog.error == null) {
        dialog.selectorError()?.let { message ->
            Spacer(Modifier.height(spacing.s2))
            Text(text = message, style = typography.meta, color = colors.warn)
        }
    }
}

@Composable
private fun ReaderDeleteSheetV2(
    source: ReaderSourceV2,
    deleting: Boolean,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = "删除订阅源？",
        subtitle = source.name,
        onDismiss = { onEvent(ReaderEventV2.CancelDeleteSource) },
        dismissContentDescription = "取消删除",
        scrollable = false,
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.CancelDeleteSource) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !deleting,
            )
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.ConfirmDeleteSource) },
                text = "删除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                loading = deleting,
                enabled = !deleting,
            )
        },
    ) {
        Text(
            text = "删除后该订阅源及其已抓取的文章会从本机移除，此操作不可撤销。",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = spacing.s1,
                vertical = spacing.s3,
            ),
        )
    }
}

@Composable
private fun ReaderTransferSheetV2(
    transfer: ReaderTransferV2,
    busy: Boolean,
    message: String?,
    error: String?,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = transfer.title,
        subtitle = if (transfer.isImport) {
            "粘贴 OPML 2.0 或 Thread JSON 订阅文件"
        } else {
            "生成后可复制保存"
        },
        onDismiss = { onEvent(ReaderEventV2.TransferDismiss) },
        dismissContentDescription = "关闭订阅传输",
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.TransferDismiss) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
            )
        },
    ) {
        Text(
            text = "格式",
            style = typography.meta,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(spacing.s2))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ReaderTransferFormatV2.entries.forEach { format ->
                ThreadChip(
                    label = format.label,
                    selected = transfer.format == format,
                    onClick = {
                        onEvent(ReaderEventV2.TransferFormatChanged(format))
                    },
                )
            }
        }
        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = transfer.payload,
            onValueChange = { onEvent(ReaderEventV2.TransferPayloadChanged(it)) },
            label = if (transfer.isImport) "订阅文件内容" else "导出内容",
            placeholder = if (transfer.isImport) "粘贴内容…" else "点「生成」后显示",
            readOnly = !transfer.isImport,
            singleLine = false,
            loading = busy,
            enabled = !busy,
        )
        Spacer(Modifier.height(spacing.s3))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.TransferSubmit) },
                text = transfer.submitLabel,
                size = ThreadButtonSize.Compact,
                loading = busy,
                enabled = !busy,
            )
            if (!transfer.isImport && transfer.payload.isNotBlank()) {
                ThreadButton(
                    onClick = { onEvent(ReaderEventV2.TransferCopy) },
                    text = "复制",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = !busy,
                )
            }
        }
        message?.let {
            Spacer(Modifier.height(spacing.s3))
            Text(text = it, style = typography.uiBody, color = colors.ok)
        }
        error?.let {
            Spacer(Modifier.height(spacing.s3))
            Text(text = it, style = typography.uiBody, color = colors.danger)
        }
    }
}
