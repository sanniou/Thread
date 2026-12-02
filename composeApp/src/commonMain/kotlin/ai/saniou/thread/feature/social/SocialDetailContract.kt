package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** The single immutable UI state of the social detail screen. */
data class SocialDetailUiState(
    val isLoading: Boolean = true,
    val post: SocialPost? = null,
    val error: String? = null,
    val message: String? = null,
    /** Related content rebuilt from the content graph; consumed as a paging source. */
    val related: Flow<PagingData<RelatedContent>> = emptyFlow(),
)

interface SocialDetailContract {
    sealed interface Event {
        data object Retry : Event
        data object MessageShown : Event
        data class Interact(val interaction: SocialInteraction, val enabled: Boolean) : Event
    }
}
