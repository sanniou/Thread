package ai.saniou.thread.v2.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
object ChatConversationReducerV2 {

    fun reduce(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2,
    ): ChatConversationReductionV2 = when (event) {
        ChatConversationEventV2.Start -> onStart(state)
        ChatConversationEventV2.Retry -> onRetry(state)
        is ChatConversationEventV2.ChannelLoaded -> onChannelLoaded(state, event)
        is ChatConversationEventV2.ChannelFailed -> onChannelFailed(state, event)
        is ChatConversationEventV2.MessagesLoaded -> onMessagesLoaded(state, event)
        is ChatConversationEventV2.MessagesFailed -> onMessagesFailed(state, event)
        ChatConversationEventV2.LoadPast -> onLoadPast(state)
        ChatConversationEventV2.LoadFuture -> onLoadFuture(state)
        ChatConversationEventV2.JumpToLastRead -> onJumpToLastRead(state)
        is ChatConversationEventV2.JumpToMessage -> onJumpToMessage(state, event)
        is ChatConversationEventV2.ComposerChanged -> onComposerChanged(state, event)
        ChatConversationEventV2.ClearThreadTarget -> onClearThreadTarget(state)
        ChatConversationEventV2.PickAttachment -> onPickAttachment(state)
        is ChatConversationEventV2.AttachmentChosen -> onAttachmentChosen(state, event)
        is ChatConversationEventV2.AttachmentUploadProgress ->
            onAttachmentUploadProgress(state, event)
        is ChatConversationEventV2.AttachmentUploaded -> onAttachmentUploaded(state, event)
        is ChatConversationEventV2.AttachmentUploadFailed ->
            onAttachmentUploadFailed(state, event)
        is ChatConversationEventV2.RemoveAttachment -> onRemoveAttachment(state, event)
        is ChatConversationEventV2.AttachmentPickFailed ->
            onAttachmentPickFailed(state, event)
        is ChatConversationEventV2.TypingUsersLoaded ->
            state.copy(typingUsers = event.usernames.distinct()).reduction()
        is ChatConversationEventV2.StartEdit -> onStartEdit(state, event)
        ChatConversationEventV2.CancelEdit -> onCancelEdit(state)
        ChatConversationEventV2.Send -> onSend(state)
        is ChatConversationEventV2.SendSucceeded -> onSendSucceeded(state, event)
        is ChatConversationEventV2.SendFailed -> onSendFailed(state, event)
        ChatConversationEventV2.RetryFailedSend -> onRetryFailedSend(state)
        ChatConversationEventV2.DiscardFailedSend -> state.copy(
            composer = state.composer.copy(failed = null),
        ).reduction()

        is ChatConversationEventV2.EditSucceeded -> onEditSucceeded(state, event)
        is ChatConversationEventV2.EditFailed -> onEditFailed(state, event)
        is ChatConversationEventV2.DraftLoaded -> onDraftLoaded(state, event)
        is ChatConversationEventV2.ThreadDraftLoaded -> onThreadDraftLoaded(state, event)
        is ChatConversationEventV2.DraftFailed -> state.copy(draftLoaded = true).reduction()
        is ChatConversationEventV2.SetNotificationLevel -> onSetNotificationLevel(state, event)
        is ChatConversationEventV2.NotificationLevelFailed ->
            onNotificationLevelFailed(state, event)

        ChatConversationEventV2.ToggleThreadPanel -> onToggleThreadPanel(state)
        ChatConversationEventV2.ReloadThreads -> onReloadThreads(state)
        is ChatConversationEventV2.ThreadsLoaded -> onThreadsLoaded(state, event)
        is ChatConversationEventV2.ThreadsFailed -> state.copy(
            threadsLoading = false,
            threadsError = event.message,
        ).reduction()

        is ChatConversationEventV2.ReplyInThread -> onReplyInThread(state, event)
        is ChatConversationEventV2.OpenThread -> onOpenThread(state, event)
        ChatConversationEventV2.CloseThread -> onCloseThread(state)
        is ChatConversationEventV2.ThreadMessagesLoaded -> onThreadMessagesLoaded(state, event)
        is ChatConversationEventV2.ThreadMessagesFailed -> onThreadMessagesFailed(state, event)
        is ChatConversationEventV2.MarkThreadRead -> onMarkThreadRead(state, event)
        is ChatConversationEventV2.ThreadReadSettled -> onThreadReadSettled(state, event)
        is ChatConversationEventV2.ThreadReadFailed -> onThreadReadFailed(state, event)
        ChatConversationEventV2.TogglePins -> onTogglePins(state)
        ChatConversationEventV2.ReloadPins -> onReloadPins(state)
        is ChatConversationEventV2.PinsLoaded -> state.copy(
            pins = event.pins.distinctBy { it.message.id },
            pinsLoading = false,
            pinsError = null,
        ).reduction()

        is ChatConversationEventV2.PinsFailed -> state.copy(
            pinsLoading = false,
            pinsError = event.message,
        ).reduction()

        is ChatConversationEventV2.TogglePin -> onTogglePin(state, event)
        is ChatConversationEventV2.PinSettled -> onPinSettled(state, event)
        is ChatConversationEventV2.PinFailed -> onPinFailed(state, event)
        ChatConversationEventV2.ToggleMembers -> onToggleMembers(state)
        is ChatConversationEventV2.MembersQueryChanged ->
            state.copy(membersQuery = event.value).reduction()

        ChatConversationEventV2.SubmitMembersQuery -> onSubmitMembersQuery(state)
        is ChatConversationEventV2.MembersLoaded -> state.copy(
            members = event.members,
            membersLoading = false,
            membersError = null,
            membersSearched = true,
        ).reduction()

        is ChatConversationEventV2.MembersFailed -> state.copy(
            membersLoading = false,
            membersError = event.message,
            membersSearched = true,
        ).reduction()

        ChatConversationEventV2.ToggleAddMembers -> onToggleAddMembers(state)
        is ChatConversationEventV2.AddMembersTextChanged -> state.copy(
            memberActions = state.memberActions.copy(
                addText = event.value,
                error = null,
            ),
        ).reduction()

        ChatConversationEventV2.SubmitAddMembers -> onSubmitAddMembers(state)
        is ChatConversationEventV2.MembersAdded -> onMembersAdded(state, event)
        is ChatConversationEventV2.MembersAddFailed -> onMembersAddFailed(state, event)
        is ChatConversationEventV2.RequestRemoveMember -> onRequestRemoveMember(state, event)
        ChatConversationEventV2.CancelRemoveMember -> state.copy(
            memberActions = state.memberActions.copy(pendingRemoveId = null),
        ).reduction()

        ChatConversationEventV2.ConfirmRemoveMember -> onConfirmRemoveMember(state)
        is ChatConversationEventV2.MemberRemoved -> onMemberRemoved(state, event)
        is ChatConversationEventV2.MemberRemoveFailed -> onMemberRemoveFailed(state, event)

        ChatConversationEventV2.ToggleRename -> onToggleRename(state)
        is ChatConversationEventV2.RenameTextChanged -> onRenameTextChanged(state, event)
        ChatConversationEventV2.SubmitRename -> onSubmitRename(state)
        is ChatConversationEventV2.RenameSettled -> onRenameSettled(state, event)
        is ChatConversationEventV2.RenameFailed -> onRenameFailed(state, event)

        is ChatConversationEventV2.OpenFlag -> onOpenFlag(state, event)
        ChatConversationEventV2.CloseFlag -> onCloseFlag(state)
        is ChatConversationEventV2.FlagReasonSelected -> state.copy(
            flagDialog = state.flagDialog.copy(
                selectedReasonId = event.id,
                error = null,
            ),
        ).reduction()

        is ChatConversationEventV2.FlagNoteChanged -> state.copy(
            flagDialog = state.flagDialog.copy(note = event.value, error = null),
        ).reduction()

        ChatConversationEventV2.SubmitFlag -> onSubmitFlag(state)
        is ChatConversationEventV2.FlagReasonsLoaded -> onFlagReasonsLoaded(state, event)
        is ChatConversationEventV2.FlagReasonsFailed -> onFlagReasonsFailed(state, event)
        is ChatConversationEventV2.FlagSettled -> onFlagSettled(state, event)
        is ChatConversationEventV2.FlagFailed -> onFlagFailed(state, event)
        is ChatConversationEventV2.ToggleBookmark -> onToggleBookmark(state, event)
        is ChatConversationEventV2.BookmarkSettled -> onBookmarkSettled(state, event)
        is ChatConversationEventV2.BookmarkFailed -> onBookmarkFailed(state, event)

        ChatConversationEventV2.ToggleSearch -> state.copy(
            searchOpen = !state.searchOpen,
            threadPanelOpen = if (state.searchOpen) state.threadPanelOpen else false,
            pinsOpen = if (state.searchOpen) state.pinsOpen else false,
            membersOpen = if (state.searchOpen) state.membersOpen else false,
            searchError = null,
        ).reduction()

        ChatConversationEventV2.CloseSearch -> state.copy(searchOpen = false).reduction()
        is ChatConversationEventV2.SearchQueryChanged -> state.copy(
            searchQuery = event.value,
            searchError = null,
        ).reduction()

        ChatConversationEventV2.SubmitSearch -> onSubmitSearch(state)
        is ChatConversationEventV2.SearchLoaded -> state.copy(
            searchResults = event.results.distinctBy { it.id },
            searchLoading = false,
            searchError = null,
            searchRan = true,
        ).reduction()

        is ChatConversationEventV2.SearchFailed -> state.copy(
            searchLoading = false,
            searchError = event.message,
            searchRan = true,
        ).reduction()

        is ChatConversationEventV2.OpenSearchResult -> onOpenSearchResult(state, event)
        is ChatConversationEventV2.ToggleReaction -> onToggleReaction(state, event)
        is ChatConversationEventV2.ReactionFailed -> onReactionFailed(state, event)
        is ChatConversationEventV2.RequestDelete -> onRequestDelete(state, event)
        ChatConversationEventV2.CancelDelete -> state.copy(confirmDeleteId = null).reduction()
        ChatConversationEventV2.ConfirmDelete -> onConfirmDelete(state)
        is ChatConversationEventV2.Deleted -> onDeleted(state, event)
        is ChatConversationEventV2.DeleteFailed -> state.copy(
            deleting = false,
            bannerMessage = "删除消息失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ChatConversationEventV2.RestoreMessage -> onRestoreMessage(state, event)
        is ChatConversationEventV2.Restored -> onRestored(state, event)
        is ChatConversationEventV2.RestoreFailed -> state.copy(
            bannerMessage = "恢复消息失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ChatConversationEventV2.CopyMessage -> onCopyMessage(state, event)
        ChatConversationEventV2.Copied -> state.copy(
            bannerMessage = "已复制消息",
            bannerIsError = false,
        ).reduction()

        is ChatConversationEventV2.CopyFailed -> state.copy(
            bannerMessage = event.message?.let { "复制失败：$it" } ?: "复制失败",
            bannerIsError = true,
        ).reduction()

        ChatConversationEventV2.ToggleSummary -> onToggleSummary(state)
        is ChatConversationEventV2.SummarySinceChanged -> onSummarySinceChanged(state, event)
        ChatConversationEventV2.GenerateSummary -> onGenerateSummary(state)
        is ChatConversationEventV2.SummaryLoaded -> onSummaryLoaded(state, event)
        is ChatConversationEventV2.SummaryFailed -> onSummaryFailed(state, event)
        ChatConversationEventV2.SummaryCopied -> onSummaryCopied(state)
        ChatConversationEventV2.CopySummary -> onCopySummary(state)

        ChatConversationEventV2.DismissBanner -> state.copy(
            bannerMessage = null,
            bannerIsError = false,
        ).reduction()
    }

}

internal fun onStart(state: ChatConversationStateV2): ChatConversationReductionV2 =
    state.copy(
        phase = if (state.messages.isEmpty()) {
            ChatConversationPhaseV2.Loading
        } else {
            ChatConversationPhaseV2.Ready
        },
        errorMessage = null,
    ).reduction(
        ChatConversationEffectV2.LoadChannel,
        ChatConversationEffectV2.LoadWindow(
            direction = null,
            targetMessageId = null,
            fetchFromLastRead = false,
            mode = ChatWindowModeV2.Initial,
        ),
        ChatConversationEffectV2.LoadDraft,
    )

internal fun onRetry(state: ChatConversationStateV2): ChatConversationReductionV2 {
    val effects = buildList {
        add(ChatConversationEffectV2.LoadChannel)
        add(
            ChatConversationEffectV2.LoadWindow(
                direction = null,
                targetMessageId = null,
                fetchFromLastRead = false,
                mode = ChatWindowModeV2.Initial,
            ),
        )
        if (!state.draftLoaded) add(ChatConversationEffectV2.LoadDraft)
    }
    return state.copy(
        phase = if (state.messages.isEmpty()) {
            ChatConversationPhaseV2.Loading
        } else {
            ChatConversationPhaseV2.Ready
        },
        errorMessage = null,
        loadingWindow = null,
        bannerMessage = null,
        bannerIsError = false,
    ).reduction(*effects.toTypedArray())
}

internal fun onChannelLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ChannelLoaded,
): ChatConversationReductionV2 {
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ChannelFailed,
): ChatConversationReductionV2 = state.copy(
    bannerMessage = "频道信息读取失败：${event.message}",
    bannerIsError = true,
).reduction()

internal fun onMessagesLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MessagesLoaded,
): ChatConversationReductionV2 {
    val window = event.window
    val merged = when (event.mode) {
        ChatWindowModeV2.Initial -> {
            val pending = state.messages.filter { it.pending }
            (window.messages + pending).distinctBy { it.id }
        }

        ChatWindowModeV2.Past ->
            (window.messages + state.messages).distinctBy { it.id }

        ChatWindowModeV2.Future ->
            (state.messages + window.messages).distinctBy { it.id }

        ChatWindowModeV2.Jump ->
            (state.messages + window.messages).distinctBy { it.id }
                .sortedBy { it.createdAtMs }
    }
    val markerVisible = state.lastReadMarkerVisible || (
        event.mode == ChatWindowModeV2.Initial && window.lastReadMessageId != null
        )
    val focus = if (event.mode == ChatWindowModeV2.Jump) {
        state.focusMessageId ?: window.lastReadMessageId
    } else {
        state.focusMessageId
    }
    return state.copy(
        messages = merged,
        phase = ChatConversationPhaseV2.Ready,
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MessagesFailed,
): ChatConversationReductionV2 {
    val empty = state.messages.isEmpty()
    val fatal = event.mode == ChatWindowModeV2.Initial && empty
    return state.copy(
        phase = if (fatal) ChatConversationPhaseV2.Error else state.phase,
        errorMessage = event.message.takeIf { fatal },
        loadingWindow = null,
        bannerMessage = event.message.takeIf { !fatal },
        bannerIsError = !fatal,
    ).reduction()
}

internal fun onLoadPast(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (!state.canLoadPast || state.loadingWindow != null) return state.reduction()
    val target = state.messages.firstOrNull()?.id
    return state.copy(loadingWindow = ChatWindowModeV2.Past).reduction(
        ChatConversationEffectV2.LoadWindow(
            direction = ChatMessageDirectionV2.Past,
            targetMessageId = target,
            fetchFromLastRead = false,
            mode = ChatWindowModeV2.Past,
        ),
    )
}

internal fun onLoadFuture(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (!state.canLoadFuture || state.loadingWindow != null) return state.reduction()
    val target = state.messages.lastOrNull()?.id
    return state.copy(loadingWindow = ChatWindowModeV2.Future).reduction(
        ChatConversationEffectV2.LoadWindow(
            direction = ChatMessageDirectionV2.Future,
            targetMessageId = target,
            fetchFromLastRead = false,
            mode = ChatWindowModeV2.Future,
        ),
    )
}

internal fun onJumpToLastRead(state: ChatConversationStateV2): ChatConversationReductionV2 {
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
        loadingWindow = ChatWindowModeV2.Jump,
        focusMessageId = lastRead,
        lastReadMarkerVisible = true,
    ).reduction(
        ChatConversationEffectV2.LoadWindow(
            direction = null,
            targetMessageId = lastRead,
            fetchFromLastRead = true,
            mode = ChatWindowModeV2.Jump,
        ),
    )
}

internal fun onJumpToMessage(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.JumpToMessage,
): ChatConversationReductionV2 {
    if (event.messageId.isBlank()) return state.reduction()
    if (state.messages.any { it.id == event.messageId }) {
        return state.copy(focusMessageId = event.messageId).reduction()
    }
    if (state.loadingWindow != null) return state.reduction()
    return state.copy(
        loadingWindow = ChatWindowModeV2.Jump,
        focusMessageId = event.messageId,
    ).reduction(
        ChatConversationEffectV2.LoadWindow(
            direction = null,
            targetMessageId = event.messageId,
            fetchFromLastRead = false,
            mode = ChatWindowModeV2.Jump,
        ),
    )
}


internal fun ChatConversationStateV2.reduction(
        vararg effects: ChatConversationEffectV2,
    ): ChatConversationReductionV2 = ChatConversationReductionV2(this, effects.toList())
