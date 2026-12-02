package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.usecase.history.GetHistoryUseCase
import ai.saniou.thread.feature.history.HistoryContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_17e83cc25e
import thread.composeapp.generated.resources.s_59c4fcb09e

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [HistoryStateHolder] so it can be
 * tested without Compose, Voyager or a Main dispatcher.
 */
class HistoryViewModel(
    getHistoryUseCase: GetHistoryUseCase,
) : ScreenModel {

    private val holder = HistoryStateHolder(
        dependencies = HistoryDependencies(
            getHistory = { typeFilter -> getHistoryUseCase(typeFilter) },
            texts = HistoryTextResolver { text ->
                when (text) {
                    HistoryText.Today -> getString(Res.string.s_17e83cc25e)
                    HistoryText.Yesterday -> getString(Res.string.s_59c4fcb09e)
                }
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<HistoryUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)

    /** Kept for source compatibility with the previous public API. */
    fun onFilterChanged(type: String?) = holder.onEvent(Event.FilterChanged(type))
}
