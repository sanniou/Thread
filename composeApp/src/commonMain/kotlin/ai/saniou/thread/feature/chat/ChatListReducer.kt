package ai.saniou.thread.feature.chat

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure chat-list reducer. Tab switching, local channel filtering, browse results,
 * mailbox paging bookkeeping and every dialog transition are data-only; the store
 * is the only place that talks to the port.
 */
object ChatListReducer {

    fun reduce(state: ChatListState, event: ChatListEvent): ChatListReduction =
        when (event) {
            ChatListEvent.Start -> onStart(state)
            ChatListEvent.Refresh -> onRefresh(state)
            ChatListEvent.Retry -> onRetry(state)
            is ChatListEvent.ChannelsLoaded -> onChannelsLoaded(state, event)
            is ChatListEvent.ChannelsFailed -> onChannelsFailed(state, event)
            is ChatListEvent.SelectTab -> onSelectTab(state, event)
            is ChatListEvent.QueryChanged -> state.copy(query = event.value).reduction()
            ChatListEvent.SearchSubmitted -> onSearchSubmitted(state)
            ChatListEvent.ClearQuery -> state.copy(query = "").reduction()
            ChatListEvent.ToggleBrowse -> onToggleBrowse(state)
            ChatListEvent.DismissBrowse -> state.copy(
                browseOpen = false,
                browseLoading = false,
                browseError = null,
            ).reduction()

            is ChatListEvent.BrowseLoaded -> onBrowseLoaded(state, event)
            is ChatListEvent.BrowseFailed -> state.copy(
                browseLoading = false,
                browseError = event.message,
            ).reduction()

            is ChatListEvent.JoinChannel -> onJoinChannel(state, event)
            is ChatListEvent.Joined -> onJoined(state, event)
            is ChatListEvent.JoinFailed -> onJoinFailed(state, event)
            is ChatListEvent.LeaveChannel -> onLeaveChannel(state, event)
            ChatListEvent.CancelLeave -> state.copy(pendingLeaveId = null).reduction()
            ChatListEvent.ConfirmLeave -> onConfirmLeave(state)
            is ChatListEvent.Left -> onLeft(state, event)
            is ChatListEvent.LeaveFailed -> state.copy(
                leavingIds = state.leavingIds - event.channelId,
                bannerMessage = "退出频道失败：${event.message}",
                bannerIsError = true,
            ).reduction()

            is ChatListEvent.SelectPmFolder -> ChatListPmReducer.onSelectPmFolder(state, event)
            is ChatListEvent.PrivateMessagesLoaded -> ChatListPmReducer.onPrivateMessagesLoaded(state, event)
            is ChatListEvent.PrivateMessagesFailed -> ChatListPmReducer.onPrivateMessagesFailed(state, event)
            ChatListEvent.LoadMorePrivateMessages -> ChatListPmReducer.onLoadMorePrivateMessages(state)
            ChatListEvent.ShowCompose -> ChatComposeReducer.onShowCompose(state)
            is ChatListEvent.ComposeIdentityLoaded -> state.copy(
                selfUsername = event.username,
                pmCompose = state.pmCompose?.copy(selfUsername = event.username),
            ).reduction()

            is ChatListEvent.ComposeRecipientRemoved ->
                ChatComposeReducer.onRecipientRemoved(state, event)
            is ChatListEvent.ComposeRecipientsChanged -> state.updateCompose {
                copy(recipients = event.value)
            }
            is ChatListEvent.ComposeTitleChanged -> state.updateCompose {
                copy(title = event.value)
            }
            is ChatListEvent.ComposeBodyChanged -> state.updateCompose {
                copy(body = event.value)
            }
            ChatListEvent.DismissCompose -> ChatComposeReducer.onDismissCompose(state)
            ChatListEvent.SubmitCompose -> ChatComposeReducer.onSubmitCompose(state)
            is ChatListEvent.ComposeSettled -> ChatComposeReducer.onComposeSettled(state)
            is ChatListEvent.ComposeFailed -> ChatComposeReducer.onComposeFailed(state, event)
            ChatListEvent.ShowNewChat -> ChatNewChatReducer.onShow(state)
            ChatListEvent.DismissNewChat -> ChatNewChatReducer.onDismiss(state)
            is ChatListEvent.NewChatRecipientsChanged ->
                ChatNewChatReducer.onRecipientsChanged(state, event)
            is ChatListEvent.NewChatNameChanged -> ChatNewChatReducer.onNameChanged(state, event)
            ChatListEvent.SubmitNewChat -> ChatNewChatReducer.onSubmit(state)
            is ChatListEvent.NewChatCreated -> ChatNewChatReducer.onCreated(state, event)
            is ChatListEvent.NewChatFailed -> ChatNewChatReducer.onFailed(state, event)
            is ChatListEvent.RequestArchive -> ChatListPmReducer.onRequestArchive(state, event)
            ChatListEvent.CancelArchive -> state.copy(pendingArchiveId = null).reduction()
            ChatListEvent.ConfirmArchive -> ChatListPmReducer.onConfirmArchive(state)
            is ChatListEvent.Archived -> ChatListPmReducer.onArchived(state, event)
            is ChatListEvent.ArchiveFailed -> state.copy(
                archiving = false,
                bannerMessage = "归档操作失败：${event.message}",
                bannerIsError = true,
            ).reduction()

            is ChatListEvent.OpenChannel -> onOpenChannel(state, event)
            is ChatListEvent.OpenPrivateMessage -> onOpenPrivateMessage(state, event)
            ChatListEvent.DismissBanner -> state.copy(
                bannerMessage = null,
                bannerIsError = false,
            ).reduction()
        }

