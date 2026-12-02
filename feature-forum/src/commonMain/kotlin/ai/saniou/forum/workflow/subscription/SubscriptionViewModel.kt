package ai.saniou.forum.workflow.subscription

import ai.saniou.forum.workflow.subscription.SubscriptionContract.Effect
import ai.saniou.forum.workflow.subscription.SubscriptionContract.Event
import ai.saniou.thread.domain.usecase.subscription.GenerateRandomSubscriptionIdUseCase
import ai.saniou.thread.domain.usecase.subscription.GetSubscriptionFeedUseCase
import ai.saniou.thread.domain.usecase.subscription.ObserveActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.SaveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.SyncLocalSubscriptionsUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_6ae7f0c15b
import thread.feature_forum.generated.resources.s_7a88fa73fc
import thread.feature_forum.generated.resources.s_90b3eb11f7
import thread.feature_forum.generated.resources.s_cdab65f5b9

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in [SubscriptionStateHolder]; this
 * class only adapts concrete use cases, applies the localized missing-key message and maps
 * logical holder effects to the screen contract.
 */
class SubscriptionViewModel(
    getSubscriptionFeedUseCase: GetSubscriptionFeedUseCase,
    toggleSubscriptionUseCase: ToggleSubscriptionUseCase,
    syncLocalSubscriptionsUseCase: SyncLocalSubscriptionsUseCase,
    observeActiveSubscriptionKeyUseCase: ObserveActiveSubscriptionKeyUseCase,
    saveSubscriptionKeyUseCase: SaveSubscriptionKeyUseCase,
    generateRandomSubscriptionIdUseCase: GenerateRandomSubscriptionIdUseCase,
) : ScreenModel {

    private val holder = SubscriptionStateHolder(
        dependencies = SubscriptionDependencies(
            getSubscriptionFeed = { key -> getSubscriptionFeedUseCase(key) },
            toggleSubscription = { key, threadId, isSubscribed ->
                toggleSubscriptionUseCase(key, threadId, isSubscribed)
            },
            syncLocalSubscriptions = { key -> syncLocalSubscriptionsUseCase(key) },
            observeActiveSubscriptionKey = { observeActiveSubscriptionKeyUseCase() },
            saveSubscriptionKey = { key -> saveSubscriptionKeyUseCase(key) },
            generateRandomSubscriptionId = { generateRandomSubscriptionIdUseCase() },
            missingSubscriptionIdMessage = {
                getString(Res.string.s_90b3eb11f7)
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<SubscriptionUiState> = holder.state
    val effect: Flow<Effect> = holder.effects.map { it.toContractEffect() }

    fun onEvent(event: Event) = holder.onEvent(event)
}

internal suspend fun SubscriptionEffect.toContractEffect(): Effect = when (this) {
    is SubscriptionEffect.UnsubscribeResult -> Effect.OnUnsubscribeResult(
        isSuccess = isSuccess,
        message = if (isSuccess) {
            detail.orEmpty()
        } else {
            getString(Res.string.s_cdab65f5b9, detail.orEmpty())
        },
    )

    is SubscriptionEffect.PushResult -> Effect.OnPushResult(
        isSuccess = isSuccess,
        message = if (isSuccess) {
            getString(Res.string.s_6ae7f0c15b)
        } else {
            getString(Res.string.s_7a88fa73fc, detail.orEmpty())
        },
    )
}
