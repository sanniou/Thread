package ai.saniou.thread.feature.chat

import ai.saniou.thread.data.paging.InvalidPageToken
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.paging.PageAnchor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ChatListEffect]s and owns the Chat list state.
 *
 * Generation tokens make a stale channel/browse/mailbox read lose to a newer
 * request (folder switches and retries are frequent); the reducer stays pure and
 * the store is the only place that touches the port.
 */
class ChatListStore(
    private val dependencies: ChatListDependencies,
    private val scope: CoroutineScope,
    initialState: ChatListState = ChatListState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ChatListState> = mutableState.asStateFlow()

    private var channelsJob: Job? = null
    private var browseJob: Job? = null
    private var pmJob: Job? = null
    private val joinJobs = mutableMapOf<String, Job>()
    private val leaveJobs = mutableMapOf<String, Job>()
    private var composeJob: Job? = null
    private var archiveJob: Job? = null
    private var newChatJob: Job? = null
    private var channelsGeneration = 0
    private var browseGeneration = 0
    private var pmGeneration = 0
    private var started = false

    fun start() {
        if (started) return
        started = true
        dispatch(ChatListEvent.Start)
    }

    fun stop() {
        channelsJob?.cancel()
        browseJob?.cancel()
        pmJob?.cancel()
        composeJob?.cancel()
        archiveJob?.cancel()
        newChatJob?.cancel()
        joinJobs.values.forEach(Job::cancel)
        leaveJobs.values.forEach(Job::cancel)
        joinJobs.clear()
        leaveJobs.clear()
        channelsJob = null
        browseJob = null
        pmJob = null
        composeJob = null
        archiveJob = null
        newChatJob = null
        started = false
    }

    fun dispatch(event: ChatListEvent) {
        val reduction = ChatListReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ChatListEffect) {
        when (effect) {
            ChatListEffect.LoadChannels -> loadChannels()
            is ChatListEffect.SearchChannels -> searchChannels(effect.filter)
            is ChatListEffect.JoinChannel -> join(effect.channelId)
            is ChatListEffect.LeaveChannel -> leave(effect.channelId)
            is ChatListEffect.LoadPrivateMessages ->
                loadPrivateMessages(effect.folder, effect.anchor, effect.append)
            is ChatListEffect.ComposePrivateMessage -> compose(effect)
            ChatListEffect.LoadComposeIdentity -> loadComposeIdentity()
            is ChatListEffect.CreateDirectMessageChannel -> createDirectMessageChannel(effect)
            is ChatListEffect.ArchivePrivateMessage -> archive(effect)
            is ChatListEffect.OpenChannel -> dependencies.openChannel(effect.channel)
            is ChatListEffect.OpenPrivateMessage ->
                dependencies.openPrivateMessage(effect.message)
        }
    }

    private fun loadChannels() {
        channelsJob?.cancel()
        channelsGeneration += 1
        val token = channelsGeneration
        channelsJob = scope.launch {
            dependencies.loadChannels().fold(
                onSuccess = { channels ->
                    if (token != channelsGeneration) return@launch
                    dispatch(ChatListEvent.ChannelsLoaded(channels))
                },
                onFailure = { error ->
                    if (token != channelsGeneration) return@launch
                    dispatch(
                        ChatListEvent.ChannelsFailed(
                            error.message ?: "读取聊天频道失败",
                        ),
                    )
                },
            )
        }
    }

    private fun searchChannels(filter: String?) {
        browseJob?.cancel()
        browseGeneration += 1
        val token = browseGeneration
        browseJob = scope.launch {
            dependencies.browseChannels(filter).fold(
                onSuccess = { channels ->
                    if (token != browseGeneration) return@launch
                    dispatch(ChatListEvent.BrowseLoaded(channels))
                },
                onFailure = { error ->
                    if (token != browseGeneration) return@launch
                    dispatch(ChatListEvent.BrowseFailed(error.message ?: "浏览频道失败"))
                },
            )
        }
    }

    private fun join(channelId: String) {
        if (joinJobs.containsKey(channelId)) return
        joinJobs[channelId] = scope.launch {
            dependencies.join(channelId).fold(
                onSuccess = { dispatch(ChatListEvent.Joined(channelId)) },
                onFailure = {
                    dispatch(
                        ChatListEvent.JoinFailed(channelId, it.message ?: "加入失败"),
                    )
                },
            )
            joinJobs.remove(channelId)
        }
    }

    private fun leave(channelId: String) {
        if (leaveJobs.containsKey(channelId)) return
        leaveJobs[channelId] = scope.launch {
            dependencies.leave(channelId).fold(
                onSuccess = { dispatch(ChatListEvent.Left(channelId)) },
                onFailure = {
                    dispatch(
                        ChatListEvent.LeaveFailed(channelId, it.message ?: "退出失败"),
                    )
                },
            )
            leaveJobs.remove(channelId)
        }
    }

    private fun loadPrivateMessages(
        folder: ChatPmFolder,
        anchor: PageAnchor,
        append: Boolean,
    ) {
        if (append) {
            // The page stays visible while the next page loads; do not cancel the
            // in-flight page with a new generation, the reducer guards duplicates.
            pmJob = scope.launch {
                dependencies.loadPrivateMessages(folder, anchor).fold(
                    onSuccess = { loaded ->
                        dispatch(
                            ChatListEvent.PrivateMessagesLoaded(
                                folder = folder,
                                items = loaded.items,
                                nextToken = loaded.nextToken,
                                append = true,
                            ),
                        )
                    },
                    onFailure = {
                        dispatch(
                            ChatListEvent.PrivateMessagesFailed(
                                folder = folder,
                                message = it.message ?: "加载站内信失败",
                                append = true,
                                staleToken = it.isStaleToken(),
                            ),
                        )
                    },
                )
            }
            return
        }
        pmJob?.cancel()
        pmGeneration += 1
        val token = pmGeneration
        pmJob = scope.launch {
            dependencies.loadPrivateMessages(folder, anchor).fold(
                onSuccess = { loaded ->
                    if (token != pmGeneration) return@launch
                    dispatch(
                        ChatListEvent.PrivateMessagesLoaded(
                            folder = folder,
                            items = loaded.items,
                            nextToken = loaded.nextToken,
                            append = false,
                        ),
                    )
                },
                onFailure = { error ->
                    if (token != pmGeneration) return@launch
                    dispatch(
                        ChatListEvent.PrivateMessagesFailed(
                            folder = folder,
                            message = error.message ?: "加载站内信失败",
                            append = false,
                            staleToken = error.isStaleToken(),
                        ),
                    )
                },
            )
        }
    }

    private fun loadComposeIdentity() {
        scope.launch {
            dispatch(
                ChatListEvent.ComposeIdentityLoaded(
                    dependencies.currentUsername()?.takeIf(String::isNotBlank),
                ),
            )
        }
    }

    private fun compose(effect: ChatListEffect.ComposePrivateMessage) {
        composeJob?.cancel()
        composeJob = scope.launch {
            dependencies.composePrivateMessage(
                recipients = effect.recipients,
                title = effect.title,
                body = effect.body,
                draftKey = effect.draftKey,
            ).fold(
                onSuccess = { dispatch(ChatListEvent.ComposeSettled(it)) },
                onFailure = {
                    dispatch(ChatListEvent.ComposeFailed(it.message ?: "发送私信失败"))
                },
            )
        }
    }

    private fun createDirectMessageChannel(effect: ChatListEffect.CreateDirectMessageChannel) {
        newChatJob?.cancel()
        newChatJob = scope.launch {
            dependencies.createDirectMessageChannel(effect.usernames, effect.name).fold(
                onSuccess = { dispatch(ChatListEvent.NewChatCreated(it)) },
                onFailure = {
                    dispatch(ChatListEvent.NewChatFailed(it.message ?: "创建会话失败"))
                },
            )
        }
    }

    private fun archive(effect: ChatListEffect.ArchivePrivateMessage) {
        archiveJob?.cancel()
        archiveJob = scope.launch {
            dependencies.archivePrivateMessage(effect.topicId, effect.archive).fold(
                onSuccess = { dispatch(ChatListEvent.Archived(effect.topicId)) },
                onFailure = {
                    dispatch(
                        ChatListEvent.ArchiveFailed(
                            topicId = effect.topicId,
                            message = it.message ?: "归档失败",
                        ),
                    )
                },
            )
        }
    }
}

/** Decode failure and a query mismatch both mean "restart", never "reuse". */
private fun Throwable.isStaleToken(): Boolean =
    this is StalePageToken || this is InvalidPageToken
