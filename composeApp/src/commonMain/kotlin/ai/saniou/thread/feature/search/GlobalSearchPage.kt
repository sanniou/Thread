package ai.saniou.thread.feature.search

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadSearchField
import ai.saniou.coreui.composition.LocalContentLinkHandler
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadEmptyState
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.forum.ui.components.SearchSuggestionRow
import ai.saniou.forum.workflow.search.SearchPage
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.FeedTopicRoute
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.feature.common.toThreadUiState
import ai.saniou.thread.feature.search.GlobalSearchContract.Event
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_clear
import thread.composeapp.generated.resources.label_global_discovery
import thread.composeapp.generated.resources.s_0dfffe9881
import thread.composeapp.generated.resources.s_3b89e3b012
import thread.composeapp.generated.resources.s_61bcd04508
import thread.composeapp.generated.resources.s_6c53fc701c
import thread.composeapp.generated.resources.s_98d1a2291c
import thread.composeapp.generated.resources.label_local_first
import thread.composeapp.generated.resources.s_a970323576
import thread.composeapp.generated.resources.s_cf392f36e1
import thread.composeapp.generated.resources.s_d01a73e67b
import thread.composeapp.generated.resources.s_e33f273247
import thread.composeapp.generated.resources.s_e5acde55aa

private const val MIN_QUERY_LENGTH = 2

object GlobalSearchPage : Screen {
    /** Test seam: marks the primary results/state surface for page-level UI smoke tests. */
    internal const val STATE_SLOT_TAG = "global-search-state-slot"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: GlobalSearchViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsState()
        val collectionResults = viewModel.collectionResults.collectAsLazyPagingItems()
        val snackbar = remember { SnackbarHostState() }
        val contentLinkHandler = LocalContentLinkHandler.current
        val spacing = MaterialTheme.spacing

        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is GlobalSearchContract.Effect.OpenResult -> when (effect.result.type) {
                        GlobalSearchType.ARTICLE -> navigator.push(ArticleDetailPage(effect.result.id))
                        GlobalSearchType.TOPIC -> navigator.push(
                            FeedTopicRoute(effect.result.sourceId, effect.result.id),
                        )
                        GlobalSearchType.COMMENT -> navigator.push(
                            FeedTopicRoute(effect.result.sourceId, effect.result.contextId ?: effect.result.id),
                        )
                        GlobalSearchType.SOCIAL -> contentLinkHandler?.invoke(
                            "thread://social/${effect.result.sourceId}/${effect.result.id}",
                        )
                    }

