package ai.saniou.thread.feature.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Presence-driven typing for one conversation.
 *
 * Discourse chat publishes typing through the core presence plugin's
 * `/chat-reply/{channelId}` channel: a user present there is typing. The controller
 * polls that channel for other users and keeps the current user present for one idle
 * window after the last keystroke. Nothing is synthesised when the source has no
 * presence endpoint — `start()` is a no-op.
 */
internal class ChatTypingPresenceController(
    private val dependencies: ChatConversationDependencies,
    private val scope: CoroutineScope,
    private val state: () -> ChatConversationState,
    private val dispatch: (ChatConversationEvent) -> Unit,
) {
    private var pollJob: Job? = null
    private var idleJob: Job? = null
    private var present = false

    fun start() {
        if (!dependencies.supportsTypingPresence) return
        pollJob?.cancel()
        pollJob = scope.launch {
            while (true) {
                delay(TypingPollMs)
                poll()
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        idleJob?.cancel()
        pollJob = null
        idleJob = null
        if (!present) return
        present = false
        // Best-effort leave; teardown must never wait for the network.
        val channelId = state().channelId
        if (channelId.isNotBlank()) {
            scope.launch { dependencies.sendTyping(channelId, threadId(), false) }
        }
    }

    fun send(typing: Boolean) {
        if (!dependencies.supportsTypingPresence) return
        val channelId = state().channelId
        if (channelId.isBlank()) return
        if (!typing) {
            idleJob?.cancel()
            if (!present) return
            present = false
            scope.launch { dependencies.sendTyping(channelId, threadId(), false) }
            return
        }
        if (!present) {
            present = true
            scope.launch { dependencies.sendTyping(channelId, threadId(), true) }
        }
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(TypingIdleMs)
            if (!present) return@launch
            present = false
            dependencies.sendTyping(channelId, threadId(), false)
        }
    }

    private suspend fun poll() {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        dependencies.typingUsers(channelId, threadId()).onSuccess { users ->
            dispatch(ChatConversationEvent.TypingUsersLoaded(users))
        }
    }

    private fun threadId(): String? = state().composer.threadId
}
