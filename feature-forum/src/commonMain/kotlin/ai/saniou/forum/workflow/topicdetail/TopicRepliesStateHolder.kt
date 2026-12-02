package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.state.toAppError
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.thread.GetSubCommentsUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicCommentsPagerUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastReadCommentIdUseCase
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Reply-list collaborators: paging, sub-comments and the reading anchor. Only what this
 * concern calls, nothing from the composition root.
 */
data class TopicRepliesDependencies(
    val sourceId: String,
    val topicId: String,
    val getTopicCommentsPager: GetTopicCommentsPagerUseCase,
    val getSubComments: GetSubCommentsUseCase,
    val observeContentBlocks: ObserveContentBlocksUseCase,
    val updateLastReadCommentId: UpdateTopicLastReadCommentIdUseCase,
)

/**
 * Owns the reply pager, po/reverse/page request state, the sub-comment sheet and the
 * last-read anchor write. Plain Kotlin: no DI, Compose, Voyager or hard-coded dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TopicRepliesStateHolder(
    private val dependencies: TopicRepliesDependencies,
    private val store: TopicDetailStore,
    private val scope: CoroutineScope,
) {
    private data class LoadRequest(
        val topicId: String,
        val isPoOnly: Boolean = false,
        val isReverse: Boolean = false,
        val page: Int = 1,
    )

    val state: StateFlow<TopicDetailUiState> = store.state

    private val loadRequest = MutableStateFlow(LoadRequest(topicId = dependencies.topicId))
    private val contentBlocks = MutableStateFlow<List<ContentBlock>>(emptyList())

    /** Incremented whenever the sheet switches comment so stale responses can be dropped. */
    private var subCommentsRequestId = 0L

    init {
        val pager = loadRequest
            .flatMapLatest { request ->
                dependencies.getTopicCommentsPager(
                    sourceId = dependencies.sourceId,
                    topicId = request.topicId,
                    isPoOnly = request.isPoOnly,
                    isReverse = request.isReverse,
                    startPage = request.page,
                )
            }
            .combine(contentBlocks) { paging, blocks ->
                if (blocks.isEmpty()) {
                    paging
                } else {
                    paging.filter { comment ->
                        !ContentBlockMatcher.shouldBlockContent(
                            text = listOfNotNull(comment.title, comment.content).joinToString("\n"),
                            userId = comment.author.id,
                            userName = comment.author.name,
                            rules = blocks,
                        )
                    }
                }
            }
            .cachedIn(scope)
        store.dispatch(TopicDetailAction.RepliesPagerChanged(pager))

        scope.launch {
            dependencies.observeContentBlocks().collectLatest { contentBlocks.value = it }
        }
        scope.launch {
            loadRequest.collect { request ->
                store.dispatch(
                    TopicDetailAction.LoadRequestChanged(
                        isPoOnly = request.isPoOnly,
                        isReverse = request.isReverse,
                        currentPage = request.page,
                    ),
                )
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.Refresh -> loadRequest.update { it.copy(page = 1) }
            Event.TogglePoOnlyMode -> loadRequest.update {
                it.copy(isPoOnly = !it.isPoOnly, page = 1)
            }

            Event.ToggleReverseOrder -> loadRequest.update {
                it.copy(isReverse = !it.isReverse, page = 1)
            }

            is Event.JumpToPage -> jumpToPage(event.page)
            Event.LoadMoreSubComments -> loadMoreSubComments()
            is Event.ShowSubComments -> showSubComments(event.commentId)
            Event.HideSubComments -> store.dispatch(TopicDetailAction.SubCommentsDismissed)
            Event.RetrySubCommentsLoad ->
                state.value.activeCommentId?.let(::showSubComments)

            is Event.UpdateLastReadReplyId -> updateLastReadReplyId(event.id)
            else -> Unit
        }
    }

    private fun jumpToPage(page: Int) {
        if (page < 1) return
        loadRequest.update { it.copy(page = page) }
    }

    private fun showSubComments(commentId: String) {
        val requestId = ++subCommentsRequestId
        store.dispatch(TopicDetailAction.SubCommentsOpened(commentId))
        scope.launch {
            dependencies.getSubComments(
                dependencies.sourceId,
                dependencies.topicId,
                commentId,
                page = 1,
            )
                .onSuccess { comments ->
                    if (!isCurrentSubCommentsRequest(requestId, commentId)) return@onSuccess
                    store.dispatch(
                        TopicDetailAction.SubCommentsLoaded(
                            comments = filterBlockedComments(comments),
                            // The source returns a full page when another one may exist.
                            hasMore = comments.size >= SUB_COMMENT_PAGE_SIZE,
                        ),
                    )
                }
                .onFailure { error ->
                    if (!isCurrentSubCommentsRequest(requestId, commentId)) return@onFailure
                    store.dispatch(
                        TopicDetailAction.SubCommentsLoadFailed(
                            error.toAppError { showSubComments(commentId) },
                        ),
                    )
                }
        }
    }

    private fun loadMoreSubComments() {
        val commentId = state.value.activeCommentId ?: return
        if (state.value.isLoadingMoreSubComments || !state.value.subCommentsHasMore) return
        val current = (state.value.subCommentsWrapper as? UiStateWrapper.Success)?.value.orEmpty()
        val nextPage = state.value.subCommentsPage + 1
        val requestId = subCommentsRequestId
        store.dispatch(TopicDetailAction.SubCommentsAppendStarted)
        scope.launch {
            dependencies.getSubComments(
                dependencies.sourceId,
                dependencies.topicId,
                commentId,
                nextPage,
            )
                .onSuccess { more ->
                    if (!isCurrentSubCommentsRequest(requestId, commentId)) return@onSuccess
                    store.dispatch(
                        TopicDetailAction.SubCommentsAppended(
                            comments = current + filterBlockedComments(more),
                            page = nextPage,
                            hasMore = more.size >= SUB_COMMENT_PAGE_SIZE,
                        ),
                    )
                }
                .onFailure { error ->
                    if (requestId != subCommentsRequestId) return@onFailure
                    store.dispatch(TopicDetailAction.SubCommentsAppendFailed)
                    store.emit(
                        TopicDetailEffect.ShowMessage(
                            TopicDetailMessage.LoadMoreSubCommentsFailed(error.message),
                        ),
                    )
                }
        }
    }

    private fun updateLastReadReplyId(replyId: String) {
        // The source expects a numeric topic id; non-numeric ids keep the old no-op behavior.
        val topicId = dependencies.topicId.toLongOrNull() ?: return
        scope.launch {
            dependencies.updateLastReadCommentId(
                dependencies.sourceId,
                topicId.toString(),
                replyId,
            )
        }
    }

    private fun isCurrentSubCommentsRequest(requestId: Long, commentId: String): Boolean =
        requestId == subCommentsRequestId && state.value.activeCommentId == commentId

    private fun filterBlockedComments(comments: List<Comment>): List<Comment> {
        val blocks = contentBlocks.value
        if (blocks.isEmpty()) return comments
        return comments.filter { comment ->
            !ContentBlockMatcher.shouldBlockContent(
                text = listOfNotNull(comment.title, comment.content).joinToString("\n"),
                userId = comment.author.id,
                userName = comment.author.name,
                rules = blocks,
            )
        }
    }

    companion object {
        /** A full sub-comment page means another page may exist. */
        const val SUB_COMMENT_PAGE_SIZE = 10
    }
}