                    is GlobalSearchContract.Effect.OpenSourceSearch -> navigator.push(
                        SearchPage(sourceId = effect.sourceId, initialQuery = effect.query),
                    )
                }
            }
        }
        LaunchedEffect(state.message) {
            state.message?.let {
                snackbar.showSnackbar(it)
                viewModel.onEvent(Event.MessageShown)
            }
        }

        val usesCollection = state.activeCollectionId != null
        val shortQuery = state.query.trim().length < MIN_QUERY_LENGTH
        val resultsState: ThreadUiState<Unit> = when {
            usesCollection -> collectionResults.toThreadUiState(
                emptyReason = ThreadEmptyReason.Search,
                fallbackErrorMessage = stringResource(Res.string.s_d01a73e67b),
            )

            state.isSearching -> ThreadUiState.Loading
            shortQuery -> ThreadUiState.Empty(ThreadEmptyReason.Search)
            state.response?.results.isNullOrEmpty() -> ThreadUiState.Empty(ThreadEmptyReason.Search)
            else -> ThreadUiState.Content(Unit)
        }
        val collectionFilterItems = state.smartCollections.map { collection ->
            ThreadFilterItem(
                id = collection.id,
                label = collection.name,
                selected = state.activeCollectionId == collection.id,
                leadingIcon = Icons.Default.AutoAwesome,
            )
        }
        val typeFilterItems = GlobalSearchType.entries.map { type ->
            val presentation = type.presentation()
            ThreadFilterItem(
                id = type.name,
                label = presentation.label,
                selected = type in state.selectedTypes,
                enabled = type !in state.selectedTypes || state.selectedTypes.size > 1,
                leadingIcon = presentation.icon,
            )
        }
        val hasFilters = state.query.isNotEmpty() ||
            state.activeCollectionId != null ||
            state.selectedTypes.size != GlobalSearchType.entries.size

        Box(modifier = Modifier.fillMaxSize()) {
            ThreadScreenScaffold(
                title = stringResource(Res.string.label_global_discovery),
                eyebrow = stringResource(Res.string.s_cf392f36e1),
                subtitle = stringResource(Res.string.s_61bcd04508),
            ) { pagePadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pagePadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.listGap),
                ) {
                    ContextHero(
                        icon = Icons.Default.Search,
                        title = stringResource(Res.string.s_6c53fc701c),
                        subtitle = stringResource(Res.string.s_3b89e3b012),
                        metric = state.response?.let {
                            stringResource(Res.string.s_98d1a2291c, it.totalCount)
                        } ?: stringResource(Res.string.label_local_first),
                    )
                    ThreadCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(spacing.lg),
                    ) {
                        if (collectionFilterItems.isNotEmpty()) {
                            Text(
                                text = stringResource(Res.string.s_e33f273247),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            ThreadFilterBar(
                                items = collectionFilterItems,
                                onSelect = { item ->
                                    viewModel.onEvent(
                                        Event.ApplyCollection(
                                            item.id.takeUnless { state.activeCollectionId == it },
                                        ),
                                    )
                                },
                            )
                        }
                        ThreadSearchField(
                            value = state.query,
                            onValueChange = { viewModel.onEvent(Event.QueryChanged(it)) },
                            placeholder = stringResource(Res.string.s_a970323576),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ThreadFilterBar(
                            items = typeFilterItems,
                            onSelect = { item ->
                                val type = GlobalSearchType.entries.first { it.name == item.id }
                                viewModel.onEvent(Event.TypeToggled(type))
                            },
                            trailing = if (hasFilters) {
                                {
                                    ThreadButton(
                                        onClick = { viewModel.onEvent(Event.Clear) },
                                        text = stringResource(Res.string.action_clear),
                                        variant = ThreadButtonVariant.Ghost,
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                    if (state.suggestions.isNotEmpty()) {
                        SearchSuggestionRow(
                            suggestions = state.suggestions,
                            onSelect = { viewModel.onEvent(Event.OpenRemoteSearch(it)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ThreadStateHost(
                        state = resultsState,
                        modifier = Modifier.weight(1f).fillMaxWidth().testTag(STATE_SLOT_TAG),
                        empty = { empty ->
                            if (shortQuery && !usesCollection) {
                                SearchGuidance()
                            } else {
                                ThreadEmptyState(empty)
                            }
                        },
                        content = { _, _ ->
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (usesCollection) {
                                    (collectionResults.loadState.refresh as? LoadState.Error)?.let { refresh ->
                                        ThreadInlineError(
                                            message = refresh.error.message
                                                ?: stringResource(Res.string.s_d01a73e67b),
                                            onRetry = collectionResults::retry,
                                        )
                                    }
                                    GlobalSearchPagingResults(
                                        results = collectionResults,
                                        modifier = Modifier.fillMaxSize(),
                                        onOpen = viewModel::open,
                                    )
                                } else {
                                    GlobalSearchResults(
                                        results = state.response?.results.orEmpty(),
                                        modifier = Modifier.fillMaxSize(),
                                        onOpen = viewModel::open,
                                    )
                                }
                            }
                        },
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun SearchGuidance() {
    val spacing = MaterialTheme.spacing
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = spacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(Res.string.s_e5acde55aa),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(Res.string.s_0dfffe9881),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
