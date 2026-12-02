package ai.saniou.forum.workflow.subscription

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the subscription screen, including async completions. */
sealed interface SubscriptionAction {
    data class LoadStarted(val subscriptionId: String) : SubscriptionAction
    data class Loaded(val feeds: Flow<PagingData<Topic>>) : SubscriptionAction
    data class LoadFailed(val error: AppError) : SubscriptionAction
    data class KeyMissing(val error: AppError) : SubscriptionAction
    data object IdDialogShown : SubscriptionAction
    data object IdDialogHidden : SubscriptionAction
}

/**
 * Pure, synchronous transitions for the subscription screen. Loading keeps the previous
 * pager and error until a result arrives, matching the previous ViewModel.
 */
object SubscriptionReducer {
    fun reduce(
        state: SubscriptionUiState,
        action: SubscriptionAction,
    ): SubscriptionUiState = when (action) {
        is SubscriptionAction.LoadStarted -> state.copy(
            subscriptionId = action.subscriptionId,
            isLoading = true,
        )

        is SubscriptionAction.Loaded -> state.copy(
            feeds = action.feeds,
            isLoading = false,
            error = null,
        )

        is SubscriptionAction.LoadFailed -> state.copy(
            isLoading = false,
            error = action.error,
        )

        is SubscriptionAction.KeyMissing -> state.copy(
            isLoading = false,
            isShowSubscriptionIdDialog = true,
            error = action.error,
        )

        SubscriptionAction.IdDialogShown -> state.copy(isShowSubscriptionIdDialog = true)
        SubscriptionAction.IdDialogHidden -> state.copy(isShowSubscriptionIdDialog = false)
    }
}
