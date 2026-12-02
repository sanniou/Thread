package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.toAppError
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Owns channel metadata and the paged topic feed. The pager is rebuilt when the page changes
 * and every page is filtered with the current content-block rules.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TopicMetadataStateHolder(
    private val dependencies: TopicMetadataDependencies,
    private val store: TopicStateStore,
    private val scope: CoroutineScope,
) {
    private val contentBlocks = MutableStateFlow<List<ContentBlock>>(emptyList())

    private val topics: Flow<PagingData<Topic>> = store.state
        .map { it.page }
        .distinctUntilChanged()
        .flatMapLatest { page -> dependencies.feed.topics(page) }
        .combine(contentBlocks) { paging, blocks ->
            if (blocks.isEmpty()) {
                paging
            } else {
                paging.filter { topic ->
                    !ContentBlockMatcher.shouldBlockContent(
                        text = listOfNotNull(
                            topic.title,
                            topic.content,
                            topic.summary,
                            topic.channelName,
                        ).joinToString("\n"),
                        userId = topic.author.id,
                        userName = topic.author.name,
                        rules = blocks,
                    )
                }
            }
        }
        .cachedIn(scope)

    init {
        // One stable flow installed into the single state field; page edits swap the pager
        // inside it, so the list keeps one LazyPagingItems instance.
        store.dispatch(TopicAction.TopicsReplaced(topics))
        scope.launch {
            dependencies.channelName().collect { name ->
                store.dispatch(TopicAction.ChannelNameLoaded(name.orEmpty()))
            }
        }
        scope.launch {
            dependencies.channelDetail()
                .catch { error -> store.dispatch(TopicAction.ChannelDetailFailed(error.toAppError())) }
                .collect { channel ->
                    if (channel == null) {
                        store.dispatch(
                            TopicAction.ChannelDetailFailed(
                                AppError(message = dependencies.text.missingChannelDetail()),
                            ),
                        )
                    } else {
                        store.dispatch(TopicAction.ChannelDetailLoaded(channel))
                    }
                }
        }
        scope.launch {
            dependencies.feed.contentBlocks().collect { blocks ->
                contentBlocks.value = blocks
            }
        }
    }

    fun jumpToPage(page: Int) {
        store.dispatch(TopicAction.PageRequested(page))
    }

    fun toggleInfoDialog(show: Boolean) {
        store.dispatch(TopicAction.InfoDialogToggled(show))
    }

    fun scrollToTop() {
        store.sendEffect(TopicContract.Effect.ScrollToTop)
    }
}