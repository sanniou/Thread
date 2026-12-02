package ai.saniou.feature.feed.workflow

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.layout.AdaptiveSidebarScaffold
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.state.PagingStateLayout
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.ArticleItem as ArticleListItem
import ai.saniou.coreui.widgets.CacheStatusBanner
import ai.saniou.coreui.widgets.CacheStatusTone
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.coreui.widgets.KeyedLazyListState
import ai.saniou.coreui.widgets.PullToRefreshWrapper
import ai.saniou.thread.domain.model.feed.ArticleItem
import ai.saniou.thread.domain.model.feed.PostItem
import ai.saniou.thread.domain.model.feed.SocialItem
import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.social.SocialPost
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import org.jetbrains.compose.resources.stringResource
import thread.feature_feed.generated.resources.Res
import thread.feature_feed.generated.resources.action_refresh
import thread.feature_feed.generated.resources.cache_first_local
import thread.feature_feed.generated.resources.cache_sources_isolated
import thread.feature_feed.generated.resources.cache_still_readable
import thread.feature_feed.generated.resources.s_3e14c19001
import thread.feature_feed.generated.resources.s_6414520846
import thread.feature_feed.generated.resources.s_750ec0e335
import thread.feature_feed.generated.resources.s_89f66ab502
import thread.feature_feed.generated.resources.s_924ce8c469
import thread.feature_feed.generated.resources.s_ae1913973c
import thread.feature_feed.generated.resources.s_cec000d0c0
import thread.feature_feed.generated.resources.s_f82f565394
import thread.feature_feed.generated.resources.s_ffc7247056

@Composable
fun UnifiedFeedPage(
    viewModel: FeedViewModel,
    onOpenTopic: (Topic) -> Unit,
    onOpenArticle: (Article) -> Unit,
    onOpenSocial: (SocialPost) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val timeline = viewModel.timeline.collectAsLazyPagingItems()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                FeedContract.Effect.RefreshPaging -> timeline.refresh()
            }
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.onEvent(FeedContract.Event.MessageShown)
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val drawerContent = @Composable {
        FeedFilterDrawer(
            state = state,
            onEvent = viewModel::onEvent,
        )
    }
    AdaptiveSidebarScaffold(
        modifier = Modifier.threadShortcutHost(
            ThreadShortcut(Key.R) { viewModel.onEvent(FeedContract.Event.Refresh) },
        ),
        drawerState = drawerState,
        coroutineScope = scope,
        sidebar = drawerContent,
    ) { showMenu, openSidebar ->
        FeedScaffold(
            state = state,
            timeline = timeline,
            snackbarHostState = snackbarHostState,
            showMenu = showMenu,
            onMenu = openSidebar,
            onRefresh = { viewModel.onEvent(FeedContract.Event.Refresh) },
            onOpenTopic = onOpenTopic,
            onOpenArticle = onOpenArticle,
            onOpenSocial = onOpenSocial,
            onListPositionChanged = { contextKey, index, offset ->
                viewModel.onEvent(FeedContract.Event.ListPositionChanged(contextKey, index, offset))
            },
            onEvent = viewModel::onEvent,
        )
    }
}

