package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ThreadEffectV2]s and owns the reading state.
 *
 * Draft saving is debounced here (500ms) because the specification makes it a
 * side effect of typing, not a reducer decision; every other transition is pure.
 */
class ThreadStoreV2(
    private val dependencies: ThreadDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ThreadStateV2 = ThreadStateV2(),
    private val toastHost: ThreadToastHostState? = null,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ThreadStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var draftJob: Job? = null
    private var generation: Int = 0

    fun start() {
        load(ThreadPageLoadV2.Refresh)
    }

    fun dispatch(event: ThreadEventV2) {
        val reduction = ThreadReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ThreadEffectV2) {
        when (effect) {
            is ThreadEffectV2.LoadPage -> load(effect)
            is ThreadEffectV2.ScrollToPost -> Unit
            is ThreadEffectV2.SaveDraft -> saveDraft(effect)
            is ThreadEffectV2.SendReply -> send(effect)
            is ThreadEffectV2.SetLike -> scope.launch {
                dependencies.setPostLiked(
                    SetLikeV2(effect.topicId, effect.postId, effect.liked),
                ).fold(
                    onSuccess = { count ->
                        if (count != null) {
                            emit(
                                ThreadEventV2.LikeSettled(
                                    postId = effect.postId,
                                    count = count,
                                    liked = effect.liked,
                                ),
                            )
                        }
                    },
                    onFailure = {
                        emit(ThreadEventV2.LikeFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.SetSaved -> scope.launch {
                val topicId = mutableState.value.header?.topicId.orEmpty()
                dependencies.setPostSaved(topicId, effect.postId, effect.saved)
                    .onFailure { emit(ThreadEventV2.SaveFailed(effect.postId, it.message)) }
            }

            is ThreadEffectV2.CopyText -> dependencies.copyText(effect.text)
            is ThreadEffectV2.ShareThread -> dependencies.share(effect.title, effect.link)
            is ThreadEffectV2.ReportPost -> scope.launch {
                dependencies.reportPost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { notify("已提交举报") },
                    onFailure = { notify(it.message ?: "举报失败") },
                )
            }

            is ThreadEffectV2.DeletePost -> scope.launch {
                dependencies.deletePost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { emit(ThreadEventV2.DeleteSettled(effect.postId)) },
                    onFailure = { emit(ThreadEventV2.DeleteSettled(effect.postId, it.message)) },
                )
            }

            is ThreadEffectV2.BlockAuthor -> scope.launch {
                dependencies.blockAuthor(
                    mutableState.value.header?.sourceId.orEmpty(),
                    effect.authorId,
                )
            }

            is ThreadEffectV2.OpenEditor -> dependencies.openEditor(effect.postId)
            ThreadEffectV2.OpenAttachments -> dependencies.openAttachmentPicker()
            ThreadEffectV2.OpenEmoji -> dependencies.openEmojiPicker()
            is ThreadEffectV2.MarkRead -> scope.launch {
                dependencies.markRead(effect.sourceId, effect.topicId, effect.postIds)
            }

            is ThreadEffectV2.Notify -> notify(effect.message)
        }
    }

    private fun emit(event: ThreadEventV2) = dispatch(event)

    private fun notify(message: String) {
        val host = toastHost ?: return
        host.show(message)
    }

    private fun load(effect: ThreadEffectV2.LoadPage) {
        if (effect.mode == ThreadPageLoadV2.Refresh || effect.mode == ThreadPageLoadV2.Jump) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.loadThread(effect.request)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { data -> emit(ThreadEventV2.Loaded(data, effect.mode)) },
                onFailure = { error ->
                    emit(
                        ThreadEventV2.LoadFailed(
                            message = error.message ?: "加载失败",
                            mode = effect.mode,
                            offline = error.message?.contains("offline", ignoreCase = true) == true,
                        ),
                    )
                },
            )
        }
    }

    private fun load(mode: ThreadPageLoadV2) {
        val state = mutableState.value
        val request = ThreadRequestV2(
            topicId = state.header?.topicId.orEmpty(),
            sourceId = state.header?.sourceId.orEmpty(),
            page = 1,
            poOnly = state.poOnly,
            reverse = state.reverse,
        )
        loadJob?.cancel()
        generation += 1
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.loadThread(request)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { data -> emit(ThreadEventV2.Loaded(data, mode)) },
                onFailure = { error ->
                    emit(
                        ThreadEventV2.LoadFailed(
                            message = error.message ?: "加载失败",
                            mode = mode,
                            offline = error.message?.contains("offline", ignoreCase = true) == true,
                        ),
                    )
                },
            )
        }
    }

    private fun send(effect: ThreadEffectV2.SendReply) {
        scope.launch {
            dependencies.sendReply(effect.draft).fold(
                onSuccess = { post ->
                    emit(ThreadEventV2.SendSucceeded(post))
                    if (post == null) dispatch(ThreadEventV2.Refresh)
                },
                onFailure = { error ->
                    emit(ThreadEventV2.SendFailed(error.message ?: "发送失败"))
                },
            )
        }
    }

    private fun saveDraft(effect: ThreadEffectV2.SaveDraft) {
        draftJob?.cancel()
        draftJob = scope.launch {
            delay(DRAFT_DEBOUNCE_MS)
            dependencies.saveDraft(effect.topicId, effect.text)
            emit(ThreadEventV2.DraftPersisted)
        }
    }

    private companion object {
        const val DRAFT_DEBOUNCE_MS = 500L
    }
}
