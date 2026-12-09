package ai.saniou.thread.feature.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
object ChatConversationReducer {

    fun reduce(
        state: ChatConversationState,
        event: ChatConversationEvent,
    ): ChatConversationReduction = when (event) {
        ChatConversationEvent.Start -> onStart(state)
        ChatConversationEvent.Retry -> onRetry(state)
        is ChatConversationEvent.ChannelLoaded -> onChannelLoaded(state, event)
        is ChatConversationEvent.ChannelFailed -> onChannelFailed(state, event)
        is ChatConversationEvent.MessagesLoaded -> onMessagesLoaded(state, event)
        is ChatConversationEvent.MessagesFailed -> onMessagesFailed(state, event)
        ChatConversationEvent.LoadPast -> onLoadPast(state)
        ChatConversationEvent.LoadFuture -> onLoadFuture(state)
        ChatConversationEvent.JumpToLastRead -> onJumpToLastRead(state)
        is ChatConversationEvent.JumpToMessage -> onJumpToMessage(state, event)
        is ChatConversationEvent.ComposerChanged -> onComposerChanged(state, event)
        ChatConversationEvent.ClearThreadTarget -> onClearThreadTarget(state)
        ChatConversationEvent.PickAttachment -> onPickAttachment(state)
        is ChatConversationEvent.AttachmentChosen -> onAttachmentChosen(state, event)
        is ChatConversationEvent.AttachmentUploadProgress ->
            onAttachmentUploadProgress(state, event)
        is ChatConversationEvent.AttachmentUploaded -> onAttachmentUploaded(state, event)
        is ChatConversationEvent.AttachmentUploadFailed ->
            onAttachmentUploadFailed(state, event)
        is ChatConversationEvent.RemoveAttachment -> onRemoveAttachment(state, event)
        is ChatConversationEvent.AttachmentPickFailed ->
            onAttachmentPickFailed(state, event)
        is ChatConversationEvent.TypingUsersLoaded ->
            state.copy(typingUsers = event.usernames.distinct()).reduction()
        is ChatConversationEvent.StartEdit -> onStartEdit(state, event)
        ChatConversationEvent.CancelEdit -> onCancelEdit(state)
        ChatConversationEvent.Send -> onSend(state)
        is ChatConversationEvent.SendSucceeded -> onSendSucceeded(state, event)
        is ChatConversationEvent.SendFailed -> onSendFailed(state, event)
        ChatConversationEvent.RetryFailedSend -> onRetryFailedSend(state)
        ChatConversationEvent.DiscardFailedSend -> state.copy(
            composer = state.composer.copy(failed = null),
        ).reduction()

        is ChatConversationEvent.EditSucceeded -> onEditSucceeded(state, event)
        is ChatConversationEvent.EditFailed -> onEditFailed(state, event)
        is ChatConversationEvent.DraftLoaded -> onDraftLoaded(state, event)
        is ChatConversationEvent.ThreadDraftLoaded -> onThreadDraftLoaded(state, event)
        is ChatConversationEvent.DraftFailed -> state.copy(draftLoaded = true).reduction()
        is ChatConversationEvent.SetNotificationLevel -> onSetNotificationLevel(state, event)
        is ChatConversationEvent.NotificationLevelFailed ->
            onNotificationLevelFailed(state, event)

        ChatConversationEvent.ToggleThreadPanel -> onToggleThreadPanel(state)
        ChatConversationEvent.ReloadThreads -> onReloadThreads(state)
        is ChatConversationEvent.ThreadsLoaded -> onThreadsLoaded(state, event)
        is ChatConversationEvent.ThreadsFailed -> state.copy(
            threadsLoading = false,
            threadsError = event.message,
        ).reduction()

        is ChatConversationEvent.ReplyInThread -> onReplyInThread(state, event)
        is ChatConversationEvent.OpenThread -> onOpenThread(state, event)
        ChatConversationEvent.CloseThread -> onCloseThread(state)
        is ChatConversationEvent.ThreadMessagesLoaded -> onThreadMessagesLoaded(state, event)
        is ChatConversationEvent.ThreadMessagesFailed -> onThreadMessagesFailed(state, event)
        is ChatConversationEvent.MarkThreadRead -> onMarkThreadRead(state, event)
        is ChatConversationEvent.ThreadReadSettled -> onThreadReadSettled(state, event)
        is ChatConversationEvent.ThreadReadFailed -> onThreadReadFailed(state, event)
        ChatConversationEvent.TogglePins -> onTogglePins(state)
        ChatConversationEvent.ReloadPins -> onReloadPins(state)
        is ChatConversationEvent.PinsLoaded -> state.copy(
            pins = event.pins.distinctBy { it.message.id },
            pinsLoading = false,
            pinsError = null,
        ).reduction()

        is ChatConversationEvent.PinsFailed -> state.copy(
            pinsLoading = false,
            pinsError = event.message,
        ).reduction()

        is ChatConversationEvent.TogglePin -> onTogglePin(state, event)
        is ChatConversationEvent.PinSettled -> onPinSettled(state, event)
        is ChatConversationEvent.PinFailed -> onPinFailed(state, event)
        ChatConversationEvent.ToggleMembers -> onToggleMembers(state)
        is ChatConversationEvent.MembersQueryChanged ->
            state.copy(membersQuery = event.value).reduction()

        ChatConversationEvent.SubmitMembersQuery -> onSubmitMembersQuery(state)
        is ChatConversationEvent.MembersLoaded -> state.copy(
            members = event.members,
            membersLoading = false,
            membersError = null,
            membersSearched = true,
        ).reduction()

        is ChatConversationEvent.MembersFailed -> state.copy(
            membersLoading = false,
            membersError = event.message,
            membersSearched = true,
        ).reduction()

        ChatConversationEvent.ToggleAddMembers -> onToggleAddMembers(state)
        is ChatConversationEvent.AddMembersTextChanged -> state.copy(
            memberActions = state.memberActions.copy(
                addText = event.value,
                error = null,
            ),
        ).reduction()

        ChatConversationEvent.SubmitAddMembers -> onSubmitAddMembers(state)
        is ChatConversationEvent.MembersAdded -> onMembersAdded(state, event)
        is ChatConversationEvent.MembersAddFailed -> onMembersAddFailed(state, event)
        is ChatConversationEvent.RequestRemoveMember -> onRequestRemoveMember(state, event)
        ChatConversationEvent.CancelRemoveMember -> state.copy(
            memberActions = state.memberActions.copy(pendingRemoveId = null),
        ).reduction()

        ChatConversationEvent.ConfirmRemoveMember -> onConfirmRemoveMember(state)
        is ChatConversationEvent.MemberRemoved -> onMemberRemoved(state, event)
        is ChatConversationEvent.MemberRemoveFailed -> onMemberRemoveFailed(state, event)

        ChatConversationEvent.ToggleRename -> onToggleRename(state)
        is ChatConversationEvent.RenameTextChanged -> onRenameTextChanged(state, event)
        ChatConversationEvent.SubmitRename -> onSubmitRename(state)
        is ChatConversationEvent.RenameSettled -> onRenameSettled(state, event)
        is ChatConversationEvent.RenameFailed -> onRenameFailed(state, event)

        is ChatConversationEvent.OpenFlag -> onOpenFlag(state, event)
        ChatConversationEvent.CloseFlag -> onCloseFlag(state)
        is ChatConversationEvent.FlagReasonSelected -> state.copy(
            flagDialog = state.flagDialog.copy(
                selectedReasonId = event.id,
                error = null,
            ),
        ).reduction()

        is ChatConversationEvent.FlagNoteChanged -> state.copy(
            flagDialog = state.flagDialog.copy(note = event.value, error = null),
        ).reduction()

        ChatConversationEvent.SubmitFlag -> onSubmitFlag(state)
        is ChatConversationEvent.FlagReasonsLoaded -> onFlagReasonsLoaded(state, event)
        is ChatConversationEvent.FlagReasonsFailed -> onFlagReasonsFailed(state, event)
        is ChatConversationEvent.FlagSettled -> onFlagSettled(state, event)
        is ChatConversationEvent.FlagFailed -> onFlagFailed(state, event)
        is ChatConversationEvent.ToggleBookmark -> onToggleBookmark(state, event)
        is ChatConversationEvent.BookmarkSettled -> onBookmarkSettled(state, event)
        is ChatConversationEvent.BookmarkFailed -> onBookmarkFailed(state, event)

        ChatConversationEvent.ToggleSearch -> state.copy(
            searchOpen = !state.searchOpen,
            threadPanelOpen = if (state.searchOpen) state.threadPanelOpen else false,
            pinsOpen = if (state.searchOpen) state.pinsOpen else false,
            membersOpen = if (state.searchOpen) state.membersOpen else false,
            searchError = null,
        ).reduction()

        ChatConversationEvent.CloseSearch -> state.copy(searchOpen = false).reduction()
        is ChatConversationEvent.SearchQueryChanged -> state.copy(
            searchQuery = event.value,
            searchError = null,
        ).reduction()

        ChatConversationEvent.SubmitSearch -> onSubmitSearch(state)
        is ChatConversationEvent.SearchLoaded -> state.copy(
            searchResults = event.results.distinctBy { it.id },
            searchLoading = false,
            searchError = null,
            searchRan = true,
        ).reduction()

        is ChatConversationEvent.SearchFailed -> state.copy(
            searchLoading = false,
            searchError = event.message,
            searchRan = true,
        ).reduction()

        is ChatConversationEvent.OpenSearchResult -> onOpenSearchResult(state, event)
        is ChatConversationEvent.ToggleReaction -> onToggleReaction(state, event)
        is ChatConversationEvent.ReactionFailed -> onReactionFailed(state, event)
        is ChatConversationEvent.RequestDelete -> onRequestDelete(state, event)
        ChatConversationEvent.CancelDelete -> state.copy(confirmDeleteId = null).reduction()
        ChatConversationEvent.ConfirmDelete -> onConfirmDelete(state)
        is ChatConversationEvent.Deleted -> onDeleted(state, event)
        is ChatConversationEvent.DeleteFailed -> state.copy(
            deleting = false,
            bannerMessage = "删除消息失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ChatConversationEvent.RestoreMessage -> onRestoreMessage(state, event)
        is ChatConversationEvent.Restored -> onRestored(state, event)
        is ChatConversationEvent.RestoreFailed -> state.copy(
            bannerMessage = "恢复消息失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ChatConversationEvent.CopyMessage -> onCopyMessage(state, event)
        ChatConversationEvent.Copied -> state.copy(
            bannerMessage = "已复制消息",
            bannerIsError = false,
        ).reduction()

        is ChatConversationEvent.CopyFailed -> state.copy(
            bannerMessage = event.message?.let { "复制失败：$it" } ?: "复制失败",
            bannerIsError = true,
        ).reduction()

        ChatConversationEvent.ToggleSummary -> onToggleSummary(state)
        is ChatConversationEvent.SummarySinceChanged -> onSummarySinceChanged(state, event)
        ChatConversationEvent.GenerateSummary -> onGenerateSummary(state)
        is ChatConversationEvent.SummaryLoaded -> onSummaryLoaded(state, event)
        is ChatConversationEvent.SummaryFailed -> onSummaryFailed(state, event)
        ChatConversationEvent.SummaryCopied -> onSummaryCopied(state)
        ChatConversationEvent.CopySummary -> onCopySummary(state)

        ChatConversationEvent.DismissBanner -> state.copy(
            bannerMessage = null,
            bannerIsError = false,
        ).reduction()
    }

}

internal fun onStart(state: ChatConversationState): ChatConversationReduction =
    state.copy(
        phase = if (state.messages.isEmpty()) {
            ChatConversationPhase.Loading
        } else {
            ChatConversationPhase.Ready
        },
        errorMessage = null,
    ).reduction(
        ChatConversationEffect.LoadChannel,
        ChatConversationEffect.LoadWindow(
            direction = null,
            targetMessageId = null,
            fetchFromLastRead = false,
            mode = ChatWindowMode.Initial,
        ),
        ChatConversationEffect.LoadDraft,
    )

internal fun onRetry(state: ChatConversationState): ChatConversationReduction {
    val effects = buildList {
        add(ChatConversationEffect.LoadChannel)
        add(
            ChatConversationEffect.LoadWindow(
                direction = null,
                targetMessageId = null,
                fetchFromLastRead = false,
                mode = ChatWindowMode.Initial,
            ),
        )
        if (!state.draftLoaded) add(ChatConversationEffect.LoadDraft)
    }
    return state.copy(
        phase = if (state.messages.isEmpty()) {
            ChatConversationPhase.Loading
        } else {
            ChatConversationPhase.Ready
        },
        errorMessage = null,
        loadingWindow = null,
        bannerMessage = null,
        bannerIsError = false,
    ).reduction(*effects.toTypedArray())
}

internal fun onChannelLoaded(
    state: ChatConversationState,
    event: ChatConversationEvent.ChannelLoaded,
): ChatConversationReduction {
    val channel = event.channel ?: return state.reduction()
    val level = if (
        state.notificationLevel == ChatNotificationLevelV2.Normal && channel.muted
    ) {
        ChatNotificationLevelV2.Muted
    } else {
        state.notificationLevel
    }
    return state.copy(channel = channel, notificationLevel = level).reduction()
}

internal fun onChannelFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.ChannelFailed,
): ChatConversationReduction = state.copy(
    bannerMessage = "频道信息读取失败：${event.message}",
    bannerIsError = true,
).reduction()

internal fun onMessagesLoaded(
    state: ChatConversationState,
    event: ChatConversationEvent.MessagesLoaded,
): ChatConversationReduction {
    val window = event.window
    val merged = when (event.mode) {
        ChatWindowMode.Initial -> {
            val pending = state.messages.filter { it.pending }
            (window.messages + pending).distinctBy { it.id }
        }

        ChatWindowMode.Past ->
            (window.messages + state.messages).distinctBy { it.id }

        ChatWindowMode.Future ->
            (state.messages + window.messages).distinctBy { it.id }

        ChatWindowMode.Jump ->
            (state.messages + window.messages).distinctBy { it.id }
                .sortedBy { it.createdAtMs }
    }
    val markerVisible = state.lastReadMarkerVisible || (
        event.mode == ChatWindowMode.Initial && window.lastReadMessageId != null
        )
    val focus = if (event.mode == ChatWindowMode.Jump) {
        state.focusMessageId ?: window.lastReadMessageId
    } else {
        state.focusMessageId
    }
    return state.copy(
        messages = merged,
        phase = ChatConversationPhase.Ready,
        errorMessage = null,
        loadingWindow = null,
        canLoadPast = window.canLoadPast,
        canLoadFuture = window.canLoadFuture,
        lastReadMessageId = window.lastReadMessageId ?: state.lastReadMessageId,
        lastReadMarkerVisible = markerVisible,
        focusMessageId = focus,
    ).reduction()
}

internal fun onMessagesFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.MessagesFailed,
): ChatConversationReduction {
    val empty = state.messages.isEmpty()
    val fatal = event.mode == ChatWindowMode.Initial && empty
    return state.copy(
        phase = if (fatal) ChatConversationPhase.Error else state.phase,
        errorMessage = event.message.takeIf { fatal },
        loadingWindow = null,
        bannerMessage = event.message.takeIf { !fatal },
        bannerIsError = !fatal,
    ).reduction()
}

