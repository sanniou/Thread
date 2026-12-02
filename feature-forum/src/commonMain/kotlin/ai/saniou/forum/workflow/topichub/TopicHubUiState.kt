package ai.saniou.forum.workflow.topichub

import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadUiError
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.thread.domain.model.forum.TopicHub

/**
 * The single immutable UI state of the topic aggregation hub.
 *
 * @property isSupported false when the source has no topic-hub connector at all
 */
data class TopicHubUiState(
    val topicId: String = "",
    val topicName: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hub: TopicHub? = null,
    val isSupported: Boolean = true,
)

/**
 * Pure state mapping for the topic hub, kept out of the Compose file so it can be
 * covered by tests: unsupported → empty(no source), failed first load → error with
 * retry, loading → skeleton, otherwise content.
 */
internal fun TopicHubUiState.toThreadUiState(onRetry: () -> Unit): ThreadUiState<TopicHub> =
    when {
        !isSupported -> ThreadUiState.Empty(ThreadEmptyReason.NoSource)
        errorMessage != null && hub == null -> ThreadUiState.Error(
            error = ThreadUiError(message = errorMessage.orEmpty()),
            onRetry = onRetry,
        )

        isLoading && hub == null -> ThreadUiState.Loading
        hub == null -> ThreadUiState.Empty(ThreadEmptyReason.NoData)
        else -> ThreadUiState.Content(hub)
    }
