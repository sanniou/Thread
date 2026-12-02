package ai.saniou.forum.workflow.topic

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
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
import kotlinx.coroutines.flow.Flow

/** Route values fixed for the lifetime of the Topic screen. */
data class TopicRoute(
    val sourceId: String,
    val channelId: String,
    val channelCategoryId: String,
)

/** The paged topic feed plus the content-block rules that filter it. */
interface TopicFeedSource {
    fun topics(page: Int): Flow<PagingData<Topic>>
    fun contentBlocks(): Flow<List<ContentBlock>>
}

/** Narrow dependency set of the metadata/feed holder. */
data class TopicMetadataDependencies(
    val channelName: () -> Flow<String?>,
    val channelDetail: () -> Flow<Channel?>,
    val feed: TopicFeedSource,
    val text: TopicText,
)

/** Narrow dependency set of the actions holder. */
data class TopicActionDependencies(
    val route: TopicRoute,
    val signChannel: suspend (Channel) -> String,
    val forumRules: suspend () -> ForumRuleDetail,
    val setFallbackMode: suspend () -> Unit,
    val text: TopicText,
)

/** The complete narrow dependency set of the Topic screen, built by the composition root. */
data class TopicDependencies(
    val capabilities: SourceCapabilities,
    val metadata: TopicMetadataDependencies,
    val actions: TopicActionDependencies,
)

/**
 * Adapts the existing concrete use cases to the narrow Topic ports. Keeps the ViewModel's
 * DI-facing constructor unchanged while giving holders only what they call.
 */
fun topicDependencies(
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
): TopicDependencies {
    val route = TopicRoute(
        sourceId = sourceId,
        channelId = channelId,
        channelCategoryId = channelCategoryId,
    )
    val isTimeline = channelCategoryId == "-1"
    return TopicDependencies(
        capabilities = sourceRepository.getSource(sourceId)?.capabilities
            ?: SourceCapabilities.Default,
        metadata = TopicMetadataDependencies(
            channelName = { getChannelNameUseCase(sourceId, channelId) },
            channelDetail = { getChannelDetailUseCase(sourceId, channelId) },
            feed = object : TopicFeedSource {
                override fun topics(page: Int): Flow<PagingData<Topic>> =
                    getChannelTopicsPagingUseCase(
                        sourceId = sourceId,
                        channelId = channelId,
                        isTimeline = isTimeline,
                        initialPage = page,
                    )

                override fun contentBlocks(): Flow<List<ContentBlock>> = observeContentBlocks()
            },
            text = DefaultTopicText,
        ),
        actions = TopicActionDependencies(
            route = route,
            signChannel = { channel -> signChannelUseCase(sourceId, channel) },
            forumRules = { getForumRulesUseCase(sourceId, channelId) },
            setFallbackMode = { setChannelFallbackModeUseCase(sourceId, channelId, true) },
            text = DefaultTopicText,
        ),
    )
}