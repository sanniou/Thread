package ai.saniou.forum.workflow.subscription

/**
 * Subscription feed (关注) state and events.
 *
 * State model: [SubscriptionUiState]. Transitions: [SubscriptionReducer].
 */
interface SubscriptionContract {
    /** Compatibility alias: the screen state is [SubscriptionUiState]. */
    typealias State = SubscriptionUiState

    sealed interface Event {
        data class OnUnsubscribe(val threadId: String) : Event
        data class OnSetSubscriptionId(val id: String) : Event
        object OnShowSubscriptionIdDialog : Event
        object OnHideSubscriptionIdDialog : Event
        object OnGenerateRandomSubscriptionId : Event
        object OnPull : Event
        object OnPush : Event
    }

    sealed interface Effect {
        data class OnUnsubscribeResult(val isSuccess: Boolean, val message: String?) : Effect
        data class OnPushResult(val isSuccess: Boolean, val message: String?) : Effect
    }
}
