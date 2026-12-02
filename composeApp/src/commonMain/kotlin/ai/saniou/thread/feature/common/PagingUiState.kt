package ai.saniou.thread.feature.common

import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadUiError
import ai.saniou.coreui.patterns.ThreadUiState
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems

/**
 * Adapter between Paging 3 refresh state and the shared [ThreadUiState] machine.
 *
 * `ThreadPagingList` does not exist yet (W2/W4), so paging screens compose
 * `LazyPagingItems.loadState` with [ThreadUiState] by hand. Keeping the mapping in
 * one place means every auxiliary page makes the same decision: usable rows always
 * win over refresh chrome, and a blocking error is always retryable.
 *
 * The value type is [Unit] on purpose: the page already owns the row list and only
 * needs the state to choose between loading / empty / error / content.
 */
fun LazyPagingItems<*>.toThreadUiState(
    emptyReason: ThreadEmptyReason,
    fallbackErrorMessage: String,
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
): ThreadUiState<Unit> {
    val refresh = loadState.refresh
    return when {
        itemCount > 0 -> ThreadUiState.Content(Unit, refreshing = refresh is LoadState.Loading)
        refresh is LoadState.Loading -> ThreadUiState.Loading
        refresh is LoadState.Error -> ThreadUiState.Error(
            error = ThreadUiError(
                message = refresh.error.message?.takeIf(String::isNotBlank) ?: fallbackErrorMessage,
            ),
            onRetry = { retry() },
        )

        else -> ThreadUiState.Empty(
            reason = emptyReason,
            actionLabel = emptyActionLabel,
            onAction = onEmptyAction,
        )
    }
}
