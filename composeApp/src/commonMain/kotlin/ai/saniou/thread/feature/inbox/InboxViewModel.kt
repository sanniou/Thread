package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.feature.inbox.InboxContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.error_action_failed
import thread.composeapp.generated.resources.s_383bf53efb
import thread.composeapp.generated.resources.s_e31cb76a01
import thread.composeapp.generated.resources.s_fb8a49be23

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [InboxStateHolder] so it can be
 * tested without Compose, Voyager or a Main dispatcher.
 */
class InboxViewModel(
    repository: InboxRepository,
    linkRepository: ContentLinkRepository,
) : ScreenModel {

    private val holder = InboxStateHolder(
        dependencies = InboxDependencies(
            repository = repository,
            links = linkRepository,
            texts = InboxTextResolver { text ->
                when (text) {
                    InboxText.AllMarkedRead -> getString(Res.string.s_fb8a49be23)
                    is InboxText.SourceMuted -> getString(Res.string.s_383bf53efb, text.sourceId)
                    is InboxText.SourceUnmuted -> getString(Res.string.s_e31cb76a01, text.sourceId)
                    InboxText.ActionFailed -> getString(Res.string.error_action_failed)
                }
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<InboxUiState> = holder.state

    val effects: Flow<InboxEffect> = holder.effects

    fun onEvent(event: Event) = holder.onEvent(event)
}
