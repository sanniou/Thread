package ai.saniou.forum.workflow.topicdetail

import ai.saniou.forum.workflow.image.ThreadImageProvider
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Effect
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.service.ImageUrlResolver
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.bookmark.AddBookmarkUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.post.DownvoteTopicUseCase
import ai.saniou.thread.domain.usecase.post.PrepareReportUseCase
import ai.saniou.thread.domain.usecase.post.UpvoteTopicUseCase
import ai.saniou.thread.domain.usecase.subscription.GetActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.IsSubscribedUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import ai.saniou.thread.domain.usecase.thread.FetchTopicImagePageUseCase
import ai.saniou.thread.domain.usecase.thread.GetSubCommentsUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicCommentsPagerUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicImagesUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicMetadataUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastAccessTimeUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastReadCommentIdUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

data class TopicDetailViewModelParams(
    val sourceId: String,
    val topicId: String,
)

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in the five concern holders:
 * [TopicRepliesStateHolder] (paging/sub-comments), [TopicMetadataStateHolder]
 * (metadata/report/history), [TopicEngagementStateHolder] (subscription/bookmarks/clipboard),
 * [TopicReactionStateHolder] (votes) and [TopicRelatedStateHolder] (related paging, workspace
 * bookkeeping and the image provider), all sharing [TopicDetailStore].
 */
class TopicDetailViewModel(
    params: TopicDetailViewModelParams,
    getTopicMetadataUseCase: GetTopicMetadataUseCase,
    getTopicCommentsPagerUseCase: GetTopicCommentsPagerUseCase,
    getSubCommentsUseCase: GetSubCommentsUseCase,
    toggleSubscriptionUseCase: ToggleSubscriptionUseCase,
    addBookmarkUseCase: AddBookmarkUseCase,
    getActiveSubscriptionKeyUseCase: GetActiveSubscriptionKeyUseCase,
    isSubscribedUseCase: IsSubscribedUseCase,
    getChannelNameUseCase: GetChannelNameUseCase,
    updateTopicLastAccessTimeUseCase: UpdateTopicLastAccessTimeUseCase,
    updateTopicLastReadCommentIdUseCase: UpdateTopicLastReadCommentIdUseCase,
    imageUrlResolver: ImageUrlResolver,
    upvoteTopicUseCase: UpvoteTopicUseCase,
    downvoteTopicUseCase: DownvoteTopicUseCase,
    prepareReportUseCase: PrepareReportUseCase,
    sourceRepository: SourceRepository,
    observeContentBlocks: ObserveContentBlocksUseCase,
    contentGraphRepository: ContentGraphRepository,
    updateWorkspaceSessionUseCase: UpdateWorkspaceSessionUseCase,
    getTopicImagesUseCase: GetTopicImagesUseCase,
    fetchTopicImagePageUseCase: FetchTopicImagePageUseCase,
) : ScreenModel {

    private val sourceId = params.sourceId
    private val topicId = params.topicId

    private val store = TopicDetailStore(
        TopicDetailUiState(
            supportsReport = sourceRepository.getSource(sourceId)
                ?.capabilities?.supportsReport == true,
        ),
    )

    private val metadataHolder = TopicMetadataStateHolder(
        TopicMetadataDependencies(
            sourceId = sourceId,
            topicId = topicId,
            getTopicMetadata = getTopicMetadataUseCase,
            getChannelName = getChannelNameUseCase,
            updateLastAccessTime = updateTopicLastAccessTimeUseCase,
            prepareReport = prepareReportUseCase,
            supportsReport = store.state.value.supportsReport,
            now = { Clock.System.now().toEpochMilliseconds() },
        ),
        store = store,
        scope = screenModelScope,
    )

    private val engagementHolder = TopicEngagementStateHolder(
        TopicEngagementDependencies(
            sourceId = sourceId,
            topicId = topicId,
            toggleSubscription = toggleSubscriptionUseCase,
            addBookmark = addBookmarkUseCase,
            getActiveSubscriptionKey = getActiveSubscriptionKeyUseCase,
            isSubscribed = isSubscribedUseCase,
            imageUrlResolver = imageUrlResolver,
            now = { Clock.System.now().toEpochMilliseconds() },
        ),
        store = store,
        scope = screenModelScope,
    )

    private val repliesHolder = TopicRepliesStateHolder(
        TopicRepliesDependencies(
            sourceId = sourceId,
            topicId = topicId,
            getTopicCommentsPager = getTopicCommentsPagerUseCase,
            getSubComments = getSubCommentsUseCase,
            observeContentBlocks = observeContentBlocks,
            updateLastReadCommentId = updateTopicLastReadCommentIdUseCase,
        ),
        store = store,
        scope = screenModelScope,
    )

    private val reactionHolder = TopicReactionStateHolder(
        TopicReactionDependencies(
            sourceId = sourceId,
            topicId = topicId,
            upvoteTopic = upvoteTopicUseCase,
            downvoteTopic = downvoteTopicUseCase,
            onTopicChanged = metadataHolder::refresh,
        ),
        store = store,
        scope = screenModelScope,
    )

    private val relatedHolder = TopicRelatedStateHolder(
        TopicRelatedDependencies(
            sourceId = sourceId,
            topicId = topicId,
            contentGraph = contentGraphRepository,
            workspace = updateWorkspaceSessionUseCase,
            getTopicImages = getTopicImagesUseCase,
            fetchTopicImagePage = fetchTopicImagePageUseCase,
        ),
        store = store,
        scope = screenModelScope,
    )

    val state: StateFlow<TopicDetailUiState> = store.state

    val effect: Flow<Effect> = store.effects.map { it.toContractEffect() }

    /** Image provider for the preview route; built from current metadata and injected use cases. */
    fun imageProvider(): ThreadImageProvider = relatedHolder.imageProvider()

    fun onEvent(event: Event) {
        when (event) {
            // Refresh reloads the metadata and restarts the reply pager on page one.
            Event.Refresh -> {
                repliesHolder.onEvent(event)
                metadataHolder.onEvent(event)
            }

            is Event.JumpToPage,
            Event.TogglePoOnlyMode,
            Event.ToggleReverseOrder,
            Event.LoadMoreSubComments,
            is Event.ShowSubComments,
            Event.HideSubComments,
            Event.RetrySubCommentsLoad,
            is Event.UpdateLastReadReplyId,
            -> repliesHolder.onEvent(event)

            Event.RetryTopicLoad,
            is Event.ReportPost,
            is Event.SubmitReport,
            Event.DismissReport,
            -> metadataHolder.onEvent(event)

            Event.ToggleSubscription,
            Event.CopyLink,
            is Event.CopyContent,
            Event.BookmarkTopic,
            is Event.BookmarkReply,
            is Event.BookmarkImage,
            -> engagementHolder.onEvent(event)

            Event.UpvoteTopic,
            Event.DownvoteTopic,
            -> reactionHolder.onEvent(event)

            Event.Back -> relatedHolder.leave()
        }
    }
}