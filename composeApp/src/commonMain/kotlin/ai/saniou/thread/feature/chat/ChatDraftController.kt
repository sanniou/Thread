package ai.saniou.thread.feature.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Server-draft reads and debounced writes for one conversation.
 *
 * The save reads the *current* composer at fire time, so keystrokes batched by the
 * debounce all persist as one request. Failures stay silent: several sources expose
 * no draft endpoint, and a keystroke must never raise a banner.
 */
internal class ChatDraftController(
    private val dependencies: ChatConversationDependencies,
    private val scope: CoroutineScope,
    private val state: () -> ChatConversationState,
    private val dispatch: (ChatConversationEvent) -> Unit,
    private val debounceMs: Long = ChatDraftDebounceMs,
) {
    private var loadJob: Job? = null
    private var saveJob: Job? = null

    fun stop() {
        loadJob?.cancel()
        saveJob?.cancel()
        loadJob = null
        saveJob = null
    }

    fun load(threadId: String? = null) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        loadJob?.cancel()
        loadJob = scope.launch {
            dependencies.draft(channelId, threadId).fold(
                onSuccess = { snapshot ->
                    dispatch(
                        if (threadId == null) {
                            ChatConversationEvent.DraftLoaded(snapshot)
                        } else {
                            ChatConversationEvent.ThreadDraftLoaded(threadId, snapshot)
                        },
                    )
                },
                onFailure = {
                    // A thread draft is a convenience; its absence is not an error.
                    if (threadId == null) {
                        dispatch(
                            ChatConversationEvent.DraftFailed(
                                it.message ?: "读取草稿失败",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun clearThread(threadId: String) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        scope.launch {
            // Clear the server-side thread draft so the sent/cleared text cannot
            // resurface the next time the thread is opened.
            dependencies.saveDraft(
                channelId,
                ChatDraftSnapshot(message = "", threadId = threadId),
            )
        }
    }

    fun schedule() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(debounceMs)
            saveNow()
        }
    }

    suspend fun saveNow() {
        val snapshot = state()
        val channelId = snapshot.channelId
        if (channelId.isBlank() || snapshot.composer.isEditing) return
        dependencies.saveDraft(
            channelId,
            ChatDraftSnapshot(
                message = snapshot.composer.text,
                threadId = snapshot.composer.threadId,
            ),
        )
    }
}
