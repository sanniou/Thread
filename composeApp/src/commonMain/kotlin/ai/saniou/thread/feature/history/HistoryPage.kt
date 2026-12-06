package ai.saniou.thread.feature.history

import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.widgets.ArticleItem
import ai.saniou.forum.ui.components.TopicCard
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.FeedTopicRoute
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.feature.common.toThreadUiState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_article
import thread.composeapp.generated.resources.label_browse_history
import thread.composeapp.generated.resources.label_post
import thread.composeapp.generated.resources.s_447b732eb0
import thread.composeapp.generated.resources.s_f9bb327879
import thread.composeapp.generated.resources.s_d01a73e67b

private const val FILTER_ALL = "all"
private const val FILTER_POST = "post"
private const val FILTER_ARTICLE = "article"

class HistoryPage : Screen {
    @Composable
    override fun Content() {
        val viewModel: HistoryViewModel = rememberScreenModel()
        val navigator = LocalNavigator.currentOrThrow
        val uiState by viewModel.state.collectAsState()
        val historyItems = uiState.historyItems.collectAsLazyPagingItems()
        val typeFilter = uiState.typeFilter

        val filterItems = listOf(
            ThreadFilterItem(
                id = FILTER_ALL,
                label = stringResource(Res.string.label_all),
                selected = typeFilter == null,
            ),
            ThreadFilterItem(
                id = FILTER_POST,
                label = stringResource(Res.string.label_post),
                selected = typeFilter == FILTER_POST,
            ),
            ThreadFilterItem(
                id = FILTER_ARTICLE,
                label = stringResource(Res.string.label_article),
                selected = typeFilter == FILTER_ARTICLE,
            ),
        )
        val state = historyItems.toThreadUiState(
            emptyReason = if (typeFilter == null) ThreadEmptyReason.NoData else ThreadEmptyReason.Filtered,
            fallbackErrorMessage = stringResource(Res.string.s_d01a73e67b),
        )
        val spacing = MaterialTheme.spacing

        ThreadScreenScaffold(
            title = stringResource(Res.string.label_browse_history),
            subtitle = stringResource(Res.string.s_f9bb327879),
            meta = if (historyItems.itemCount > 0) {
                stringResource(Res.string.s_447b732eb0, historyItems.itemCount)
            } else {
                null
            },
        ) { pagePadding ->
            Column(modifier = Modifier.fillMaxSize().padding(pagePadding)) {
                ThreadFilterBar(
                    items = filterItems,
                    onSelect = { item ->
                        viewModel.onEvent(
                            HistoryContract.Event.FilterChanged(item.id.takeUnless { it == FILTER_ALL }),
                        )
                    },
                )
                ThreadStateHost(
                    state = state,
                    modifier = Modifier.fillMaxSize().padding(top = spacing.md),
                    content = { _, _ ->
                        Column(modifier = Modifier.fillMaxSize()) {
                            (historyItems.loadState.refresh as? LoadState.Error)?.let { refresh ->
                                ThreadInlineError(
                                    message = refresh.error.message
                                        ?: stringResource(Res.string.s_d01a73e67b),
                                    onRetry = historyItems::retry,
                                )
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = spacing.pageVertical),
                                verticalArrangement = Arrangement.spacedBy(spacing.listGap),
                            ) {
                                items(
                                    count = historyItems.itemCount,
                                    key = { index ->
                                        when (val entry = historyItems.peek(index)) {
                                            is HistoryUiItem.DateSeparator -> "date:${entry.date}"
                                            is HistoryUiItem.Item -> entry.history.uniqueId
                                            null -> "history-placeholder:$index"
                                        }
                                    },
                                ) { index ->
                                    when (val item = historyItems[index]) {
                                        is HistoryUiItem.DateSeparator -> {
                                            Text(
                                                text = item.date,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(MaterialTheme.colorScheme.background)
                                                    .padding(vertical = spacing.sm),
                                            )
                                        }

                                        is HistoryUiItem.Item -> when (val history = item.history) {
                                            is ai.saniou.thread.domain.model.history.HistoryReply -> Unit

                                            is HistoryPost -> {
                                                TopicCard(
                                                    topic = history.post,
                                                    onClick = {
                                                        navigator.push(
                                                            FeedTopicRoute(history.post.sourceId, history.post.id),
                                                        )
                                                    },
                                                    onImageClick = { _ ->
                                                        navigator.push(
                                                            FeedTopicRoute(history.post.sourceId, history.post.id),
                                                        )
                                                    },
                                                    onUserClick = { },
                                                )
                                            }

                                            is HistoryArticle -> {
                                                ArticleItem(
                                                    article = history.article,
                                                    sourceName = history.sourceName,
                                                    onClick = {
                                                        navigator.push(ArticleDetailPage(history.article.id))
                                                    },
                                                    showUnreadIndicator = false,
                                                )
                                            }
                                        }

                                        null -> Unit
                                    }
                                }
                                item(key = "history-paging-append") {
                                    PagingAppendState(historyItems)
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}
