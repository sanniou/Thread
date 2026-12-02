package ai.saniou.forum.workflow.trend

import ai.saniou.forum.workflow.trend.TrendContract.Effect
import ai.saniou.forum.workflow.trend.TrendContract.Event
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.repository.TrendRepository
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.post.SubmitNotInterestedUseCase
import androidx.paging.PagingData
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in [TrendStateHolder] so it can be
 * tested without Compose, Voyager or a Main dispatcher.
 */
class TrendViewModel(
    initialSourceId: String,
    trendRepository: TrendRepository,
    submitNotInterestedUseCase: SubmitNotInterestedUseCase,
    observeContentBlocks: ObserveContentBlocksUseCase,
) : ScreenModel {

    private val holder = TrendStateHolder(
        dependencies = TrendDependencies(
            initialSourceId = initialSourceId,
            repository = trendRepository,
            submitNotInterested = { sourceId, topicId, channelId ->
                submitNotInterestedUseCase(
                    sourceId = sourceId,
                    topicId = topicId,
                    channelId = channelId,
                )
            },
            observeContentBlocks = { observeContentBlocks() },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<TrendUiState> = holder.state
    val effect: Flow<Effect> = holder.effect
    val trendPagingFlow: Flow<PagingData<TrendItem>> = holder.trendPagingFlow

    fun onEvent(event: Event) = holder.onEvent(event)
}
