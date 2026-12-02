package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.usecase.social.GetSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.feature.social.SocialDetailContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_51884bb3cd
import thread.composeapp.generated.resources.s_acba1d0374
import thread.composeapp.generated.resources.s_f6eafd8b6d

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [SocialDetailStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class SocialDetailViewModel(
    sourceId: String,
    postId: String,
    getSocialPost: GetSocialPostUseCase,
    interactWithSocialPost: InteractWithSocialPostUseCase,
    contentGraphRepository: ContentGraphRepository,
) : ScreenModel {

    private val holder = SocialDetailStateHolder(
        dependencies = SocialDetailDependencies(
            sourceId = sourceId,
            postId = postId,
            getSocialPost = getSocialPost,
            interactWithSocialPost = interactWithSocialPost,
            contentGraphRepository = contentGraphRepository,
            texts = SocialDetailTextResolver { text ->
                when (text) {
                    SocialDetailText.PostUnavailable -> getString(Res.string.s_acba1d0374)
                    SocialDetailText.LoadFailed -> getString(Res.string.s_f6eafd8b6d)
                    SocialDetailText.InteractionFailed -> getString(Res.string.s_51884bb3cd)
                }
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<SocialDetailUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)
}

/** DI parameters for [SocialDetailViewModel]; resolved by the Kodein factory in appModule. */
data class SocialDetailViewModelParams(
    val sourceId: String,
    val postId: String,
)
