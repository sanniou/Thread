package ai.saniou.forum.workflow.forumdetail

import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadUiError
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumRuleDetail

/**
 * The single immutable UI state of the read-only forum profile (吧资料).
 *
 * @property isSupported whether the source exposes forum detail at all
 * @property supportsRules whether the source exposes forum rules
 */
data class ForumDetailUiState(
    val channelId: String = "",
    val forumName: String = "",
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val detail: ForumDetail? = null,
    val isSupported: Boolean = true,
    val rules: ForumRuleDetail? = null,
    val isLoadingRules: Boolean = false,
    val showRules: Boolean = false,
    val supportsRules: Boolean = false,
)

/**
 * Pure state mapping for the read-only forum profile; see [TopicHubContract]-style
 * gating: unsupported sources show「no source」instead of an error.
 */
internal fun ForumDetailUiState.toThreadUiState(
    onRetry: () -> Unit,
): ThreadUiState<ForumDetail> = when {
    !isSupported -> ThreadUiState.Empty(ThreadEmptyReason.NoSource)
    errorMessage != null && detail == null -> ThreadUiState.Error(
        error = ThreadUiError(message = errorMessage.orEmpty()),
        onRetry = onRetry,
    )

    isLoading && detail == null -> ThreadUiState.Loading
    detail == null -> ThreadUiState.Empty(ThreadEmptyReason.NoData)
    else -> ThreadUiState.Content(detail)
}
