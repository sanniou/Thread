package ai.saniou.thread.v2.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs the connector calls behind thread detail/read, member mutation, flagging and bookmarks.
 *
 * The store owns the state machine; this controller only performs one effect and dispatches its
 * settled/failed event. Nothing here invents a success: every branch maps a `Result` failure to
 * the event that shows the server's own message.
 */
internal class ChatConversationActionsControllerV2(
    private val dependencies: ChatConversationDependenciesV2,
    private val scope: CoroutineScope,
    private val state: () -> ChatConversationStateV2,
    private val dispatch: (ChatConversationEventV2) -> Unit,
) {
    private var threadMessagesJob: Job? = null
    private var threadReadJob: Job? = null
    private var membersJob: Job? = null
    private var renameJob: Job? = null
    private var flagReasonsJob: Job? = null
    private var flagJob: Job? = null
    private var bookmarkJob: Job? = null

    fun stop() {
        threadMessagesJob?.cancel()
        threadReadJob?.cancel()
        membersJob?.cancel()
        renameJob?.cancel()
        flagReasonsJob?.cancel()
        flagJob?.cancel()
        bookmarkJob?.cancel()
        threadMessagesJob = null
        threadReadJob = null
        membersJob = null
        renameJob = null
        flagReasonsJob = null
        flagJob = null
        bookmarkJob = null
    }

    fun loadThreadMessages(threadId: String) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        threadMessagesJob?.cancel()
        threadMessagesJob = scope.launch {
            dependencies.threadMessages(channelId, threadId).fold(
                onSuccess = {
                    dispatch(ChatConversationEventV2.ThreadMessagesLoaded(threadId, it))
                },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.ThreadMessagesFailed(
                            threadId = threadId,
                            message = it.message ?: "读取线程消息失败",
                        ),
                    )
                },
            )
        }
    }

    fun markThreadRead(threadId: String) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        threadReadJob?.cancel()
        threadReadJob = scope.launch {
            dependencies.markThreadRead(channelId, threadId).fold(
                onSuccess = { dispatch(ChatConversationEventV2.ThreadReadSettled(threadId)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.ThreadReadFailed(
                            threadId = threadId,
                            message = it.message ?: "标记线程已读失败",
                        ),
                    )
                },
            )
        }
    }

    fun loadMembers(query: String?) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        membersJob?.cancel()
        membersJob = scope.launch {
            dependencies.members(channelId, query).fold(
                onSuccess = { dispatch(ChatConversationEventV2.MembersLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.MembersFailed(
                            it.message ?: "读取频道成员失败",
                        ),
                    )
                },
            )
        }
    }

    fun addMembers(usernames: List<String>) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        membersJob?.cancel()
        membersJob = scope.launch {
            dependencies.addMembers(channelId, usernames).fold(
                onSuccess = { dispatch(ChatConversationEventV2.MembersAdded(usernames)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.MembersAddFailed(
                            it.message ?: "添加成员失败",
                        ),
                    )
                },
            )
        }
    }

    fun removeMember(userId: String) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        membersJob?.cancel()
        membersJob = scope.launch {
            dependencies.removeMember(channelId, userId).fold(
                onSuccess = { dispatch(ChatConversationEventV2.MemberRemoved(userId)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.MemberRemoveFailed(
                            it.message ?: "移除成员失败",
                        ),
                    )
                },
            )
        }
    }

    fun renameChannel(name: String) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        renameJob?.cancel()
        renameJob = scope.launch {
            dependencies.renameChannel(channelId, name).fold(
                onSuccess = { dispatch(ChatConversationEventV2.RenameSettled(name)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.RenameFailed(it.message ?: "频道改名失败"),
                    )
                },
            )
        }
    }

    fun loadFlagReasons() {
        if (state().flagDialog.loading.not()) return
        flagReasonsJob?.cancel()
        flagReasonsJob = scope.launch {
            dependencies.flagReasons().fold(
                onSuccess = { dispatch(ChatConversationEventV2.FlagReasonsLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.FlagReasonsFailed(
                            it.message ?: "读取举报理由失败",
                        ),
                    )
                },
            )
        }
    }

    fun flag(messageId: String, flagTypeId: Int, note: String?) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        flagJob?.cancel()
        flagJob = scope.launch {
            dependencies.flag(channelId, messageId, flagTypeId, note).fold(
                onSuccess = { dispatch(ChatConversationEventV2.FlagSettled(messageId)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.FlagFailed(
                            messageId = messageId,
                            message = it.message ?: "举报失败",
                        ),
                    )
                },
            )
        }
    }

    fun bookmark(messageId: String) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        bookmarkJob?.cancel()
        bookmarkJob = scope.launch {
            dependencies.bookmark(channelId, messageId).fold(
                onSuccess = {
                    dispatch(
                        ChatConversationEventV2.BookmarkSettled(
                            messageId = messageId,
                            bookmarkId = it,
                        ),
                    )
                },
                onFailure = { dispatch(bookmarkFailed(messageId, it)) },
            )
        }
    }

    fun unbookmark(messageId: String, bookmarkId: String?) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        bookmarkJob?.cancel()
        bookmarkJob = scope.launch {
            dependencies.unbookmark(channelId, messageId, bookmarkId).fold(
                onSuccess = {
                    dispatch(
                        ChatConversationEventV2.BookmarkSettled(
                            messageId = messageId,
                            bookmarkId = null,
                        ),
                    )
                },
                onFailure = { dispatch(bookmarkFailed(messageId, it)) },
            )
        }
    }

    private fun bookmarkFailed(
        messageId: String,
        error: Throwable,
    ): ChatConversationEventV2.BookmarkFailed = ChatConversationEventV2.BookmarkFailed(
        messageId = messageId,
        message = error.message ?: "收藏操作失败",
    )
}