internal fun onLoadPast(state: ChatConversationState): ChatConversationReduction {
    if (!state.canLoadPast || state.loadingWindow != null) return state.reduction()
    val target = state.messages.firstOrNull()?.id
    return state.copy(loadingWindow = ChatWindowMode.Past).reduction(
        ChatConversationEffect.LoadWindow(
            direction = ChatMessageDirectionV2.Past,
            targetMessageId = target,
            fetchFromLastRead = false,
            mode = ChatWindowMode.Past,
        ),
    )
}

internal fun onLoadFuture(state: ChatConversationState): ChatConversationReduction {
    if (!state.canLoadFuture || state.loadingWindow != null) return state.reduction()
    val target = state.messages.lastOrNull()?.id
    return state.copy(loadingWindow = ChatWindowMode.Future).reduction(
        ChatConversationEffect.LoadWindow(
            direction = ChatMessageDirectionV2.Future,
            targetMessageId = target,
            fetchFromLastRead = false,
            mode = ChatWindowMode.Future,
        ),
    )
}

internal fun onJumpToLastRead(state: ChatConversationState): ChatConversationReduction {
    val lastRead = state.lastReadMessageId
        ?: return state.copy(
            bannerMessage = "来源没有返回上次阅读位置",
            bannerIsError = false,
        ).reduction()
    if (state.messages.any { it.id == lastRead }) {
        return state.copy(
            focusMessageId = lastRead,
            lastReadMarkerVisible = true,
        ).reduction()
    }
    if (state.loadingWindow != null) return state.reduction()
    return state.copy(
        loadingWindow = ChatWindowMode.Jump,
        focusMessageId = lastRead,
        lastReadMarkerVisible = true,
    ).reduction(
        ChatConversationEffect.LoadWindow(
            direction = null,
            targetMessageId = lastRead,
            fetchFromLastRead = true,
            mode = ChatWindowMode.Jump,
        ),
    )
}

internal fun onJumpToMessage(
    state: ChatConversationState,
    event: ChatConversationEvent.JumpToMessage,
): ChatConversationReduction {
    if (event.messageId.isBlank()) return state.reduction()
    if (state.messages.any { it.id == event.messageId }) {
        return state.copy(focusMessageId = event.messageId).reduction()
    }
    if (state.loadingWindow != null) return state.reduction()
    return state.copy(
        loadingWindow = ChatWindowMode.Jump,
        focusMessageId = event.messageId,
    ).reduction(
        ChatConversationEffect.LoadWindow(
            direction = null,
            targetMessageId = event.messageId,
            fetchFromLastRead = false,
            mode = ChatWindowMode.Jump,
        ),
    )
}


internal fun ChatConversationState.reduction(
        vararg effects: ChatConversationEffect,
    ): ChatConversationReduction = ChatConversationReduction(this, effects.toList())