@Composable
private fun FeedScaffold(
    state: FeedUiState,
    timeline: LazyPagingItems<TimelineItem>,
    snackbarHostState: SnackbarHostState,
    showMenu: Boolean,
    onMenu: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTopic: (Topic) -> Unit,
    onOpenArticle: (Article) -> Unit,
    onOpenSocial: (SocialPost) -> Unit,
    onListPositionChanged: (String, Int, Int) -> Unit,
    onEvent: (FeedContract.Event) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val selectionCount = state.selectedSourceIds.size +
        (if (state.includeReader) 1 else 0) +
        (if (state.includeSocial) state.selectedSocialSourceIds.size else 0)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContextHero(
                icon = Icons.Default.DynamicFeed,
                title = stringResource(Res.string.s_ae1913973c),
                subtitle = stringResource(Res.string.s_750ec0e335),
                metric = stringResource(Res.string.s_f82f565394, selectionCount),
                modifier = Modifier.fillMaxWidth().widthIn(max = Dimens.contentMaxWidth)
                    .padding(
                        horizontal = spacing.pageHorizontal,
                        vertical = spacing.lg,
                    ),
                actions = {
                    if (showMenu) {
                        ThreadIconButton(
                            icon = Icons.Default.Menu,
                            contentDescription = stringResource(Res.string.s_3e14c19001),
                            onClick = onMenu,
                            variant = ThreadIconButtonVariant.Ghost,
                        )
                    }
                    if (state.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(spacing.xl),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        ThreadIconButton(
                            icon = Icons.Default.Refresh,
                            contentDescription = stringResource(Res.string.action_refresh),
                            onClick = onRefresh,
                            variant = ThreadIconButtonVariant.Ghost,
                        )
                    }
                },
            )
            val cacheTone = when {
                state.isRefreshing -> CacheStatusTone.REFRESHING
                state.refreshFailures.isNotEmpty() -> CacheStatusTone.STALE
                else -> CacheStatusTone.CACHED
            }
            val cacheTitle = when (cacheTone) {
                CacheStatusTone.REFRESHING -> stringResource(Res.string.s_ffc7247056)
                CacheStatusTone.STALE -> stringResource(Res.string.cache_still_readable)
                else -> stringResource(Res.string.cache_first_local)
            }
            val cacheDetail = when (cacheTone) {
                CacheStatusTone.REFRESHING -> stringResource(Res.string.s_cec000d0c0)
                CacheStatusTone.STALE -> stringResource(Res.string.cache_sources_isolated, state.refreshFailures.size)
                else -> stringResource(Res.string.s_89f66ab502)
            }
            CacheStatusBanner(
                title = cacheTitle,
                tone = cacheTone,
                detail = cacheDetail,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = Dimens.contentMaxWidth)
                    .padding(horizontal = spacing.pageHorizontal, vertical = spacing.xs),
            )
            // Refresh failures stay a row above the timeline: cached items remain
            // visible and retry does not clear the list.
            if (state.refreshFailures.isNotEmpty()) {
                ThreadInlineError(
                    message = stringResource(Res.string.s_6414520846, state.refreshFailures.size),
                    onRetry = onRefresh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = Dimens.contentMaxWidth)
                        .padding(horizontal = spacing.pageHorizontal),
                )
            }
            PullToRefreshWrapper(
                isRefreshing = state.isRefreshing,
                onRefreshTrigger = onRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth().widthIn(max = Dimens.contentMaxWidth),
            ) {
                PagingStateLayout(
                    items = timeline,
                    modifier = Modifier.fillMaxSize(),
                    empty = {
                        FeedEmptyState(
                            hasSelection = state.selectedSourceIds.isNotEmpty() ||
                                state.includeReader ||
                                (state.includeSocial && state.selectedSocialSourceIds.isNotEmpty()),
                            hasAnySource = state.sources.isNotEmpty() || state.socialSources.isNotEmpty(),
                            onRefresh = onRefresh,
                            onOpenFilters = if (showMenu) onMenu else null,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    },
                ) {
                    val listStateKey = buildString {
                        append(state.selectedSourceIds.sorted().joinToString(","))
                        append(":reader=")
                        append(state.includeReader)
                        append(":social=")
                        append(state.includeSocial)
                        append(':')
                        append(state.selectedSocialSourceIds.sorted().joinToString(","))
                    }
                    val restoredAnchor = state.listAnchor?.takeIf { it.contextKey == listStateKey }
                    KeyedLazyListState(
                        stateKey = listStateKey,
                        initialIndex = restoredAnchor?.index ?: 0,
                        initialOffset = restoredAnchor?.offset ?: 0,
                        onPositionChanged = { index, offset ->
                            onListPositionChanged(listStateKey, index, offset)
                        },
                    ) { listState ->
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                horizontal = spacing.pageHorizontal,
                                vertical = spacing.sm,
                            ),
                            verticalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            items(
                                count = timeline.itemCount,
                                key = timeline.itemKey { it.uniqueId },
                            ) { index ->
                                val itemModifier = threadAnimateItem()
                                when (val item = timeline[index]) {
                                    is PostItem -> TimelinePostCard(item.post, onOpenTopic, modifier = itemModifier)
                                    is ArticleItem -> ArticleListItem(
                                        article = item.article,
                                        sourceName = item.sourceName,
                                        onClick = { onOpenArticle(item.article) },
                                        modifier = itemModifier,
                                    )

                                    is SocialItem -> TimelineSocialCard(
                                        item = item,
                                        onOpen = { onOpenSocial(item.post) },
                                        onInteract = { interaction, enabled ->
                                            onEvent(FeedContract.Event.InteractSocial(item.post, interaction, enabled))
                                        },
                                        modifier = itemModifier,
                                    )

                                    null -> Unit
                                }
                            }
                            item(key = "paging-append") { PagingAppendState(timeline, showEnd = false) }
                            if (state.includeSocial && state.selectedSocialSourceIds.isNotEmpty()) {
                                item(key = "load-older-social") {
                                    Box(
                                        Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ThreadButton(
                                            onClick = { onEvent(FeedContract.Event.LoadOlderSocial) },
                                            text = stringResource(Res.string.s_924ce8c469),
                                            variant = ThreadButtonVariant.Ghost,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
