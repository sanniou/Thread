package ai.saniou.forum.workflow.search

import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ThreadCommandBar
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.coreui.widgets.ThreadFilterBar
import ai.saniou.coreui.widgets.ThreadSearchField
import ai.saniou.forum.ui.components.SearchSuggestionRow
import ai.saniou.forum.workflow.image.ImagePreviewPage
import ai.saniou.forum.workflow.image.ImagePreviewViewModelParams
import ai.saniou.forum.workflow.search.SearchContract.Event
import ai.saniou.forum.workflow.search.SearchContract.SearchType
import ai.saniou.forum.workflow.topic.TopicPage
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import ai.saniou.forum.workflow.user.UserDetailPage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.channel_search_placeholder
import thread.feature_forum.generated.resources.channel_search_title
import thread.feature_forum.generated.resources.eyebrow_discovery
import thread.feature_forum.generated.resources.s_097aa90342
import thread.feature_forum.generated.resources.s_0deb34a438
import thread.feature_forum.generated.resources.s_197e4877f3
import thread.feature_forum.generated.resources.s_25d6453d01
import thread.feature_forum.generated.resources.s_a7591bfa06
import thread.feature_forum.generated.resources.search_type_channel
import thread.feature_forum.generated.resources.search_type_user

data class SearchPage(
    val sourceId: String,
    val channelId: String? = null,
    val channelName: String? = null,
    val initialQuery: String = "",
) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val channelScoped = !channelId.isNullOrBlank() || !channelName.isNullOrBlank()
        val vmTag = if (channelScoped) {
            "$sourceId|channel|${channelId.orEmpty()}|${channelName.orEmpty()}"
        } else {
            sourceId
        }
        val di = localDI()
        val viewModel: SearchViewModel = rememberScreenModel(tag = "$vmTag|${initialQuery.trim()}") {
            di.direct.factory<SearchViewModelParams, SearchViewModel>()(
                SearchViewModelParams(
                    sourceId = sourceId,
                    channelId = channelId,
                    channelName = channelName,
                    initialQuery = initialQuery,
                ),
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()

        ThreadDetailScaffold(
            title = stringResource(
                if (channelScoped) Res.string.channel_search_title else Res.string.s_097aa90342,
            ),
            eyebrow = stringResource(Res.string.eyebrow_discovery),
            subtitle = if (channelScoped) {
                channelName?.takeIf { it.isNotBlank() }
                    ?: channelId.orEmpty()
            } else {
                stringResource(Res.string.s_a7591bfa06, sourceId)
            },
            onBack = navigator::pop,
        ) { paddingValues ->
            Column(
                modifier = Modifier.fillMaxSize().padding(paddingValues)
                    .background(MaterialTheme.colorScheme.background),
            ) {
                ThreadCommandBar(
                    modifier = Modifier.fillMaxWidth().widthIn(max = Dimens.contentMaxWidth)
                        .align(Alignment.CenterHorizontally)
                        .padding(
                            horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                            vertical = 16.dp,
                        ),
                    primary = {
                        ThreadSearchField(
                            query = state.query,
                            onQueryChange = { viewModel.onEvent(Event.QueryChanged(it)) },
                            onClear = { viewModel.onEvent(Event.ClearQuery) },
                            placeholder = stringResource(
                                if (channelScoped) Res.string.channel_search_placeholder
                                else Res.string.s_25d6453d01,
                            ),
                        )
                    },
                    secondary = {
                        if (!channelScoped) {
                            val searchTypeLabels = mapOf(
                                SearchType.THREAD to stringResource(Res.string.s_0deb34a438),
                                SearchType.REPLY to stringResource(Res.string.s_197e4877f3),
                                SearchType.CHANNEL to stringResource(Res.string.search_type_channel),
                                SearchType.USER to stringResource(Res.string.search_type_user),
                            )
                            ThreadFilterBar(
                                items = SearchType.entries,
                                selected = state.searchType,
                                label = { searchTypeLabels[it] ?: it.name },
                                onSelect = { viewModel.onEvent(Event.TypeChanged(it)) },
                            )
                        }
                    },
                )
                if (state.suggestions.isNotEmpty()) {
                    SearchSuggestionRow(
                        suggestions = state.suggestions,
                        onSelect = { viewModel.onEvent(Event.ApplySuggestion(it)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = Dimens.contentMaxWidth)
                            .align(Alignment.CenterHorizontally)
                            .padding(
                                horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                                vertical = 4.dp,
                            ),
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    if (state.query.isBlank()) {
                        SearchIdleState(
                            channelScoped = channelScoped,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        when (state.searchType) {
                            SearchType.THREAD -> {
                                val threads = viewModel.state.collectAsStateWithLifecycle()
                                    .value.threadPagingData.collectAsLazyPagingItems()
                                SearchThreadResultList(
                                    threads = threads,
                                    onThreadClick = { threadId -> navigator.push(TopicDetailPage(threadId)) },
                                    onImageClick = { _, img ->
                                        navigator.push(
                                            ImagePreviewPage(
                                                ImagePreviewViewModelParams(initialImages = listOf(img)),
                                            )
                                        )
                                    },
                                    onUserClick = { userHash ->
                                        navigator.push(UserDetailPage(sourceId, userHash))
                                    },
                                )
                            }

                            SearchType.REPLY -> {
                                val replies = viewModel.state.collectAsStateWithLifecycle()
                                    .value.replyPagingData.collectAsLazyPagingItems()
                                SearchReplyResultList(
                                    replies = replies,
                                    onReplyClick = { reply -> navigator.push(TopicDetailPage(reply.topicId)) },
                                    onImageClick = { _, img ->
                                        navigator.push(
                                            ImagePreviewPage(
                                                ImagePreviewViewModelParams(initialImages = listOf(img)),
                                            )
                                        )
                                    },
                                )
                            }

                            SearchType.CHANNEL -> {
                                val channels = viewModel.state.collectAsStateWithLifecycle()
                                    .value.channelPagingData.collectAsLazyPagingItems()
                                SearchChannelResultList(
                                    channels = channels,
                                    onChannelClick = { channel ->
                                        navigator.push(
                                            TopicPage(
                                                sourceId = sourceId,
                                                forumId = channel.id,
                                                fgroupId = channel.groupId,
                                            )
                                        )
                                    },
                                )
                            }

                            SearchType.USER -> {
                                val users = viewModel.state.collectAsStateWithLifecycle()
                                    .value.userPagingData.collectAsLazyPagingItems()
                                SearchUserResultList(
                                    users = users,
                                    onUserClick = { author ->
                                        navigator.push(UserDetailPage(sourceId, author.id))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
