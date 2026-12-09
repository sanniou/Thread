package ai.saniou.thread.feature.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
internal fun onSetNotificationLevel(
    state: ChatConversationState,
    event: ChatConversationEvent.SetNotificationLevel,
): ChatConversationReduction {
    if (state.notificationLevel == event.level) return state.reduction()
    return state.copy(notificationLevel = event.level).reduction(
        ChatConversationEffect.SetNotificationLevel(
            level = event.level,
            previous = state.notificationLevel,
        ),
    )
}

internal fun onNotificationLevelFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.NotificationLevelFailed,
): ChatConversationReduction = state.copy(
    notificationLevel = event.previous,
    bannerMessage = "更新通知设置失败：${event.message}",
    bannerIsError = true,
).reduction()

internal fun onToggleThreadPanel(
    state: ChatConversationState,
): ChatConversationReduction {
    if (state.threadPanelOpen) {
        return state.copy(
            threadPanelOpen = false,
            threadDetail = state.threadDetail.copy(openThreadId = null),
        ).reduction()
    }
    val effects = if (state.threads.isEmpty() && !state.threadsLoading) {
        arrayOf<ChatConversationEffect>(ChatConversationEffect.LoadThreads)
    } else {
        emptyArray()
    }
    return state.copy(
        threadPanelOpen = true,
        pinsOpen = false,
        membersOpen = false,
        searchOpen = false,
        threadsLoading = state.threads.isEmpty() || state.threadsLoading,
        threadDetail = state.threadDetail.copy(openThreadId = null),
    ).reduction(*effects)
}

internal fun onReloadThreads(state: ChatConversationState): ChatConversationReduction {
    if (state.threadsLoading) return state.reduction()
    return state.copy(threadsLoading = true, threadsError = null).reduction(
        ChatConversationEffect.LoadThreads,
    )
}

internal fun onReloadPins(state: ChatConversationState): ChatConversationReduction {
    if (state.pinsLoading) return state.reduction()
    return state.copy(pinsLoading = true, pinsError = null).reduction(
        ChatConversationEffect.LoadPins,
        ChatConversationEffect.MarkPinsRead,
    )
}

internal fun onThreadsLoaded(
    state: ChatConversationState,
    event: ChatConversationEvent.ThreadsLoaded,
): ChatConversationReduction = state.copy(
    threads = event.threads.distinctBy { it.id },
    threadsLoading = false,
    threadsError = null,
).reduction()

internal fun onReplyInThread(
    state: ChatConversationState,
    event: ChatConversationEvent.ReplyInThread,
): ChatConversationReduction = state.copy(
    composer = state.composer.copy(
        threadId = event.threadId,
        threadTitle = event.title,
        failed = null,
    ),
).reduction(
    // A saved thread draft is restored before the first keystroke; scheduling
    // a save here would overwrite it with the empty composer first.
    ChatConversationEffect.LoadThreadDraft(event.threadId),
)

internal fun onTogglePins(state: ChatConversationState): ChatConversationReduction {
    if (state.pinsOpen) return state.copy(pinsOpen = false).reduction()
    val effects = if (state.pins.isEmpty() && !state.pinsLoading) {
        arrayOf<ChatConversationEffect>(
            ChatConversationEffect.LoadPins,
            ChatConversationEffect.MarkPinsRead,
        )
    } else {
        emptyArray()
    }
    return state.copy(
        pinsOpen = true,
        threadPanelOpen = false,
        membersOpen = false,
        searchOpen = false,
        pinsLoading = state.pins.isEmpty() || state.pinsLoading,
    ).reduction(*effects)
}

internal fun onTogglePin(
    state: ChatConversationState,
    event: ChatConversationEvent.TogglePin,
): ChatConversationReduction {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (message.deleted || message.pending) return state.reduction()
    val target = !message.pinned
    val messages = state.messages.map {
        if (it.id == message.id) it.copy(pinned = target) else it
    }
    return state.copy(messages = messages).reduction(
        if (target) {
            ChatConversationEffect.Pin(message.id)
        } else {
            ChatConversationEffect.Unpin(message.id)
        },
    )
}

internal fun onPinSettled(
    state: ChatConversationState,
    event: ChatConversationEvent.PinSettled,
): ChatConversationReduction {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(pinned = event.pinned) else it
    }
    val effects = if (state.pinsOpen) {
        arrayOf<ChatConversationEffect>(ChatConversationEffect.LoadPins)
    } else {
        emptyArray()
    }
    return state.copy(
        messages = messages,
        bannerMessage = if (event.pinned) "已置顶消息" else "已取消置顶",
        bannerIsError = false,
    ).reduction(*effects)
}

internal fun onPinFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.PinFailed,
): ChatConversationReduction {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(pinned = event.previous) else it
    }
    return state.copy(
        messages = messages,
        bannerMessage = "置顶操作失败：${event.message}",
        bannerIsError = true,
    ).reduction()
}

internal fun onToggleMembers(state: ChatConversationState): ChatConversationReduction {
    if (state.membersOpen) {
        return state.copy(
            membersOpen = false,
            memberActions = ChatMemberActionsState(),
        ).reduction()
    }
    val effects = if (state.members.isEmpty() && !state.membersLoading) {
        arrayOf<ChatConversationEffect>(ChatConversationEffect.LoadMembers(null))
    } else {
        emptyArray()
    }
    return state.copy(
        membersOpen = true,
        threadPanelOpen = false,
        pinsOpen = false,
        searchOpen = false,
        membersLoading = state.members.isEmpty() || state.membersLoading,
        memberActions = ChatMemberActionsState(),
    ).reduction(*effects)
}

internal fun onSubmitMembersQuery(
    state: ChatConversationState,
): ChatConversationReduction {
    if (state.membersLoading) return state.reduction()
    return state.copy(membersLoading = true, membersError = null).reduction(
        ChatConversationEffect.LoadMembers(
            state.membersQuery.trim().ifBlank { null },
        ),
    )
}

internal fun onSubmitSearch(state: ChatConversationState): ChatConversationReduction {
    val query = state.searchQuery.trim()
    if (query.isBlank()) {
        return state.copy(
            searchResults = emptyList(),
            searchRan = false,
            searchLoading = false,
            searchError = null,
        ).reduction()
    }
    if (state.searchLoading) return state.reduction()
    return state.copy(
        searchLoading = true,
        searchError = null,
        searchRan = false,
    ).reduction(ChatConversationEffect.Search(query))
}

internal fun onOpenSearchResult(
    state: ChatConversationState,
    event: ChatConversationEvent.OpenSearchResult,
): ChatConversationReduction {
    val next = state.copy(searchOpen = false)
    return ChatConversationReducer.reduce(next, ChatConversationEvent.JumpToMessage(event.messageId))
}

