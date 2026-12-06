package ai.saniou.thread.v2.chat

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
 * Executes [ChatListEffectV2]s and owns the Chat list state.
 *
 * Generation tokens make a stale channel/browse/mailbox read lose to a newer
 * request (folder switches and retries are frequent); the reducer stays pure and
 * the store is the only place that touches the port.
 */
class ChatListStoreV2(
    private val dependencies: ChatListDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ChatListStateV2 = ChatListStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ChatListStateV2> = mutableState.asStateFlow()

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
        dispatch(ChatListEventV2.Start)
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

    fun dispatch(event: ChatListEventV2) {
        val reduction = ChatListReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ChatListEffectV2) {
        when (effect) {
            ChatListEffectV2.LoadChannels -> loadChannels()
            is ChatListEffectV2.SearchChannels -> searchChannels(effect.filter)
            is ChatListEffectV2.JoinChannel -> join(effect.channelId)
            is ChatListEffectV2.LeaveChannel -> leave(effect.channelId)
            is ChatListEffectV2.LoadPrivateMessages ->
                loadPrivateMessages(effect.folder, effect.anchor, effect.append)
            is ChatListEffectV2.ComposePrivateMessage -> compose(effect)
            ChatListEffectV2.LoadComposeIdentity -> loadComposeIdentity()
            is ChatListEffectV2.CreateDirectMessageChannel -> createDirectMessageChannel(effect)
            is ChatListEffectV2.ArchivePrivateMessage -> archive(effect)
            is ChatListEffectV2.OpenChannel -> dependencies.openChannel(effect.channel)
            is ChatListEffectV2.OpenPrivateMessage ->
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
                    dispatch(ChatListEventV2.ChannelsLoaded(channels))
                },
                onFailure = { error ->
                    if (token != channelsGeneration) return@launch
                    dispatch(
                        ChatListEventV2.ChannelsFailed(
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
                    dispatch(ChatListEventV2.BrowseLoaded(channels))
                },
                onFailure = { error ->
                    if (token != browseGeneration) return@launch
                    dispatch(ChatListEventV2.BrowseFailed(error.message ?: "浏览频道失败"))
                },
            )
        }
    }

    private fun join(channelId: String) {
        if (joinJobs.containsKey(channelId)) return
        joinJobs[channelId] = scope.launch {
            dependencies.join(channelId).fold(
                onSuccess = { dispatch(ChatListEventV2.Joined(channelId)) },
                onFailure = {
                    dispatch(
                        ChatListEventV2.JoinFailed(channelId, it.message ?: "加入失败"),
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
                onSuccess = { dispatch(ChatListEventV2.Left(channelId)) },
                onFailure = {
                    dispatch(
                        ChatListEventV2.LeaveFailed(channelId, it.message ?: "退出失败"),
                    )
                },
            )
            leaveJobs.remove(channelId)
        }
    }

    private fun loadPrivateMessages(
        folder: ChatPmFolderV2,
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
                            ChatListEventV2.PrivateMessagesLoaded(
                                folder = folder,
                                items = loaded.items,
                                nextToken = loaded.nextToken,
                                append = true,
                            ),
                        )
                    },
                    onFailure = {
                        dispatch(
                            ChatListEventV2.PrivateMessagesFailed(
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
                        ChatListEventV2.PrivateMessagesLoaded(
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
                        ChatListEventV2.PrivateMessagesFailed(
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
                ChatListEventV2.ComposeIdentityLoaded(
                    dependencies.currentUsername()?.takeIf(String::isNotBlank),
                ),
            )
        }
    }

    private fun compose(effect: ChatListEffectV2.ComposePrivateMessage) {
        composeJob?.cancel()
        composeJob = scope.launch {
            dependencies.composePrivateMessage(
                recipients = effect.recipients,
                title = effect.title,
                body = effect.body,
                draftKey = effect.draftKey,
            ).fold(
                onSuccess = { dispatch(ChatListEventV2.ComposeSettled(it)) },
                onFailure = {
                    dispatch(ChatListEventV2.ComposeFailed(it.message ?: "发送私信失败"))
                },
            )
        }
    }

    private fun createDirectMessageChannel(effect: ChatListEffectV2.CreateDirectMessageChannel) {
        newChatJob?.cancel()
        newChatJob = scope.launch {
            dependencies.createDirectMessageChannel(effect.usernames, effect.name).fold(
                onSuccess = { dispatch(ChatListEventV2.NewChatCreated(it)) },
                onFailure = {
                    dispatch(ChatListEventV2.NewChatFailed(it.message ?: "创建会话失败"))
                },
            )
        }
    }

    private fun archive(effect: ChatListEffectV2.ArchivePrivateMessage) {
        archiveJob?.cancel()
        archiveJob = scope.launch {
            dependencies.archivePrivateMessage(effect.topicId, effect.archive).fold(
                onSuccess = { dispatch(ChatListEventV2.Archived(effect.topicId)) },
                onFailure = {
                    dispatch(
                        ChatListEventV2.ArchiveFailed(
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
