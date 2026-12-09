package ai.saniou.thread.feature.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ChatConversationEffect]s and owns one conversation's state.
 *
 * Window reads use a generation token so a slow initial page can never overwrite
 * a newer jump/retry. Draft saves are debounced and always read the latest
 * composer at save time; a failed save is silent because several connectors
 * (and signed-out sources) honestly do not implement drafts.
 */
class ChatConversationStore(
    private val dependencies: ChatConversationDependencies,
    private val scope: CoroutineScope,
    initialState: ChatConversationState = ChatConversationState(),
    private val draftDebounceMs: Long = ChatDraftDebounceMs,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ChatConversationState> = mutableState.asStateFlow()

    private var channelJob: Job? = null
    private var windowJob: Job? = null
    private var windowGeneration = 0
    private var sendJob: Job? = null
    private var editJob: Job? = null
    private var deleteJob: Job? = null
    private var restoreJob: Job? = null
    private val reactionJobs = mutableMapOf<String, Job>()
    private var threadsJob: Job? = null
    private var pinsJob: Job? = null
    private var pinsReadJob: Job? = null
    private var pinJob: Job? = null
    private var notificationJob: Job? = null
    private var searchJob: Job? = null
    private val drafts = ChatDraftController(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
        debounceMs = draftDebounceMs,
    )
    private val attachments = ChatAttachmentController(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private val typing = ChatTypingPresenceController(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private val summary = ChatSummaryController(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private val actions = ChatConversationActionsController(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private var started = false

    fun start() {
        if (started) return
        started = true
        dispatch(ChatConversationEvent.Start)
        typing.start()
    }

    fun stop() {
        channelJob?.cancel()
        windowJob?.cancel()
        sendJob?.cancel()
        editJob?.cancel()
        deleteJob?.cancel()
        restoreJob?.cancel()
        reactionJobs.values.forEach(Job::cancel)
        reactionJobs.clear()
        threadsJob?.cancel()
        pinsJob?.cancel()
        pinsReadJob?.cancel()
        pinJob?.cancel()
        notificationJob?.cancel()
        searchJob?.cancel()
        attachments.stop()
        typing.stop()
        drafts.stop()
        summary.stop()
        actions.stop()
        channelJob = null
        windowJob = null
        sendJob = null
        editJob = null
        deleteJob = null
        restoreJob = null
        threadsJob = null
        pinsJob = null
        pinsReadJob = null
        pinJob = null
        notificationJob = null
        searchJob = null
        started = false
        // Best-effort flush; the host's scope may already be cancelling, so the
        // debounced save is still the normal path.
        scope.launch { drafts.saveNow() }
    }

    fun dispatch(event: ChatConversationEvent) {
        val reduction = ChatConversationReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ChatConversationEffect) {
        when (effect) {
            ChatConversationEffect.LoadChannel -> loadChannel()
            is ChatConversationEffect.LoadWindow -> loadWindow(effect)
            is ChatConversationEffect.Send -> send(effect)
            is ChatConversationEffect.Edit -> edit(effect)
            ChatConversationEffect.PickAttachment -> attachments.pick()
            is ChatConversationEffect.UploadAttachment -> attachments.upload(effect)
            is ChatConversationEffect.SendTyping -> typing.send(effect.typing)
            is ChatConversationEffect.Delete -> delete(effect.messageId)
            is ChatConversationEffect.Restore -> restore(effect.messageId)
            is ChatConversationEffect.React -> react(effect)
            ChatConversationEffect.LoadThreads -> loadThreads()
            is ChatConversationEffect.LoadThreadMessages -> actions.loadThreadMessages(
                effect.threadId,
            )

            is ChatConversationEffect.MarkThreadRead -> actions.markThreadRead(effect.threadId)
            is ChatConversationEffect.AddMembers -> actions.addMembers(effect.usernames)
            is ChatConversationEffect.RemoveMember -> actions.removeMember(effect.userId)
            is ChatConversationEffect.RenameChannel -> actions.renameChannel(effect.name)
            ChatConversationEffect.LoadFlagReasons -> actions.loadFlagReasons()
            is ChatConversationEffect.Flag -> actions.flag(
                effect.messageId,
                effect.flagTypeId,
                effect.note,
            )

            is ChatConversationEffect.Bookmark -> actions.bookmark(effect.messageId)
            is ChatConversationEffect.Unbookmark -> actions.unbookmark(
                effect.messageId,
                effect.bookmarkId,
            )

            ChatConversationEffect.LoadPins -> loadPins()
            ChatConversationEffect.MarkPinsRead -> markPinsRead()
            is ChatConversationEffect.Pin -> pin(effect.messageId, pinned = true)
            is ChatConversationEffect.Unpin -> pin(effect.messageId, pinned = false)
            ChatConversationEffect.LoadDraft -> drafts.load(null)
            is ChatConversationEffect.LoadThreadDraft -> drafts.load(effect.threadId)
            ChatConversationEffect.ScheduleDraftSave -> drafts.schedule()
            is ChatConversationEffect.ClearThreadDraft -> drafts.clearThread(effect.threadId)
            is ChatConversationEffect.SetNotificationLevel -> setNotificationLevel(effect)
            is ChatConversationEffect.Search -> search(effect.query)
            is ChatConversationEffect.LoadMembers -> actions.loadMembers(effect.query)
            is ChatConversationEffect.CopyText -> dependencies.copyText(effect.text).fold(
                onSuccess = {
                    dispatch(
                        if (effect.fromSummary) {
                            ChatConversationEvent.SummaryCopied
                        } else {
                            ChatConversationEvent.Copied
                        },
                    )
                },
                onFailure = {
                    // The port owns the verdict: 「已复制」 is only claimed above, and a failed
                    // clipboard write reaches the reader with the platform's own message.
                    dispatch(ChatConversationEvent.CopyFailed(it.message))
                },
            )
            is ChatConversationEffect.SummarizeChannel -> summary.start(effect)
        }
    }

    private fun loadChannel() {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        channelJob?.cancel()
        channelJob = scope.launch {
            dependencies.channel(channelId).fold(
                onSuccess = { dispatch(ChatConversationEvent.ChannelLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEvent.ChannelFailed(
                            it.message ?: "读取频道信息失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadWindow(effect: ChatConversationEffect.LoadWindow) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        windowJob?.cancel()
        windowGeneration += 1
        val token = windowGeneration
        windowJob = scope.launch {
            dependencies.messages(
                channelId = channelId,
                direction = effect.direction,
                targetMessageId = effect.targetMessageId,
                fetchFromLastRead = effect.fetchFromLastRead,
            ).fold(
                onSuccess = { window ->
                    if (token != windowGeneration) return@launch
                    dispatch(
                        ChatConversationEvent.MessagesLoaded(window, effect.mode),
                    )
                },
                onFailure = { error ->
                    if (token != windowGeneration) return@launch
                    dispatch(
                        ChatConversationEvent.MessagesFailed(
                            message = error.message ?: "加载消息失败",
                            mode = effect.mode,
                        ),
                    )
                },
            )
        }
    }

    private fun send(effect: ChatConversationEffect.Send) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        sendJob?.cancel()
        sendJob = scope.launch {
            dependencies.sendMessage(
                channelId = channelId,
                text = effect.text,
                threadId = effect.threadId,
                uploadIds = effect.uploadIds,
            ).fold(
                onSuccess = { messageId ->
                    dispatch(
                        ChatConversationEvent.SendSucceeded(
                            pendingId = effect.pendingId,
                            messageId = messageId,
                        ),
                    )
                },
                onFailure = {
                    dispatch(
                        ChatConversationEvent.SendFailed(
                            pendingId = effect.pendingId,
                            message = it.message ?: "发送失败",
                        ),
                    )
                },
            )
        }
    }

    private fun edit(effect: ChatConversationEffect.Edit) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        editJob?.cancel()
        editJob = scope.launch {
            dependencies.editMessage(
                channelId = channelId,
                messageId = effect.messageId,
                text = effect.text,
                uploadIds = effect.uploadIds,
            ).fold(
                onSuccess = {
                    dispatch(ChatConversationEvent.EditSucceeded(effect.messageId))
                },
                onFailure = {
                    dispatch(ChatConversationEvent.EditFailed(it.message ?: "保存修改失败"))
                },
            )
        }
    }

    private fun delete(messageId: String) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        deleteJob?.cancel()
        deleteJob = scope.launch {
            dependencies.deleteMessage(channelId, messageId).fold(
                onSuccess = { dispatch(ChatConversationEvent.Deleted(messageId)) },
                onFailure = {
                    dispatch(ChatConversationEvent.DeleteFailed(it.message ?: "删除失败"))
                },
            )
        }
    }

    private fun restore(messageId: String) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        restoreJob?.cancel()
        restoreJob = scope.launch {
            dependencies.restoreMessage(channelId, messageId).fold(
                onSuccess = { dispatch(ChatConversationEvent.Restored(messageId)) },
                onFailure = {
                    dispatch(ChatConversationEvent.RestoreFailed(it.message ?: "恢复失败"))
                },
            )
        }
    }

    private fun react(effect: ChatConversationEffect.React) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        val key = "${effect.messageId}:${effect.emoji}"
        reactionJobs[key]?.cancel()
        reactionJobs[key] = scope.launch {
            dependencies.react(channelId, effect.messageId, effect.emoji, effect.action)
                .onFailure { error ->
                    dispatch(
                        ChatConversationEvent.ReactionFailed(
                            messageId = effect.messageId,
                            emoji = effect.emoji,
                            wasReacted = effect.action == ChatReactionActionV2.Remove,
                            message = error.message ?: "表情回应失败",
                        ),
                    )
                }
            reactionJobs.remove(key)
        }
    }

    private fun loadThreads() {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        threadsJob?.cancel()
        threadsJob = scope.launch {
            dependencies.threads(channelId).fold(
                onSuccess = { dispatch(ChatConversationEvent.ThreadsLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEvent.ThreadsFailed(
                            it.message ?: "读取消息线程失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadPins() {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        pinsJob?.cancel()
        pinsJob = scope.launch {
            dependencies.pins(channelId).fold(
                onSuccess = { dispatch(ChatConversationEvent.PinsLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEvent.PinsFailed(it.message ?: "读取置顶消息失败"),
                    )
                },
            )
        }
    }

    private fun markPinsRead() {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        pinsReadJob?.cancel()
        pinsReadJob = scope.launch {
            // A failed read marker is not worth a banner: opening the sheet has
            // already shown the real pins, and the next open retries.
            dependencies.markPinsRead(channelId)
        }
    }

    private fun pin(messageId: String, pinned: Boolean) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        pinJob?.cancel()
        pinJob = scope.launch {
            val result = if (pinned) {
                dependencies.pin(channelId, messageId)
            } else {
                dependencies.unpin(channelId, messageId)
            }
            result.fold(
                onSuccess = {
                    dispatch(ChatConversationEvent.PinSettled(messageId, pinned))
                },
                onFailure = {
                    dispatch(
                        ChatConversationEvent.PinFailed(
                            messageId = messageId,
                            previous = !pinned,
                            message = it.message ?: "置顶操作失败",
                        ),
                    )
                },
            )
        }
    }

    private fun setNotificationLevel(effect: ChatConversationEffect.SetNotificationLevel) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        notificationJob?.cancel()
        notificationJob = scope.launch {
            dependencies.setNotificationLevel(channelId, effect.level).onFailure { error ->
                dispatch(
                    ChatConversationEvent.NotificationLevelFailed(
                        previous = effect.previous,
                        message = error.message ?: "更新通知设置失败",
                    ),
                )
            }
        }
    }

    private fun search(query: String) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            dependencies.search(channelId, query).fold(
                onSuccess = { dispatch(ChatConversationEvent.SearchLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEvent.SearchFailed(it.message ?: "搜索频道消息失败"),
                    )
                },
            )
        }
    }

}

/** Debounce for server draft writes: long enough to batch typing, short enough to survive a route change. */
const val ChatDraftDebounceMs: Long = 800L

/** Presence poll cadence while a conversation is open; the server endpoint is cheap. */
const val TypingPollMs: Long = 5_000L

/** Quiet time after the last keystroke before the typing presence is cleared. */
const val TypingIdleMs: Long = 6_000L
