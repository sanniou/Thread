package ai.saniou.thread.v2.chat

/**
 * Pure chat-list reducer. Tab switching, local channel filtering, browse results,
 * mailbox paging bookkeeping and every dialog transition are data-only; the store
 * is the only place that talks to the port.
 */
object ChatListReducerV2 {

    fun reduce(state: ChatListStateV2, event: ChatListEventV2): ChatListReductionV2 =
        when (event) {
            ChatListEventV2.Start -> onStart(state)
            ChatListEventV2.Refresh -> onRefresh(state)
            ChatListEventV2.Retry -> onRetry(state)
            is ChatListEventV2.ChannelsLoaded -> onChannelsLoaded(state, event)
            is ChatListEventV2.ChannelsFailed -> onChannelsFailed(state, event)
            is ChatListEventV2.SelectTab -> onSelectTab(state, event)
            is ChatListEventV2.QueryChanged -> state.copy(query = event.value).reduction()
            ChatListEventV2.SearchSubmitted -> onSearchSubmitted(state)
            ChatListEventV2.ClearQuery -> state.copy(query = "").reduction()
            ChatListEventV2.ToggleBrowse -> onToggleBrowse(state)
            ChatListEventV2.DismissBrowse -> state.copy(
                browseOpen = false,
                browseLoading = false,
                browseError = null,
            ).reduction()

            is ChatListEventV2.BrowseLoaded -> onBrowseLoaded(state, event)
            is ChatListEventV2.BrowseFailed -> state.copy(
                browseLoading = false,
                browseError = event.message,
            ).reduction()

            is ChatListEventV2.JoinChannel -> onJoinChannel(state, event)
            is ChatListEventV2.Joined -> onJoined(state, event)
            is ChatListEventV2.JoinFailed -> onJoinFailed(state, event)
            is ChatListEventV2.LeaveChannel -> onLeaveChannel(state, event)
            ChatListEventV2.CancelLeave -> state.copy(pendingLeaveId = null).reduction()
            ChatListEventV2.ConfirmLeave -> onConfirmLeave(state)
            is ChatListEventV2.Left -> onLeft(state, event)
            is ChatListEventV2.LeaveFailed -> state.copy(
                leavingIds = state.leavingIds - event.channelId,
                bannerMessage = "退出频道失败：${event.message}",
                bannerIsError = true,
            ).reduction()

            is ChatListEventV2.SelectPmFolder -> onSelectPmFolder(state, event)
            is ChatListEventV2.PrivateMessagesLoaded -> onPrivateMessagesLoaded(state, event)
            is ChatListEventV2.PrivateMessagesFailed -> onPrivateMessagesFailed(state, event)
            ChatListEventV2.LoadMorePrivateMessages -> onLoadMorePrivateMessages(state)
            ChatListEventV2.ShowCompose -> onShowCompose(state)
            is ChatListEventV2.ComposeRecipientsChanged -> state.updateCompose {
                copy(recipients = event.value)
            }
            is ChatListEventV2.ComposeTitleChanged -> state.updateCompose {
                copy(title = event.value)
            }
            is ChatListEventV2.ComposeBodyChanged -> state.updateCompose {
                copy(body = event.value)
            }
            ChatListEventV2.DismissCompose -> onDismissCompose(state)
            ChatListEventV2.SubmitCompose -> onSubmitCompose(state)
            is ChatListEventV2.ComposeSettled -> onComposeSettled(state)
            is ChatListEventV2.ComposeFailed -> onComposeFailed(state, event)
            is ChatListEventV2.RequestArchive -> onRequestArchive(state, event)
            ChatListEventV2.CancelArchive -> state.copy(pendingArchiveId = null).reduction()
            ChatListEventV2.ConfirmArchive -> onConfirmArchive(state)
            is ChatListEventV2.Archived -> onArchived(state, event)
            is ChatListEventV2.ArchiveFailed -> state.copy(
                archiving = false,
                bannerMessage = "归档操作失败：${event.message}",
                bannerIsError = true,
            ).reduction()

            is ChatListEventV2.OpenChannel -> onOpenChannel(state, event)
            is ChatListEventV2.OpenPrivateMessage -> onOpenPrivateMessage(state, event)
            ChatListEventV2.DismissBanner -> state.copy(
                bannerMessage = null,
                bannerIsError = false,
            ).reduction()
        }

