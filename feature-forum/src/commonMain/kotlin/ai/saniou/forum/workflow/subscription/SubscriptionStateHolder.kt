package ai.saniou.forum.workflow.subscription

import ai.saniou.coreui.state.toAppError
import ai.saniou.forum.workflow.subscription.SubscriptionContract.Event
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holder-facing one-shot results. They carry logical payloads (never resolved strings) so the
 * holder stays free of Compose resources; the ViewModel maps them to
 * [SubscriptionContract.Effect] at the boundary.
 */
internal sealed interface SubscriptionEffect {
    data class UnsubscribeResult(
        val isSuccess: Boolean,
        val detail: String?,
    ) : SubscriptionEffect

    data class PushResult(
        val isSuccess: Boolean,
        val detail: String?,
    ) : SubscriptionEffect
}

/**
 * The narrow dependency set of the subscription screen. Every collaborator is the exact call
 * this screen makes; the missing-key message is a boundary port resolved by the ViewModel.
 */
data class SubscriptionDependencies(
    val getSubscriptionFeed: (subscriptionKey: String) -> Flow<PagingData<Topic>>,
    val toggleSubscription: suspend (
        subscriptionKey: String,
        threadId: String,
        isSubscribed: Boolean,
    ) -> Result<String>,
    val syncLocalSubscriptions: suspend (subscriptionKey: String) -> Unit,
    val observeActiveSubscriptionKey: () -> Flow<String?>,
    val saveSubscriptionKey: suspend (key: String) -> Unit,
    val generateRandomSubscriptionId: () -> String,
    val missingSubscriptionIdMessage: suspend () -> String,
)

/**
 * Owns subscription loading, cloud/local push, id management and unsubscribe results.
 * Plain Kotlin: no DI, Compose, Voyager or hard-coded dispatcher.
 */
class SubscriptionStateHolder(
    private val dependencies: SubscriptionDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SubscriptionUiState())
    val state: StateFlow<SubscriptionUiState> = _state.asStateFlow()

    private val effectChannel = Channel<SubscriptionEffect>(Channel.BUFFERED)
    internal val effects: Flow<SubscriptionEffect> = effectChannel.receiveAsFlow()

    init {
        scope.launch {
            dependencies.observeActiveSubscriptionKey()
                .distinctUntilChanged()
                .collect { key ->
                    if (key == null) {
                        val message = dependencies.missingSubscriptionIdMessage()
                        dispatch(
                            SubscriptionAction.KeyMissing(
                                IllegalStateException(message).toAppError(),
                            ),
                        )
                    } else {
                        loadFeeds(key)
                    }
                }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.OnUnsubscribe -> unsubscribe(event.threadId)
            is Event.OnSetSubscriptionId -> setSubscriptionId(event.id)
            Event.OnGenerateRandomSubscriptionId ->
                setSubscriptionId(dependencies.generateRandomSubscriptionId())

            Event.OnShowSubscriptionIdDialog -> dispatch(SubscriptionAction.IdDialogShown)
            Event.OnHideSubscriptionIdDialog -> dispatch(SubscriptionAction.IdDialogHidden)
            Event.OnPull -> pull()
            Event.OnPush -> push()
        }
    }

    private fun loadFeeds(id: String) {
        dispatch(SubscriptionAction.LoadStarted(id))
        scope.launch {
            try {
                val feeds = dependencies.getSubscriptionFeed(id)
                dispatch(SubscriptionAction.Loaded(feeds))
            } catch (error: Exception) {
                dispatch(
                    SubscriptionAction.LoadFailed(
                        error.toAppError { loadFeeds(id) },
                    ),
                )
            }
        }
    }

    private fun pull() {
        val id = state.value.subscriptionId ?: return
        loadFeeds(id)
    }

    private fun push() {
        val id = state.value.subscriptionId ?: return
        scope.launch {
            try {
                dependencies.syncLocalSubscriptions(id)
                effectChannel.send(SubscriptionEffect.PushResult(true, null))
                loadFeeds(id)
            } catch (error: Exception) {
                effectChannel.send(SubscriptionEffect.PushResult(false, error.message))
            }
        }
    }

    private fun setSubscriptionId(id: String) {
        scope.launch {
            dependencies.saveSubscriptionKey(id)
            dispatch(SubscriptionAction.IdDialogHidden)
            loadFeeds(id)
        }
    }

    private fun unsubscribe(threadId: String) {
        val id = state.value.subscriptionId ?: return
        scope.launch {
            dependencies.toggleSubscription(id, threadId, true)
                .onSuccess { message ->
                    effectChannel.send(SubscriptionEffect.UnsubscribeResult(true, message))
                }
                .onFailure { error ->
                    effectChannel.send(
                        SubscriptionEffect.UnsubscribeResult(false, error.message),
                    )
                }
        }
    }

    private fun dispatch(action: SubscriptionAction) {
        _state.update { SubscriptionReducer.reduce(it, action) }
    }
}
