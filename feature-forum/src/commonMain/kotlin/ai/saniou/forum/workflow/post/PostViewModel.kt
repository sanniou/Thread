package ai.saniou.forum.workflow.post

import ai.saniou.forum.workflow.post.PostContract.Event
import ai.saniou.thread.domain.source.SourceCatalog
import ai.saniou.thread.domain.usecase.post.CreateReplyUseCase
import ai.saniou.thread.domain.usecase.post.CreateThreadUseCase
import ai.saniou.thread.domain.usecase.post.DiscardPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.GetPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.SavePostDraftUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.action_reply

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [PostStateHolder] so it can be
 * tested without Compose, Voyager or a Main dispatcher.
 */
class PostViewModel(
    createThreadUseCase: CreateThreadUseCase,
    createReplyUseCase: CreateReplyUseCase,
    getPostDraft: GetPostDraftUseCase,
    savePostDraft: SavePostDraftUseCase,
    discardPostDraft: DiscardPostDraftUseCase,
    sourceCatalog: SourceCatalog,
    params: PostViewModelParams,
) : ScreenModel {

    private val holder = PostStateHolder(
        dependencies = PostDependencies(
            params = params,
            createThread = createThreadUseCase,
            createReply = createReplyUseCase,
            getDraft = getPostDraft,
            saveDraft = savePostDraft,
            discardDraft = discardPostDraft,
            replyLabel = { getString(Res.string.action_reply) },
            capabilities = PostCapabilities { sourceId ->
                sourceCatalog.source(sourceId)?.capabilities?.supportsAttachments == true
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<PostUiState> = holder.state

    val effect: Flow<PostContract.Effect> = holder.effects.map { it.toContractEffect() }

    fun onEvent(event: Event) = holder.onEvent(event)
}

data class PostViewModelParams(
    val sourceId: String,
    val channelId: String? = null,
    val topicId: String? = null,
    val forumName: String? = null,
    /** When set, compose a floor/sub-reply (楼中楼) against this post id. */
    val quotePostId: String? = null,
    val replyUserId: String? = null,
    /** UI-only hint e.g. "#12 用户名" */
    val replyPreview: String? = null,
)
