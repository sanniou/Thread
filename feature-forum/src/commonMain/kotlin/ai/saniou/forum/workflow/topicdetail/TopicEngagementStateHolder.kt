package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.service.ImageUrlResolver
import ai.saniou.thread.domain.usecase.bookmark.AddBookmarkUseCase
import ai.saniou.thread.domain.usecase.subscription.GetActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.IsSubscribedUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.time.Instant

/**
 * Subscription, bookmark and clipboard collaborators. The image resolver is only needed to
 * address a bookmarked image by its original URL, matching the existing bookmark ids.
 */
data class TopicEngagementDependencies(
    val sourceId: String,
    val topicId: String,
    val toggleSubscription: ToggleSubscriptionUseCase,
    val addBookmark: AddBookmarkUseCase,
    val getActiveSubscriptionKey: GetActiveSubscriptionKeyUseCase,
    val isSubscribed: IsSubscribedUseCase,
    val imageUrlResolver: ImageUrlResolver,
    /** Epoch-millis clock for bookmark timestamps; injected by the composition root. */
    val now: () -> Long,
)

/**
 * Owns subscription observation/toggling, the three bookmark entry points and copy/share
 * effects. All async results are applied through the shared reducer.
 */
class TopicEngagementStateHolder(
    private val dependencies: TopicEngagementDependencies,
    private val store: TopicDetailStore,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<TopicDetailUiState> = store.state

    init {
        observeSubscriptionStatus()
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.ToggleSubscription -> toggleSubscription()
            Event.CopyLink -> copyLink()
            is Event.CopyContent -> copyContent(event.content)
            Event.BookmarkTopic -> bookmarkTopic()
            is Event.BookmarkReply -> bookmarkReply(event.reply)
            is Event.BookmarkImage -> bookmarkImage(event.image)
            else -> Unit
        }
    }

    private fun observeSubscriptionStatus() {
        scope.launch {
            val subscriptionKey = dependencies.getActiveSubscriptionKey() ?: return@launch
            dependencies.isSubscribed(subscriptionKey, dependencies.topicId).collect { subscribed ->
                store.dispatch(TopicDetailAction.SubscriptionChanged(subscribed))
            }
        }
    }

    private fun toggleSubscription() {
        if (state.value.isTogglingSubscription) return
        val metadata = (state.value.topicWrapper as? UiStateWrapper.Success)?.value ?: return

        store.dispatch(TopicDetailAction.SubscriptionToggling(true))
        val currentSubscribed = state.value.isSubscribed
        scope.launch {
            val subscriptionKey = dependencies.getActiveSubscriptionKey()
            if (subscriptionKey == null) {
                store.emit(
                    TopicDetailEffect.ShowMessage(TopicDetailMessage.SubscriptionKeyMissing),
                )
                store.dispatch(TopicDetailAction.SubscriptionToggling(false))
                return@launch
            }
            dependencies.toggleSubscription(
                subscriptionKey,
                metadata.id,
                currentSubscribed,
            )
                .onSuccess { resultMessage ->
                    // The subscribed flag itself is refreshed by the database flow.
                    store.dispatch(TopicDetailAction.SubscriptionToggling(false))
                    store.emit(
                        TopicDetailEffect.ShowMessage(
                            TopicDetailMessage.SubscriptionToggled(resultMessage),
                        ),
                    )
                }
                .onFailure { error ->
                    store.dispatch(TopicDetailAction.SubscriptionToggling(false))
                    store.emit(
                        TopicDetailEffect.ShowMessage(
                            TopicDetailMessage.SubscriptionToggleFailed(error.message),
                        ),
                    )
                }
        }
    }

    private fun copyLink() {
        scope.launch {
            val url = (state.value.topicWrapper as? UiStateWrapper.Success)?.value
                ?.sourceUrl.orEmpty()
            if (url.isBlank()) {
                store.emit(
                    TopicDetailEffect.ShowMessage(TopicDetailMessage.CopyLinkUnavailable),
                )
                return@launch
            }
            store.emit(TopicDetailEffect.CopyToClipboard(url))
            store.emit(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.CopyLinkSucceeded),
            )
        }
    }

    private fun copyContent(content: String) {
        scope.launch {
            store.emit(TopicDetailEffect.CopyToClipboard(content))
            store.emit(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.CopyContentSucceeded),
            )
        }
    }

    private fun bookmarkTopic() {
        scope.launch {
            val metadata = (state.value.topicWrapper as? UiStateWrapper.Success)?.value
            if (metadata == null) {
                store.emit(
                    TopicDetailEffect.ShowMessage(TopicDetailMessage.BookmarkTopicUnavailable),
                )
                return@launch
            }

            dependencies.addBookmark(
                Bookmark.Quote(
                    id = "${dependencies.sourceId}.Topic.${metadata.id}",
                    createdAt = Instant.fromEpochMilliseconds(dependencies.now()),
                    tags = metadata.tags,
                    // Metadata has no body; the title is the bookmark preview.
                    content = metadata.title ?: "",
                    sourceId = metadata.id,
                    sourceType = "${dependencies.sourceId}.Topic",
                ),
            )
            store.emit(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.BookmarkTopicSucceeded),
            )
        }
    }

    private fun bookmarkReply(reply: Comment) {
        scope.launch {
            dependencies.addBookmark(
                Bookmark.Quote(
                    id = "${dependencies.sourceId}.Comment.${reply.id}",
                    createdAt = Instant.fromEpochMilliseconds(dependencies.now()),
                    tags = emptyList(),
                    content = reply.content,
                    sourceId = reply.id,
                    sourceType = "${dependencies.sourceId}.Comment",
                ),
            )
            store.emit(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.BookmarkReplySucceeded),
            )
        }
    }

    private fun bookmarkImage(image: Image) {
        scope.launch {
            val fullUrl = dependencies.imageUrlResolver.resolveOriginal(image)
            dependencies.addBookmark(
                Bookmark.Image(
                    id = "${dependencies.sourceId}.Image.${fullUrl.hashCode()}",
                    createdAt = Instant.fromEpochMilliseconds(dependencies.now()),
                    tags = emptyList(),
                    url = fullUrl,
                    width = null,
                    height = null,
                ),
            )
            store.emit(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.BookmarkImageSucceeded),
            )
        }
    }
}