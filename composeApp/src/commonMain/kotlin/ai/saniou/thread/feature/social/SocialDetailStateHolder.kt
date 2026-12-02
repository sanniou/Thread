package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.usecase.social.GetSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.feature.social.SocialDetailContract.Event
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** User-facing strings the social detail holder needs; resolved by the composition root. */
enum class SocialDetailText {
    PostUnavailable,
    LoadFailed,
    InteractionFailed,
}

fun interface SocialDetailTextResolver {
    suspend fun resolve(text: SocialDetailText): String
}

/** The narrow dependency set of the social detail screen. */
data class SocialDetailDependencies(
    val sourceId: String,
    val postId: String,
    val getSocialPost: GetSocialPostUseCase,
    val interactWithSocialPost: InteractWithSocialPostUseCase,
    val contentGraphRepository: ContentGraphRepository,
    val texts: SocialDetailTextResolver,
)

/**
 * Owns social detail orchestration: loading the post, rebuilding its content-graph edges,
 * loading related content paging and applying interactions.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [SocialDetailReducer].
 */
class SocialDetailStateHolder(
    private val dependencies: SocialDetailDependencies,
    private val scope: CoroutineScope,
) {
    private val reference = ContentReference(
        kind = ContentReferenceKind.SOCIAL_POST,
        id = dependencies.postId,
        sourceId = dependencies.sourceId,
    )

    private val _state = MutableStateFlow(SocialDetailUiState())
    val state: StateFlow<SocialDetailUiState> = _state.asStateFlow()

    init {
        dispatch(
            SocialDetailAction.RelatedPagerChanged(
                dependencies.contentGraphRepository.getRelated(reference).cachedIn(scope),
            ),
        )
        load()
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.Retry -> load()
            Event.MessageShown -> dispatch(SocialDetailAction.MessageShown)
            is Event.Interact -> interact(event.interaction, event.enabled)
        }
    }

    private fun load() {
        scope.launch {
            dispatch(SocialDetailAction.LoadStarted)
            runCatching { dependencies.getSocialPost(dependencies.sourceId, dependencies.postId) }
                .fold(
                    onSuccess = { post ->
                        if (post == null) {
                            dispatch(
                                SocialDetailAction.LoadFailed(
                                    dependencies.texts.resolve(SocialDetailText.PostUnavailable),
                                ),
                            )
                        } else {
                            dispatch(SocialDetailAction.PostLoaded(post))
                            // Best effort: related content is a convenience, never a blocker.
                            runCatching { dependencies.contentGraphRepository.rebuild(reference) }
                        }
                    },
                    onFailure = { error ->
                        dispatch(
                            SocialDetailAction.LoadFailed(
                                error.message
                                    ?: dependencies.texts.resolve(SocialDetailText.LoadFailed),
                            ),
                        )
                    },
                )
        }
    }

    private fun interact(interaction: SocialInteraction, enabled: Boolean) {
        val current = state.value.post ?: return
        scope.launch {
            dependencies.interactWithSocialPost(current, interaction, enabled).fold(
                onSuccess = { updated ->
                    dispatch(SocialDetailAction.InteractionSucceeded(updated))
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailAction.InteractionFailed(
                            error.message
                                ?: dependencies.texts.resolve(SocialDetailText.InteractionFailed),
                        ),
                    )
                },
            )
        }
    }

    private fun dispatch(action: SocialDetailAction) {
        _state.update { SocialDetailReducer.reduce(it, action) }
    }
}
