package ai.saniou.forum.workflow.init

import ai.saniou.forum.workflow.init.SourceInitContract.Event
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.repository.saveValue
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in [SourceInitStateHolder]; this
 * class only adapts repositories and computes the display name.
 */
class SourceInitViewModel(
    sourceId: String,
    sourceRepository: SourceRepository,
    settingsRepository: SettingsRepository,
    subscriptionRepository: SubscriptionRepository,
) : ScreenModel {

    private val holder = SourceInitStateHolder(
        dependencies = SourceInitDependencies(
            sourceName = sourceRepository.getSource(sourceId)?.name ?: sourceId,
            getActiveSubscriptionKey = { subscriptionRepository.getActiveSubscriptionKey() },
            addSubscriptionKey = { key -> subscriptionRepository.addSubscriptionKey(key) },
            generateRandomSubscriptionId = {
                subscriptionRepository.generateRandomSubscriptionId()
            },
            markInitialized = { settingsRepository.saveValue("${sourceId}_initialized", true) },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<SourceInitUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)
}
