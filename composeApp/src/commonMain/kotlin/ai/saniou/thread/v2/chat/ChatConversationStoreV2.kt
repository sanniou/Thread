package ai.saniou.thread.v2.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ChatConversationEffectV2]s and owns one conversation's state.
 *
 * Window reads use a generation token so a slow initial page can never overwrite
 * a newer jump/retry. Draft saves are debounced and always read the latest
 * composer at save time; a failed save is silent because several connectors
 * (and signed-out sources) honestly do not implement drafts.
 */
class ChatConversationStoreV2(
    private val dependencies: ChatConversationDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ChatConversationStateV2 = ChatConversationStateV2(),
    private val draftDebounceMs: Long = ChatDraftDebounceMsV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ChatConversationStateV2> = mutableState.asStateFlow()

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
    private val drafts = ChatDraftControllerV2(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
        debounceMs = draftDebounceMs,
    )
    private val attachments = ChatAttachmentControllerV2(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private val typing = ChatTypingPresenceControllerV2(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private val summary = ChatSummaryControllerV2(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private val actions = ChatConversationActionsControllerV2(
        dependencies = dependencies,
        scope = scope,
        state = { mutableState.value },
        dispatch = ::dispatch,
    )
    private var started = false

    fun start() {
        if (started) return
        started = true
        dispatch(ChatConversationEventV2.Start)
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

    fun dispatch(event: ChatConversationEventV2) {
        val reduction = ChatConversationReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ChatConversationEffectV2) {
        when (effect) {
            ChatConversationEffectV2.LoadChannel -> loadChannel()
            is ChatConversationEffectV2.LoadWindow -> loadWindow(effect)
            is ChatConversationEffectV2.Send -> send(effect)
            is ChatConversationEffectV2.Edit -> edit(effect)
            ChatConversationEffectV2.PickAttachment -> attachments.pick()
            is ChatConversationEffectV2.UploadAttachment -> attachments.upload(effect)
            is ChatConversationEffectV2.SendTyping -> typing.send(effect.typing)
            is ChatConversationEffectV2.Delete -> delete(effect.messageId)
            is ChatConversationEffectV2.Restore -> restore(effect.messageId)
            is ChatConversationEffectV2.React -> react(effect)
            ChatConversationEffectV2.LoadThreads -> loadThreads()
            is ChatConversationEffectV2.LoadThreadMessages -> actions.loadThreadMessages(
                effect.threadId,
            )

            is ChatConversationEffectV2.MarkThreadRead -> actions.markThreadRead(effect.threadId)
            is ChatConversationEffectV2.AddMembers -> actions.addMembers(effect.usernames)
            is ChatConversationEffectV2.RemoveMember -> actions.removeMember(effect.userId)
            is ChatConversationEffectV2.RenameChannel -> actions.renameChannel(effect.name)
            ChatConversationEffectV2.LoadFlagReasons -> actions.loadFlagReasons()
            is ChatConversationEffectV2.Flag -> actions.flag(
                effect.messageId,
                effect.flagTypeId,
                effect.note,
            )

            is ChatConversationEffectV2.Bookmark -> actions.bookmark(effect.messageId)
            is ChatConversationEffectV2.Unbookmark -> actions.unbookmark(
                effect.messageId,
                effect.bookmarkId,
            )

            ChatConversationEffectV2.LoadPins -> loadPins()
            ChatConversationEffectV2.MarkPinsRead -> markPinsRead()
            is ChatConversationEffectV2.Pin -> pin(effect.messageId, pinned = true)
            is ChatConversationEffectV2.Unpin -> pin(effect.messageId, pinned = false)
            ChatConversationEffectV2.LoadDraft -> drafts.load(null)
            is ChatConversationEffectV2.LoadThreadDraft -> drafts.load(effect.threadId)
            ChatConversationEffectV2.ScheduleDraftSave -> drafts.schedule()
            is ChatConversationEffectV2.ClearThreadDraft -> drafts.clearThread(effect.threadId)
            is ChatConversationEffectV2.SetNotificationLevel -> setNotificationLevel(effect)
            is ChatConversationEffectV2.Search -> search(effect.query)
            is ChatConversationEffectV2.LoadMembers -> actions.loadMembers(effect.query)
            is ChatConversationEffectV2.CopyText -> dependencies.copyText(effect.text).fold(
                onSuccess = {
                    dispatch(
                        if (effect.fromSummary) {
                            ChatConversationEventV2.SummaryCopied
                        } else {
                            ChatConversationEventV2.Copied
                        },
                    )
                },
                onFailure = {
                    // The port owns the verdict: 「已复制」 is only claimed above, and a failed
                    // clipboard write reaches the reader with the platform's own message.
                    dispatch(ChatConversationEventV2.CopyFailed(it.message))
                },
            )
            is ChatConversationEffectV2.SummarizeChannel -> summary.start(effect)
        }
    }

    private fun loadChannel() {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        channelJob?.cancel()
        channelJob = scope.launch {
            dependencies.channel(channelId).fold(
                onSuccess = { dispatch(ChatConversationEventV2.ChannelLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.ChannelFailed(
                            it.message ?: "读取频道信息失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadWindow(effect: ChatConversationEffectV2.LoadWindow) {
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
                        ChatConversationEventV2.MessagesLoaded(window, effect.mode),
                    )
                },
                onFailure = { error ->
                    if (token != windowGeneration) return@launch
                    dispatch(
                        ChatConversationEventV2.MessagesFailed(
                            message = error.message ?: "加载消息失败",
                            mode = effect.mode,
                        ),
                    )
                },
            )
        }
    }

    private fun send(effect: ChatConversationEffectV2.Send) {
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
                        ChatConversationEventV2.SendSucceeded(
                            pendingId = effect.pendingId,
                            messageId = messageId,
                        ),
                    )
                },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.SendFailed(
                            pendingId = effect.pendingId,
                            message = it.message ?: "发送失败",
                        ),
                    )
                },
            )
        }
    }

    private fun edit(effect: ChatConversationEffectV2.Edit) {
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
                    dispatch(ChatConversationEventV2.EditSucceeded(effect.messageId))
                },
                onFailure = {
                    dispatch(ChatConversationEventV2.EditFailed(it.message ?: "保存修改失败"))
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
                onSuccess = { dispatch(ChatConversationEventV2.Deleted(messageId)) },
                onFailure = {
                    dispatch(ChatConversationEventV2.DeleteFailed(it.message ?: "删除失败"))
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
                onSuccess = { dispatch(ChatConversationEventV2.Restored(messageId)) },
                onFailure = {
                    dispatch(ChatConversationEventV2.RestoreFailed(it.message ?: "恢复失败"))
                },
            )
        }
    }

    private fun react(effect: ChatConversationEffectV2.React) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        val key = "${effect.messageId}:${effect.emoji}"
        reactionJobs[key]?.cancel()
        reactionJobs[key] = scope.launch {
            dependencies.react(channelId, effect.messageId, effect.emoji, effect.action)
                .onFailure { error ->
                    dispatch(
                        ChatConversationEventV2.ReactionFailed(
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
                onSuccess = { dispatch(ChatConversationEventV2.ThreadsLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.ThreadsFailed(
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
                onSuccess = { dispatch(ChatConversationEventV2.PinsLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.PinsFailed(it.message ?: "读取置顶消息失败"),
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
                    dispatch(ChatConversationEventV2.PinSettled(messageId, pinned))
                },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.PinFailed(
                            messageId = messageId,
                            previous = !pinned,
                            message = it.message ?: "置顶操作失败",
                        ),
                    )
                },
            )
        }
    }

    private fun setNotificationLevel(effect: ChatConversationEffectV2.SetNotificationLevel) {
        val channelId = mutableState.value.channelId
        if (channelId.isBlank()) return
        notificationJob?.cancel()
        notificationJob = scope.launch {
            dependencies.setNotificationLevel(channelId, effect.level).onFailure { error ->
                dispatch(
                    ChatConversationEventV2.NotificationLevelFailed(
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
                onSuccess = { dispatch(ChatConversationEventV2.SearchLoaded(it)) },
                onFailure = {
                    dispatch(
                        ChatConversationEventV2.SearchFailed(it.message ?: "搜索频道消息失败"),
                    )
                },
            )
        }
    }

}

/** Debounce for server draft writes: long enough to batch typing, short enough to survive a route change. */
const val ChatDraftDebounceMsV2: Long = 800L

/** Presence poll cadence while a conversation is open; the server endpoint is cheap. */
const val TypingPollMsV2: Long = 5_000L

/** Quiet time after the last keystroke before the typing presence is cleared. */
const val TypingIdleMsV2: Long = 6_000L
