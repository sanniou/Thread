package ai.saniou.forum.workflow.post

import ai.saniou.forum.workflow.post.PostContract.Event
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.usecase.post.CreateReplyUseCase
import ai.saniou.thread.domain.usecase.post.CreateThreadUseCase
import ai.saniou.thread.domain.usecase.post.DiscardPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.GetPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.SavePostDraftUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Source capabilities the composer needs, expressed narrowly so tests need no source catalog. */
fun interface PostCapabilities {
    fun supportsAttachments(sourceId: String): Boolean
}

/**
 * The narrow dependency set of the composer.
 *
 * [replyLabel] is the localized default forum label for a reply (the only resource the holder
 * needs); it is a small port so the holder stays resource-free. [clock] is injected so draft
 * timestamps are deterministic in tests.
 */
data class PostDependencies(
    val params: PostViewModelParams,
    val createThread: CreateThreadUseCase,
    val createReply: CreateReplyUseCase,
    val getDraft: GetPostDraftUseCase,
    val saveDraft: SavePostDraftUseCase,
    val discardDraft: DiscardPostDraftUseCase,
    val replyLabel: suspend () -> String,
    val capabilities: PostCapabilities = PostCapabilities { false },
    val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
)

/** Holder-facing effects carry no resolved strings; the ViewModel maps them at the boundary. */
internal sealed interface PostEffect {
    data object DraftDiscarded : PostEffect
    data object NavigateBack : PostEffect
}

/**
 * Owns composer orchestration: draft restore/autosave (450 ms debounce), discard, close and
 * submit. State changes flow exclusively through [PostReducer]; the holder only performs
 * effects and repository calls on the injected [scope].
 */
