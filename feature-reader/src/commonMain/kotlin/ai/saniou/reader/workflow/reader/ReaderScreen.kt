package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.layout.AdaptiveSidebarScaffold
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.state.localizedMessage
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.theme.threadTweenSpec
import ai.saniou.coreui.widgets.CacheStatusBanner
import ai.saniou.coreui.widgets.CacheStatusTone
import ai.saniou.coreui.widgets.RefreshDiagnosticsBanner
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.cache_first_local
import thread.feature_reader.generated.resources.cache_sources_isolated
import thread.feature_reader.generated.resources.cache_still_readable
import thread.feature_reader.generated.resources.label_unknown_source
import thread.feature_reader.generated.resources.s_7829a6c547
import thread.feature_reader.generated.resources.s_ad3c05564d
import thread.feature_reader.generated.resources.s_c5c986c21d

class ReaderPage(
    private val initialImportFormat: ReaderSubscriptionFormat? = null,
) : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = rememberScreenModel<ReaderViewModel>()
        val state by viewModel.state.collectAsState()
        val articles = state.articles.collectAsLazyPagingItems()
        var isAddSheetShown by rememberSaveable { mutableStateOf(false) }
        var editingSource by remember { mutableStateOf<FeedSource?>(null) }
        var isSearchActive by rememberSaveable { mutableStateOf(false) }
        var previewArticle by remember { mutableStateOf<Article?>(null) }
        val snackbarHostState = remember { SnackbarHostState() }
        val searchFocusRequester = remember { FocusRequester() }

        LaunchedEffect(initialImportFormat) {
            initialImportFormat?.let { viewModel.onEvent(ReaderContract.Event.OnShowImport(it)) }
        }

        LaunchedEffect(isSearchActive) {
            if (isSearchActive) searchFocusRequester.requestFocus()
        }

        LaunchedEffect(state.message) {
            state.message?.let {
                snackbarHostState.showSnackbar(it)
                viewModel.onEvent(ReaderContract.Event.OnMessageShown)
            }
        }

        state.transferDialog?.let { dialog ->
            ReaderTransferDialog(
                dialog = dialog,
                isWorking = state.isTransferWorking,
                onDismiss = { viewModel.onEvent(ReaderContract.Event.OnDismissTransfer) },
                onImport = { payload ->
                    viewModel.onEvent(ReaderContract.Event.OnImportSubscriptions(payload, dialog.format))
                },
            )
        }

        val scope = rememberCoroutineScope()

        // Add/edit source sheet stays a local overlay: it owns its own draft state.
        if (isAddSheetShown || editingSource != null) {
            val addFeedSourceViewModel = remember(editingSource) {
                AddFeedSourceViewModel(sourceToEdit = editingSource, scope = scope)
            }
            AddFeedSourceSheet(
                viewModel = addFeedSourceViewModel,
                onDismiss = {
                    isAddSheetShown = false
                    editingSource = null
                },
                onSave = { source ->
                    viewModel.onEvent(ReaderContract.Event.OnSaveSource(source))
                    isAddSheetShown = false
                    editingSource = null
                },
            )
        }

        val windowInfo = LocalThreadWindowInfo.current
        val drawerState = rememberDrawerState(DrawerValue.Closed)

        val navigationContent = @Composable {
            ReaderSidebar(
                sources = state.feedSources,
                articleCounts = state.articleCounts,
                selectedSourceId = state.selectedFeedSourceId,
                schedulerState = state.scheduler,
                onSelect = {
                    viewModel.onEvent(ReaderContract.Event.OnSelectFeedSource(it))
                    if (!windowInfo.hasPermanentFeatureSidebar) scope.launch { drawerState.close() }
                },
                onEdit = { editingSource = it },
                onDelete = { viewModel.onEvent(ReaderContract.Event.OnDeleteSource(it)) },
                onRefresh = { viewModel.onEvent(ReaderContract.Event.OnRefreshFeedSource(it)) },
                onAdd = {
                    editingSource = null
                    isAddSheetShown = true
                    if (!windowInfo.hasPermanentFeatureSidebar) scope.launch { drawerState.close() }
                },
            )
        }

        AdaptiveSidebarScaffold(
            modifier = Modifier.threadShortcutHost(
                ThreadShortcut(Key.K) { isSearchActive = true },
                ThreadShortcut(Key.R) { viewModel.onEvent(ReaderContract.Event.OnRefreshAll) },
                ThreadShortcut(Key.Escape, command = false) {
                    when {
                        previewArticle != null -> previewArticle = null
                        isSearchActive -> {
                            isSearchActive = false
                            viewModel.onEvent(ReaderContract.Event.OnSearchQueryChanged(""))
                        }
                    }
                },
            ),
            drawerState = drawerState,
            coroutineScope = scope,
            sidebar = navigationContent,
        ) { showMenu, openSidebar ->
            ReaderScreen(
                state = state,
                articles = articles,
                isSearchActive = isSearchActive,
                searchFocusRequester = searchFocusRequester,
                showMenu = showMenu,
                onSearchActiveChange = { isSearchActive = it },
                onSearchQueryChanged = {
                    viewModel.onEvent(ReaderContract.Event.OnSearchQueryChanged(it))
                },
                onRefreshAll = { viewModel.onEvent(ReaderContract.Event.OnRefreshAll) },
                onMenuClick = openSidebar,
                onArticleClick = { article ->
                    viewModel.onEvent(ReaderContract.Event.OnMarkArticleAsRead(article.id, true))
                    if (windowInfo.supportsListDetail) {
                        previewArticle = article
                    } else {
                        navigator.push(ArticleDetailPage(article.id))
                    }
                },
                previewArticle = previewArticle,
                onDismissPreview = { previewArticle = null },
                onOpenArticleDetail = { navigator.push(ArticleDetailPage(it.id)) },
                onFilterChange = { viewModel.onEvent(ReaderContract.Event.OnFilterChanged(it)) },
                onListPositionChanged = { contextKey, index, offset ->
                    viewModel.onEvent(
                        ReaderContract.Event.OnListPositionChanged(contextKey, index, offset)
                    )
                },
                snackbarHostState = snackbarHostState,
                onExport = { viewModel.onEvent(ReaderContract.Event.OnExportSubscriptions(it)) },
                onImport = { viewModel.onEvent(ReaderContract.Event.OnShowImport(it)) },
                onAddSource = {
                    editingSource = null
                    isAddSheetShown = true
                },
            )
        }
    }
}

