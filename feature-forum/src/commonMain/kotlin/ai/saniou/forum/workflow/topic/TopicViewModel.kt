package ai.saniou.forum.workflow.topic

import ai.saniou.forum.workflow.topic.TopicContract.Effect
import ai.saniou.forum.workflow.topic.TopicContract.Event
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelDetailUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelTopicsPagingUseCase
import ai.saniou.thread.domain.usecase.channel.GetForumRulesUseCase
import ai.saniou.thread.domain.usecase.channel.SetChannelFallbackModeUseCase
import ai.saniou.thread.domain.usecase.channel.SignChannelUseCase
import androidx.paging.PagingData
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager adapter: keeps the DI-facing constructor and delegates everything to
 * [TopicStateHolder].
 */
class TopicViewModel(
    getChannelTopicsPagingUseCase: GetChannelTopicsPagingUseCase,
    setChannelFallbackModeUseCase: SetChannelFallbackModeUseCase,
    getChannelDetailUseCase: GetChannelDetailUseCase,
    getChannelNameUseCase: GetChannelNameUseCase,
    sourceRepository: SourceRepository,
    signChannelUseCase: SignChannelUseCase,
    getForumRulesUseCase: GetForumRulesUseCase,
    observeContentBlocks: ObserveContentBlocksUseCase,
    sourceId: String,
    channelId: String,
    channelCategoryId: String,
) : ScreenModel {

    private val holder = TopicStateHolder(
        dependencies = topicDependencies(
            getChannelTopicsPagingUseCase = getChannelTopicsPagingUseCase,
            setChannelFallbackModeUseCase = setChannelFallbackModeUseCase,
            getChannelDetailUseCase = getChannelDetailUseCase,
            getChannelNameUseCase = getChannelNameUseCase,
            sourceRepository = sourceRepository,
            signChannelUseCase = signChannelUseCase,
            getForumRulesUseCase = getForumRulesUseCase,
            observeContentBlocks = observeContentBlocks,
            sourceId = sourceId,
            channelId = channelId,
            channelCategoryId = channelCategoryId,
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<TopicUiState> = holder.state
    val effect: Flow<Effect> = holder.effects
    val topics: Flow<PagingData<Topic>> = holder.topics

    fun onEvent(event: Event) = holder.onEvent(event)
}