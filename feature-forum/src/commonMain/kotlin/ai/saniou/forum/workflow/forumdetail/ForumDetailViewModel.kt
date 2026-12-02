package ai.saniou.forum.workflow.forumdetail

import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Effect
import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Event
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.channel.GetForumDetailUseCase
import ai.saniou.thread.domain.usecase.channel.GetForumRulesUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class ForumDetailViewModelParams(
    val sourceId: String,
    val channelId: String,
    val forumName: String = "",
)

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [ForumDetailStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class ForumDetailViewModel(
    sourceId: String,
    channelId: String,
    forumName: String,
    getForumDetail: GetForumDetailUseCase,
    getForumRules: GetForumRulesUseCase,
    sourceRepository: SourceRepository,
) : ScreenModel {

    private val holder = ForumDetailStateHolder(
        dependencies = ForumDetailDependencies(
            sourceId = sourceId,
            channelId = channelId,
            forumName = forumName,
            capabilities = ForumDetailCapabilities(
                supportsForumDetail = sourceRepository.getSource(sourceId)
                    ?.capabilities?.supportsForumDetail == true,
                supportsForumRules = sourceRepository.getSource(sourceId)
                    ?.capabilities?.supportsForumRules == true,
            ),
            getForumDetail = { source, channel -> getForumDetail(source, channel) },
            getForumRules = { source, channel -> getForumRules(source, channel) },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<ForumDetailUiState> = holder.state
    val effect: Flow<Effect> = holder.effect

    fun onEvent(event: Event) = holder.onEvent(event)
}
