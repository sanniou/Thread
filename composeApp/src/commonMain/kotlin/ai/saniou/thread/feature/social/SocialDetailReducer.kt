package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.social.SocialPost
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the social detail screen, including async completions. */
sealed interface SocialDetailAction {
    data object LoadStarted : SocialDetailAction
    data class PostLoaded(val post: SocialPost) : SocialDetailAction
    data class LoadFailed(val message: String) : SocialDetailAction
    data object MessageShown : SocialDetailAction
    data class InteractionSucceeded(val post: SocialPost) : SocialDetailAction
    data class InteractionFailed(val message: String) : SocialDetailAction
    data class RelatedPagerChanged(val related: Flow<PagingData<RelatedContent>>) : SocialDetailAction
}

/**
 * Pure, synchronous state transitions for the social detail screen.
 *
 * No coroutines, repositories or Compose here: the same state and action always produce the
 * same result, which is what makes the screen cheap to test.
 */
object SocialDetailReducer {

    fun reduce(state: SocialDetailUiState, action: SocialDetailAction): SocialDetailUiState =
        when (action) {
            SocialDetailAction.LoadStarted -> state.copy(isLoading = true, error = null)

            is SocialDetailAction.PostLoaded -> state.copy(
                isLoading = false,
                post = action.post,
                error = null,
            )

            is SocialDetailAction.LoadFailed -> state.copy(
                isLoading = false,
                error = action.message,
            )

            SocialDetailAction.MessageShown -> state.copy(message = null)

            is SocialDetailAction.InteractionSucceeded -> state.copy(
                post = action.post,
                message = null,
            )

            is SocialDetailAction.InteractionFailed -> state.copy(message = action.message)

            is SocialDetailAction.RelatedPagerChanged -> state.copy(related = action.related)
        }
}