class PostStateHolder(
    private val dependencies: PostDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        PostUiState(
            supportsAttachments = dependencies.capabilities.supportsAttachments(
                dependencies.params.sourceId,
            ),
        ),
    )
    val state: StateFlow<PostUiState> = _state.asStateFlow()

    private val _effects = Channel<PostEffect>(Channel.BUFFERED)
    internal val effects: Flow<PostEffect> = _effects.receiveAsFlow()

    private val params = dependencies.params
    private val draftKey = params.toDraftKey()
    private var draftSaveJob: Job? = null

    init {
        scope.launch {
            dispatch(PostAction.ForumNameChanged(resolveForumName()))
            val saved = dependencies.getDraft(draftKey)
            if (saved == null) {
                dispatch(PostAction.DraftMissing(PostDraft().withQuoteContext(params)))
            } else {
                dispatch(
                    PostAction.DraftRestored(
                        draft = saved.draft.withQuoteContext(params),
                        // A restored draft collapses the caret at the start, matching the
                        // previous `TextFieldValue(text)` default.
                        content = ComposerText.of(saved.draft.content, selectionStart = 0),
                        updatedAtEpochMillis = saved.updatedAtEpochMillis,
                    ),
                )
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.UpdateContent -> {
                dispatch(PostAction.ContentChanged(event.content))
                scheduleDraftSave()
            }

            is Event.InsertContent -> {
                dispatch(PostAction.ContentInserted(event.text))
                scheduleDraftSave()
            }

            is Event.UpdateName -> {
                dispatch(PostAction.NameChanged(event.name))
                scheduleDraftSave()
            }

            is Event.UpdateTitle -> {
                dispatch(PostAction.TitleChanged(event.title))
                scheduleDraftSave()
            }

            is Event.UpdateImage -> {
                dispatch(PostAction.AttachmentChanged(event.image))
                scheduleDraftSave()
            }

            is Event.ToggleWater -> {
                dispatch(PostAction.WatermarkChanged(event.water))
                scheduleDraftSave()
            }

            Event.ToggleEmoticonPicker -> dispatch(PostAction.EmoticonPickerToggled)
            Event.ToggleDiceInputs -> dispatch(PostAction.DiceInputsToggled)
            Event.ToggleMoreOptions -> dispatch(PostAction.MoreOptionsToggled)
            Event.ToggleConfirmDialog -> dispatch(PostAction.ConfirmDialogToggled)
            Event.ClearError -> dispatch(PostAction.ErrorCleared)
            Event.DiscardDraft -> discardDraft()
            Event.Close -> closeComposer()
            Event.Submit -> submit()
        }
    }

    private suspend fun resolveForumName(): String = when {
        !params.replyPreview.isNullOrBlank() -> params.replyPreview.orEmpty()
        params.forumName != null -> params.forumName
        else -> dependencies.replyLabel()
    }

    private fun scheduleDraftSave() {
        draftSaveJob?.cancel()
        draftSaveJob = scope.launch {
            delay(DRAFT_SAVE_DEBOUNCE_MILLIS)
            saveDraftNow()
        }
    }

    private suspend fun saveDraftNow(): Boolean {
        val draft = state.value.postBody
        val now = dependencies.clock()
        dispatch(PostAction.DraftSaveStarted)
        return runCatching {
            dependencies.saveDraft(
                SavedPostDraft(
                    key = draftKey,
                    draft = draft.withQuoteContext(params),
                    updatedAtEpochMillis = now,
                ),
            )
        }.onSuccess {
            dispatch(PostAction.DraftSaved(now, draft.hasContent()))
        }.onFailure { error ->
            dispatch(
                PostAction.DraftSaveFailed(
                    error.message?.let(PostError::Text) ?: PostError.DraftSaveFailed,
                ),
            )
        }.isSuccess
    }

    private fun discardDraft() {
        draftSaveJob?.cancel()
        scope.launch {
            dependencies.discardDraft(draftKey)
            dispatch(PostAction.DraftDiscarded(PostDraft().withQuoteContext(params)))
            emit(PostEffect.DraftDiscarded)
        }
    }

    private fun closeComposer() {
        draftSaveJob?.cancel()
        scope.launch {
            if (saveDraftNow()) emit(PostEffect.NavigateBack)
        }
    }

    private fun submit() {
        scope.launch {
            dispatch(PostAction.SubmitStarted)
            try {
                val draft = state.value.postBody.withQuoteContext(params)
                val result = if (params.topicId != null) {
                    dependencies.createReply(
                        sourceId = params.sourceId,
                        topicId = params.topicId,
                        draft = draft,
                    )
                } else if (params.channelId != null) {
                    dependencies.createThread(
                        sourceId = params.sourceId,
                        channelId = params.channelId,
                        draft = draft,
                    )
                } else {
                    throw IllegalStateException("channelId and topicId cannot both be null")
                }

                val error = result.message
                if (error != null) {
                    dispatch(PostAction.SubmitFailed(PostError.Text(error)))
                } else {
                    dependencies.discardDraft(draftKey)
                    dispatch(PostAction.SubmitSucceeded)
                    delay(SUCCESS_NAVIGATION_DELAY_MILLIS)
                    emit(PostEffect.NavigateBack)
                }
            } catch (error: Exception) {
                dispatch(PostAction.SubmitFailed(error.message?.let(PostError::Text)))
            }
        }
    }

    private fun dispatch(action: PostAction) {
        _state.update { PostReducer.reduce(it, action) }
    }

    private suspend fun emit(effect: PostEffect) {
        _effects.send(effect)
    }

    companion object {
        const val DRAFT_SAVE_DEBOUNCE_MILLIS = 450L
        const val SUCCESS_NAVIGATION_DELAY_MILLIS = 1500L
    }
}

private fun PostViewModelParams.toDraftKey(): PostDraftKey = when {
    topicId != null -> {
        val target = if (!quotePostId.isNullOrBlank()) {
            "$topicId#quote:$quotePostId"
        } else {
            topicId
        }
        PostDraftKey(sourceId, PostDraftTargetKind.TOPIC, target)
    }

    channelId != null -> PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId)
    else -> throw IllegalArgumentException("channelId and topicId cannot both be null")
}

private fun PostDraft.hasContent() =
    content.isNotBlank() || !name.isNullOrBlank() || !title.isNullOrBlank() || attachment != null

private fun PostDraft.withQuoteContext(params: PostViewModelParams): PostDraft = copy(
    quotePostId = params.quotePostId ?: quotePostId,
    replyUserId = params.replyUserId ?: replyUserId,
)
