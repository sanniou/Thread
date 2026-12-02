package ai.saniou.forum.workflow.topicdetail

import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.usecase.post.DownvoteTopicUseCase
import ai.saniou.thread.domain.usecase.post.UpvoteTopicUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Vote collaborators. [onTopicChanged] refreshes the metadata after a successful vote; the
 * refresh is owned by the metadata holder, so this holder only asks for it.
 */
data class TopicReactionDependencies(
    val sourceId: String,
    val topicId: String,
    val upvoteTopic: UpvoteTopicUseCase,
    val downvoteTopic: DownvoteTopicUseCase,
    val onTopicChanged: () -> Unit,
)

/**
 * Owns upvote/downvote gating and their result effects. The reacting flag is set
 * synchronously so a second tap cannot start a concurrent vote.
 */
class TopicReactionStateHolder(
    private val dependencies: TopicReactionDependencies,
    private val store: TopicDetailStore,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<TopicDetailUiState> = store.state

    fun onEvent(event: Event) {
        when (event) {
            Event.UpvoteTopic -> react(isUpvote = true)
            Event.DownvoteTopic -> react(isUpvote = false)
            else -> Unit
        }
    }

    private fun react(isUpvote: Boolean) {
        if (state.value.isReacting) return
        store.dispatch(TopicDetailAction.Reacting(true))
        scope.launch {
            val result = if (isUpvote) {
                dependencies.upvoteTopic(dependencies.sourceId, dependencies.topicId)
            } else {
                dependencies.downvoteTopic(dependencies.sourceId, dependencies.topicId)
            }
            result
                .onSuccess {
                    store.emit(
                        TopicDetailEffect.ShowMessage(
                            if (isUpvote) {
                                TopicDetailMessage.UpvoteSucceeded
                            } else {
                                TopicDetailMessage.DownvoteSucceeded
                            },
                        ),
                    )
                    dependencies.onTopicChanged()
                }
                .onFailure { error ->
                    store.emit(
                        TopicDetailEffect.ShowMessage(
                            if (isUpvote) {
                                TopicDetailMessage.UpvoteFailed(error.message)
                            } else {
                                TopicDetailMessage.DownvoteFailed(error.message)
                            },
                        ),
                    )
                }
            store.dispatch(TopicDetailAction.Reacting(false))
        }
    }
}