    private fun onStart(state: ChatListState): ChatListReduction = state.copy(
        phase = if (state.channels.isEmpty()) ChatListPhase.Loading else ChatListPhase.Ready,
        errorMessage = null,
    ).reduction(
        ChatListEffect.LoadChannels,
        ChatListEffect.LoadComposeIdentity,
    )

    private fun onRefresh(state: ChatListState): ChatListReduction {
        val effects = buildList {
            add(ChatListEffect.LoadChannels)
            if (state.tab == ChatListTab.PrivateMessages) {
                add(
                    ChatListEffect.LoadPrivateMessages(
                        folder = state.pmFolder,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )
            }
        }
        return state.copy(
            refreshing = true,
            errorMessage = null,
            pmError = null,
        ).reduction(*effects.toTypedArray())
    }

    private fun onRetry(state: ChatListState): ChatListReduction {
        val effects = buildList {
            add(ChatListEffect.LoadChannels)
            if (state.tab == ChatListTab.PrivateMessages) {
                add(
                    ChatListEffect.LoadPrivateMessages(
                        folder = state.pmFolder,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )
            }
        }
        return state.copy(
            phase = if (state.channels.isEmpty()) ChatListPhase.Loading else ChatListPhase.Ready,
            errorMessage = null,
            refreshing = false,
            bannerMessage = null,
            bannerIsError = false,
            pmPhase = if (state.tab == ChatListTab.PrivateMessages) {
                ChatListPhase.Loading
            } else {
                state.pmPhase
            },
        ).reduction(*effects.toTypedArray())
    }

    private fun onChannelsLoaded(
        state: ChatListState,
        event: ChatListEvent.ChannelsLoaded,
    ): ChatListReduction {
        val channels = event.channels.distinctBy { it.id }
        val opened = state.pendingOpenChannelId?.let { id -> channels.firstOrNull { it.id == id } }
        val next = state.copy(
            channels = channels,
            phase = ChatListPhase.Ready,
            errorMessage = null,
            refreshing = false,
            pendingOpenChannelId = state.pendingOpenChannelId.takeIf { opened == null },
        )
        return ChatListReduction(
            state = next,
            effects = listOfNotNull(opened?.let { ChatListEffect.OpenChannel(it) }),
        )
    }

    private fun onChannelsFailed(
        state: ChatListState,
        event: ChatListEvent.ChannelsFailed,
    ): ChatListReduction = state.copy(
        phase = if (state.channels.isEmpty()) ChatListPhase.Error else ChatListPhase.Ready,
        errorMessage = event.message.takeIf { state.channels.isEmpty() },
        refreshing = false,
        bannerMessage = event.message.takeIf { state.channels.isNotEmpty() },
        bannerIsError = state.channels.isNotEmpty(),
    ).reduction()

    private fun onSelectTab(
        state: ChatListState,
        event: ChatListEvent.SelectTab,
    ): ChatListReduction {
        if (event.tab == ChatListTab.PrivateMessages && !state.privateMessagesSupported) {
            return state.reduction()
        }
        if (state.tab == event.tab) return state.reduction()
        val effects = if (
            event.tab == ChatListTab.PrivateMessages && state.pmNeedsLoad
        ) {
            arrayOf<ChatListEffect>(
                ChatListEffect.LoadPrivateMessages(
                    folder = state.pmFolder,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            )
        } else {
            emptyArray()
        }
        return state.copy(
            tab = event.tab,
            query = "",
            browseOpen = false,
            browseLoading = false,
            browseError = null,
        ).reduction(*effects)
    }

    private fun onSearchSubmitted(state: ChatListState): ChatListReduction {
        if (!state.browseOpen) {
            // The channel tab filters the already-loaded getChannels window; a
            // server search only exists through the browse panel.
            return state.reduction()
        }
        return state.copy(
            browseLoading = true,
            browseError = null,
        ).reduction(ChatListEffect.SearchChannels(state.query.trim().ifBlank { null }))
    }

    private fun onToggleBrowse(state: ChatListState): ChatListReduction {
        if (state.browseOpen) {
            return state.copy(
                browseOpen = false,
                browseLoading = false,
                browseError = null,
            ).reduction()
        }
        return state.copy(
            browseOpen = true,
            browseLoading = true,
            browseResults = emptyList(),
            browseError = null,
        ).reduction(ChatListEffect.SearchChannels(state.query.trim().ifBlank { null }))
    }

    private fun onBrowseLoaded(
        state: ChatListState,
        event: ChatListEvent.BrowseLoaded,
    ): ChatListReduction = state.copy(
        browseLoading = false,
        browseResults = event.channels.distinctBy { it.id },
        browseError = null,
    ).reduction()

    private fun onJoinChannel(
        state: ChatListState,
        event: ChatListEvent.JoinChannel,
    ): ChatListReduction {
        val id = event.channelId
        if (state.channel(id) == null) return state.reduction()
        if (id in state.joiningIds || id in state.loadedChannelIds) return state.reduction()
        return state.copy(
            joiningIds = state.joiningIds + id,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(ChatListEffect.JoinChannel(id))
    }

    private fun onJoined(
        state: ChatListState,
        event: ChatListEvent.Joined,
    ): ChatListReduction {
        val channel = state.browseResults.firstOrNull { it.id == event.channelId }
        val channels = if (channel != null && state.channels.none { it.id == channel.id }) {
            state.channels + channel.copy(unreadCount = 0, mentionCount = 0)
        } else {
            state.channels
        }
        return state.copy(
            channels = channels,
            joiningIds = state.joiningIds - event.channelId,
            joinedIds = state.joinedIds + event.channelId,
            bannerMessage = "已加入「${channel?.title ?: event.channelId}」",
            bannerIsError = false,
        ).reduction()
    }

    private fun onJoinFailed(
        state: ChatListState,
        event: ChatListEvent.JoinFailed,
    ): ChatListReduction = state.copy(
        joiningIds = state.joiningIds - event.channelId,
        bannerMessage = "加入频道失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onLeaveChannel(
        state: ChatListState,
        event: ChatListEvent.LeaveChannel,
    ): ChatListReduction {
        if (state.leavingIds.contains(event.channelId)) return state.reduction()
        if (state.channels.none { it.id == event.channelId }) return state.reduction()
        return state.copy(pendingLeaveId = event.channelId).reduction()
    }

    private fun onConfirmLeave(state: ChatListState): ChatListReduction {
        val id = state.pendingLeaveId ?: return state.reduction()
        if (id in state.leavingIds) return state.reduction()
        return state.copy(
            leavingIds = state.leavingIds + id,
            pendingLeaveId = null,
        ).reduction(ChatListEffect.LeaveChannel(id))
    }

    private fun onLeft(
        state: ChatListState,
        event: ChatListEvent.Left,
    ): ChatListReduction = state.copy(
        channels = state.channels.filterNot { it.id == event.channelId },
        joinedIds = state.joinedIds - event.channelId,
        leavingIds = state.leavingIds - event.channelId,
        bannerMessage = "已退出频道",
        bannerIsError = false,
    ).reduction()

    private fun onOpenChannel(
        state: ChatListState,
        event: ChatListEvent.OpenChannel,
    ): ChatListReduction {
        val channel = state.channel(event.channelId) ?: return state.reduction()
        return state.reduction(ChatListEffect.OpenChannel(channel))
    }

    private fun onOpenPrivateMessage(
        state: ChatListState,
        event: ChatListEvent.OpenPrivateMessage,
    ): ChatListReduction {
        val message = state.pmItems.firstOrNull { it.topicId == event.topicId }
            ?: return state.reduction()
        return state.reduction(ChatListEffect.OpenPrivateMessage(message))
    }
}

/** Shared result builder, also used by [ChatComposeReducer]. */
internal fun ChatListState.reduction(
    vararg effects: ChatListEffect,
): ChatListReduction = ChatListReduction(this, effects.toList())