    private fun onStart(state: ChatListStateV2): ChatListReductionV2 = state.copy(
        phase = if (state.channels.isEmpty()) ChatListPhaseV2.Loading else ChatListPhaseV2.Ready,
        errorMessage = null,
    ).reduction(ChatListEffectV2.LoadChannels)

    private fun onRefresh(state: ChatListStateV2): ChatListReductionV2 {
        val effects = buildList {
            add(ChatListEffectV2.LoadChannels)
            if (state.tab == ChatListTabV2.PrivateMessages) {
                add(
                    ChatListEffectV2.LoadPrivateMessages(
                        folder = state.pmFolder,
                        page = 0,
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

    private fun onRetry(state: ChatListStateV2): ChatListReductionV2 {
        val effects = buildList {
            add(ChatListEffectV2.LoadChannels)
            if (state.tab == ChatListTabV2.PrivateMessages) {
                add(
                    ChatListEffectV2.LoadPrivateMessages(
                        folder = state.pmFolder,
                        page = 0,
                        append = false,
                    ),
                )
            }
        }
        return state.copy(
            phase = if (state.channels.isEmpty()) ChatListPhaseV2.Loading else ChatListPhaseV2.Ready,
            errorMessage = null,
            refreshing = false,
            bannerMessage = null,
            bannerIsError = false,
            pmPhase = if (state.tab == ChatListTabV2.PrivateMessages) {
                ChatListPhaseV2.Loading
            } else {
                state.pmPhase
            },
        ).reduction(*effects.toTypedArray())
    }

    private fun onChannelsLoaded(
        state: ChatListStateV2,
        event: ChatListEventV2.ChannelsLoaded,
    ): ChatListReductionV2 = state.copy(
        channels = event.channels.distinctBy { it.id },
        phase = ChatListPhaseV2.Ready,
        errorMessage = null,
        refreshing = false,
    ).reduction()

    private fun onChannelsFailed(
        state: ChatListStateV2,
        event: ChatListEventV2.ChannelsFailed,
    ): ChatListReductionV2 = state.copy(
        phase = if (state.channels.isEmpty()) ChatListPhaseV2.Error else ChatListPhaseV2.Ready,
        errorMessage = event.message.takeIf { state.channels.isEmpty() },
        refreshing = false,
        bannerMessage = event.message.takeIf { state.channels.isNotEmpty() },
        bannerIsError = state.channels.isNotEmpty(),
    ).reduction()

    private fun onSelectTab(
        state: ChatListStateV2,
        event: ChatListEventV2.SelectTab,
    ): ChatListReductionV2 {
        if (event.tab == ChatListTabV2.PrivateMessages && !state.privateMessagesSupported) {
            return state.reduction()
        }
        if (state.tab == event.tab) return state.reduction()
        val effects = if (
            event.tab == ChatListTabV2.PrivateMessages && state.pmNeedsLoad
        ) {
            arrayOf<ChatListEffectV2>(
                ChatListEffectV2.LoadPrivateMessages(
                    folder = state.pmFolder,
                    page = 0,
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

    private fun onSearchSubmitted(state: ChatListStateV2): ChatListReductionV2 {
        if (!state.browseOpen) {
            // The channel tab filters the already-loaded getChannels window; a
            // server search only exists through the browse panel.
            return state.reduction()
        }
        return state.copy(
            browseLoading = true,
            browseError = null,
        ).reduction(ChatListEffectV2.SearchChannels(state.query.trim().ifBlank { null }))
    }

    private fun onToggleBrowse(state: ChatListStateV2): ChatListReductionV2 {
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
        ).reduction(ChatListEffectV2.SearchChannels(state.query.trim().ifBlank { null }))
    }

    private fun onBrowseLoaded(
        state: ChatListStateV2,
        event: ChatListEventV2.BrowseLoaded,
    ): ChatListReductionV2 = state.copy(
        browseLoading = false,
        browseResults = event.channels.distinctBy { it.id },
        browseError = null,
    ).reduction()

    private fun onJoinChannel(
        state: ChatListStateV2,
        event: ChatListEventV2.JoinChannel,
    ): ChatListReductionV2 {
        val id = event.channelId
        if (state.channel(id) == null) return state.reduction()
        if (id in state.joiningIds || id in state.loadedChannelIds) return state.reduction()
        return state.copy(
            joiningIds = state.joiningIds + id,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(ChatListEffectV2.JoinChannel(id))
    }

    private fun onJoined(
        state: ChatListStateV2,
        event: ChatListEventV2.Joined,
    ): ChatListReductionV2 {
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
        state: ChatListStateV2,
        event: ChatListEventV2.JoinFailed,
    ): ChatListReductionV2 = state.copy(
        joiningIds = state.joiningIds - event.channelId,
        bannerMessage = "加入频道失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onLeaveChannel(
        state: ChatListStateV2,
        event: ChatListEventV2.LeaveChannel,
    ): ChatListReductionV2 {
        if (state.leavingIds.contains(event.channelId)) return state.reduction()
        if (state.channels.none { it.id == event.channelId }) return state.reduction()
        return state.copy(pendingLeaveId = event.channelId).reduction()
    }

    private fun onConfirmLeave(state: ChatListStateV2): ChatListReductionV2 {
        val id = state.pendingLeaveId ?: return state.reduction()
        if (id in state.leavingIds) return state.reduction()
        return state.copy(
            leavingIds = state.leavingIds + id,
            pendingLeaveId = null,
        ).reduction(ChatListEffectV2.LeaveChannel(id))
    }

    private fun onLeft(
        state: ChatListStateV2,
        event: ChatListEventV2.Left,
    ): ChatListReductionV2 = state.copy(
        channels = state.channels.filterNot { it.id == event.channelId },
        joinedIds = state.joinedIds - event.channelId,
        leavingIds = state.leavingIds - event.channelId,
        bannerMessage = "已退出频道",
        bannerIsError = false,
    ).reduction()

    private fun onSelectPmFolder(
        state: ChatListStateV2,
        event: ChatListEventV2.SelectPmFolder,
    ): ChatListReductionV2 {
        if (state.pmFolder == event.folder && !state.pmNeedsLoad) return state.reduction()
        return state.copy(
            pmFolder = event.folder,
            pmItems = emptyList(),
            pmPhase = ChatListPhaseV2.Loading,
            pmError = null,
            pmPage = 0,
            pmHasMore = false,
            pmLoadingMore = false,
        ).reduction(
            ChatListEffectV2.LoadPrivateMessages(
                folder = event.folder,
                page = 0,
                append = false,
            ),
        )
    }

    private fun onPrivateMessagesLoaded(
        state: ChatListStateV2,
        event: ChatListEventV2.PrivateMessagesLoaded,
    ): ChatListReductionV2 {
        if (event.folder != state.pmFolder) return state.reduction()
        val items = if (event.append) {
            (state.pmItems + event.items).distinctBy { it.topicId }
        } else {
            event.items.distinctBy { it.topicId }
        }
        return state.copy(
            pmItems = items,
            pmPhase = ChatListPhaseV2.Ready,
            pmError = null,
            pmPage = event.page,
            pmHasMore = event.hasMore,
            pmLoadingMore = false,
        ).reduction()
    }

    private fun onPrivateMessagesFailed(
        state: ChatListStateV2,
        event: ChatListEventV2.PrivateMessagesFailed,
    ): ChatListReductionV2 {
        if (event.folder != state.pmFolder) return state.reduction()
        if (event.append) {
            return state.copy(
                pmLoadingMore = false,
                bannerMessage = event.message,
                bannerIsError = true,
            ).reduction()
        }
        val empty = state.pmItems.isEmpty()
        return state.copy(
            pmPhase = if (empty) ChatListPhaseV2.Error else ChatListPhaseV2.Ready,
            pmError = event.message.takeIf { empty },
            pmLoadingMore = false,
            bannerMessage = event.message.takeIf { !empty },
            bannerIsError = !empty,
        ).reduction()
    }

    private fun onLoadMorePrivateMessages(state: ChatListStateV2): ChatListReductionV2 {
        if (!state.pmHasMore || state.pmLoadingMore) return state.reduction()
        return state.copy(pmLoadingMore = true).reduction(
            ChatListEffectV2.LoadPrivateMessages(
                folder = state.pmFolder,
                page = state.pmPage + 1,
                append = true,
            ),
        )
    }

    private fun onShowCompose(state: ChatListStateV2): ChatListReductionV2 {
        if (!state.privateMessagesSupported) return state.reduction()
        if (state.pmCompose != null) return state.reduction()
        return state.copy(
            pmCompose = ChatComposeDialogV2(),
            pendingArchiveId = null,
        ).reduction()
    }

    private fun onDismissCompose(state: ChatListStateV2): ChatListReductionV2 {
        val dialog = state.pmCompose ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        return state.copy(pmCompose = null).reduction()
    }

    private fun onSubmitCompose(state: ChatListStateV2): ChatListReductionV2 {
        val dialog = state.pmCompose ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        val error = when {
            dialog.recipientList.isEmpty() -> "请填写至少一位收件人"
            dialog.title.isBlank() -> "请填写私信标题"
            dialog.body.isBlank() -> "请填写私信内容"
            else -> null
        }
        if (error != null) {
            return state.copy(pmCompose = dialog.copy(error = error)).reduction()
        }
        val next = dialog.copy(
            recipients = dialog.recipientList.joinToString(", "),
            title = dialog.title.trim(),
            body = dialog.body.trim(),
            error = null,
            saving = true,
        )
        return state.copy(pmCompose = next).reduction(
            ChatListEffectV2.ComposePrivateMessage(
                recipients = next.recipientList,
                title = next.title,
                body = next.body,
            ),
        )
    }

    private fun onComposeSettled(state: ChatListStateV2): ChatListReductionV2 = state.copy(
        pmCompose = null,
        tab = ChatListTabV2.PrivateMessages,
        pmFolder = ChatPmFolderV2.Inbox,
        pmItems = emptyList(),
        pmPhase = ChatListPhaseV2.Loading,
        pmError = null,
        pmPage = 0,
        pmHasMore = false,
        pmLoadingMore = false,
        bannerMessage = "私信已发送",
        bannerIsError = false,
    ).reduction(
        ChatListEffectV2.LoadPrivateMessages(
            folder = ChatPmFolderV2.Inbox,
            page = 0,
            append = false,
        ),
    )

    private fun onComposeFailed(
        state: ChatListStateV2,
        event: ChatListEventV2.ComposeFailed,
    ): ChatListReductionV2 {
        val dialog = state.pmCompose ?: return state.reduction()
        return state.copy(pmCompose = dialog.copy(saving = false, error = event.message))
            .reduction()
    }

    private fun onRequestArchive(
        state: ChatListStateV2,
        event: ChatListEventV2.RequestArchive,
    ): ChatListReductionV2 {
        if (state.archiving) return state.reduction()
        if (state.pmItems.none { it.topicId == event.topicId }) return state.reduction()
        return state.copy(pendingArchiveId = event.topicId, pmCompose = null).reduction()
    }

    private fun onConfirmArchive(state: ChatListStateV2): ChatListReductionV2 {
        val id = state.pendingArchiveId ?: return state.reduction()
        if (state.archiving) return state.reduction()
        return state.copy(archiving = true).reduction(
            ChatListEffectV2.ArchivePrivateMessage(
                topicId = id,
                archive = state.pmFolder != ChatPmFolderV2.Archive,
            ),
        )
    }

    private fun onArchived(
        state: ChatListStateV2,
        event: ChatListEventV2.Archived,
    ): ChatListReductionV2 = state.copy(
        pmItems = state.pmItems.filterNot { it.topicId == event.topicId },
        pendingArchiveId = null,
        archiving = false,
        bannerMessage = if (state.pmFolder == ChatPmFolderV2.Archive) {
            "已移回收件箱"
        } else {
            "已归档"
        },
        bannerIsError = false,
    ).reduction()

    private fun onOpenChannel(
        state: ChatListStateV2,
        event: ChatListEventV2.OpenChannel,
    ): ChatListReductionV2 {
        val channel = state.channel(event.channelId) ?: return state.reduction()
        return state.reduction(ChatListEffectV2.OpenChannel(channel))
    }

    private fun onOpenPrivateMessage(
        state: ChatListStateV2,
        event: ChatListEventV2.OpenPrivateMessage,
    ): ChatListReductionV2 {
        val message = state.pmItems.firstOrNull { it.topicId == event.topicId }
            ?: return state.reduction()
        return state.reduction(ChatListEffectV2.OpenPrivateMessage(message))
    }

    private fun ChatListStateV2.updateCompose(
        transform: ChatComposeDialogV2.() -> ChatComposeDialogV2,
    ): ChatListReductionV2 {
        val dialog = pmCompose ?: return reduction()
        if (dialog.saving) return reduction()
        return copy(pmCompose = dialog.transform().copy(error = null)).reduction()
    }

    private fun ChatListStateV2.reduction(
        vararg effects: ChatListEffectV2,
    ): ChatListReductionV2 = ChatListReductionV2(this, effects.toList())
}
