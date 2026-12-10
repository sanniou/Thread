package ai.saniou.thread.feature.thread

/**
 * Reducer of the NMB cloud subscription (订阅).
 *
 * Kept in its own file so [ThreadReducer] stays about the reading flow. The toggle is
 * optimistic only after the membership is known; writing before the first read would guess.
 */
internal object ThreadSubscriptionReducer {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction? = when (event) {
        is ThreadEvent.SubscriptionLoaded ->
            state.copy(subscribed = event.subscribed).reduction()

        ThreadEvent.ToggleSubscription -> {
            val current = state.subscribed ?: return null
            val topicId = state.header?.topicId ?: return null
            state.copy(subscribed = !current).reduction(
                ThreadEffect.SetSubscription(topicId, subscribed = !current),
            )
        }

        is ThreadEvent.SubscriptionSettled ->
            state.copy(subscribed = event.subscribed).reduction(
                ThreadEffect.Notify(if (event.subscribed) "已订阅该主题" else "已取消订阅"),
            )

        is ThreadEvent.SubscriptionFailed -> {
            val message = event.message ?: "订阅操作失败"
            // Roll back to the last known value: a failed write must not leave the menu
            // claiming the opposite of what the server kept.
            state.copy(
                subscribed = state.subscribed?.let { !it },
                bannerMessage = message,
            ).reduction(ThreadEffect.Notify(message))
        }

        else -> null
    }
}