@Composable
private fun ReaderScreen(
    state: ReaderUiState,
    articles: LazyPagingItems<Article>,
    isSearchActive: Boolean,
    searchFocusRequester: FocusRequester,
    showMenu: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onMenuClick: () -> Unit,
    onArticleClick: (Article) -> Unit,
    previewArticle: Article?,
    onDismissPreview: () -> Unit,
    onOpenArticleDetail: (Article) -> Unit,
    onFilterChange: (ArticleFilter) -> Unit,
    onListPositionChanged: (String, Int, Int) -> Unit,
    snackbarHostState: SnackbarHostState,
    onExport: (ReaderSubscriptionFormat) -> Unit,
    onImport: (ReaderSubscriptionFormat) -> Unit,
    onAddSource: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = Dimens.contentMaxWidth)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = spacing.pageHorizontal, vertical = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                ReaderHeader(
                    state = state,
                    isSearchActive = isSearchActive,
                    searchFocusRequester = searchFocusRequester,
                    showMenuIcon = showMenu,
                    onSearchActiveChange = onSearchActiveChange,
                    onSearchQueryChanged = onSearchQueryChanged,
                    onRefreshAll = onRefreshAll,
                    onMenuClick = onMenuClick,
                    onExport = onExport,
                    onImport = onImport,
                    onAddSource = onAddSource,
                )
                val isRefreshing = state.feedSources.any { it.isRefreshing }
                val cacheTone = when {
                    isRefreshing -> CacheStatusTone.REFRESHING
                    state.refreshFailures.isNotEmpty() -> CacheStatusTone.STALE
                    else -> CacheStatusTone.CACHED
                }
                val cacheTitle = when (cacheTone) {
                    CacheStatusTone.REFRESHING -> stringResource(Res.string.s_c5c986c21d)
                    CacheStatusTone.STALE -> stringResource(Res.string.cache_still_readable)
                    else -> stringResource(Res.string.cache_first_local)
                }
                val cacheDetail = when (cacheTone) {
                    CacheStatusTone.REFRESHING -> stringResource(Res.string.s_ad3c05564d)
                    CacheStatusTone.STALE -> stringResource(Res.string.cache_sources_isolated, state.refreshFailures.size)
                    else -> stringResource(Res.string.s_7829a6c547)
                }
                CacheStatusBanner(
                    title = cacheTitle,
                    tone = cacheTone,
                    detail = cacheDetail,
                    modifier = Modifier.fillMaxWidth(),
                )
                RefreshDiagnosticsBanner(
                    failures = state.refreshFailures,
                    onRetry = onRefreshAll,
                )
                // Operation failures were previously dropped on the floor; they are
                // recoverable through the same refresh path.
                state.error?.let { error ->
                    ThreadInlineError(
                        message = error.localizedMessage(),
                        onRetry = onRefreshAll,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ReaderFilterBar(
                    selectedFilter = state.articleFilter,
                    onFilterChange = onFilterChange,
                )
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    ReaderArticleList(
                        state = state,
                        articles = articles,
                        onArticleClick = onArticleClick,
                        onListPositionChanged = onListPositionChanged,
                        onAddSource = onAddSource,
                        onRefreshAll = onRefreshAll,
                    )
                }
                AnimatedVisibility(
                    visible = previewArticle != null && LocalThreadWindowInfo.current.supportsListDetail,
                    enter = fadeIn(animationSpec = threadTweenSpec()) +
                        slideInHorizontally(animationSpec = threadTweenSpec()) { it / 6 },
                    exit = fadeOut(animationSpec = threadTweenSpec()) +
                        slideOutHorizontally(animationSpec = threadTweenSpec()) { it / 6 },
                ) {
                    val article = previewArticle
                    if (article != null) {
                        Row(Modifier.fillMaxHeight()) {
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            ReaderPreviewPane(
                                article = article,
                                sourceName = state.feedSources.firstOrNull { it.id == article.feedSourceId }?.name
                                    ?: stringResource(Res.string.label_unknown_source),
                                onDismiss = onDismissPreview,
                                onOpenFull = { onOpenArticleDetail(article) },
                                modifier = Modifier.widthIn(min = 440.dp, max = 600.dp).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}
