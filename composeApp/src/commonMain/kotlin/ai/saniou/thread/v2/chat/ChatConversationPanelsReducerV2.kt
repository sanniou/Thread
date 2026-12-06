package ai.saniou.thread.v2.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
internal fun onSetNotificationLevel(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.SetNotificationLevel,
): ChatConversationReductionV2 {
    if (state.notificationLevel == event.level) return state.reduction()
    return state.copy(notificationLevel = event.level).reduction(
        ChatConversationEffectV2.SetNotificationLevel(
            level = event.level,
            previous = state.notificationLevel,
        ),
    )
}

internal fun onNotificationLevelFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.NotificationLevelFailed,
): ChatConversationReductionV2 = state.copy(
    notificationLevel = event.previous,
    bannerMessage = "更新通知设置失败：${event.message}",
    bannerIsError = true,
).reduction()

internal fun onToggleThreadPanel(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    if (state.threadPanelOpen) {
        return state.copy(
            threadPanelOpen = false,
            threadDetail = state.threadDetail.copy(openThreadId = null),
        ).reduction()
    }
    val effects = if (state.threads.isEmpty() && !state.threadsLoading) {
        arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadThreads)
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

internal fun onReloadThreads(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (state.threadsLoading) return state.reduction()
    return state.copy(threadsLoading = true, threadsError = null).reduction(
        ChatConversationEffectV2.LoadThreads,
    )
}

internal fun onReloadPins(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (state.pinsLoading) return state.reduction()
    return state.copy(pinsLoading = true, pinsError = null).reduction(
        ChatConversationEffectV2.LoadPins,
        ChatConversationEffectV2.MarkPinsRead,
    )
}

internal fun onThreadsLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ThreadsLoaded,
): ChatConversationReductionV2 = state.copy(
    threads = event.threads.distinctBy { it.id },
    threadsLoading = false,
    threadsError = null,
).reduction()

internal fun onReplyInThread(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ReplyInThread,
): ChatConversationReductionV2 = state.copy(
    composer = state.composer.copy(
        threadId = event.threadId,
        threadTitle = event.title,
        failed = null,
    ),
).reduction(
    // A saved thread draft is restored before the first keystroke; scheduling
    // a save here would overwrite it with the empty composer first.
    ChatConversationEffectV2.LoadThreadDraft(event.threadId),
)

internal fun onTogglePins(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (state.pinsOpen) return state.copy(pinsOpen = false).reduction()
    val effects = if (state.pins.isEmpty() && !state.pinsLoading) {
        arrayOf<ChatConversationEffectV2>(
            ChatConversationEffectV2.LoadPins,
            ChatConversationEffectV2.MarkPinsRead,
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.TogglePin,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (message.deleted || message.pending) return state.reduction()
    val target = !message.pinned
    val messages = state.messages.map {
        if (it.id == message.id) it.copy(pinned = target) else it
    }
    return state.copy(messages = messages).reduction(
        if (target) {
            ChatConversationEffectV2.Pin(message.id)
        } else {
            ChatConversationEffectV2.Unpin(message.id)
        },
    )
}

internal fun onPinSettled(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.PinSettled,
): ChatConversationReductionV2 {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(pinned = event.pinned) else it
    }
    val effects = if (state.pinsOpen) {
        arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadPins)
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.PinFailed,
): ChatConversationReductionV2 {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(pinned = event.previous) else it
    }
    return state.copy(
        messages = messages,
        bannerMessage = "置顶操作失败：${event.message}",
        bannerIsError = true,
    ).reduction()
}

internal fun onToggleMembers(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (state.membersOpen) {
        return state.copy(
            membersOpen = false,
            memberActions = ChatMemberActionsStateV2(),
        ).reduction()
    }
    val effects = if (state.members.isEmpty() && !state.membersLoading) {
        arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadMembers(null))
    } else {
        emptyArray()
    }
    return state.copy(
        membersOpen = true,
        threadPanelOpen = false,
        pinsOpen = false,
        searchOpen = false,
        membersLoading = state.members.isEmpty() || state.membersLoading,
        memberActions = ChatMemberActionsStateV2(),
    ).reduction(*effects)
}

internal fun onSubmitMembersQuery(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    if (state.membersLoading) return state.reduction()
    return state.copy(membersLoading = true, membersError = null).reduction(
        ChatConversationEffectV2.LoadMembers(
            state.membersQuery.trim().ifBlank { null },
        ),
    )
}

internal fun onSubmitSearch(state: ChatConversationStateV2): ChatConversationReductionV2 {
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
    ).reduction(ChatConversationEffectV2.Search(query))
}

internal fun onOpenSearchResult(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.OpenSearchResult,
): ChatConversationReductionV2 {
    val next = state.copy(searchOpen = false)
    return ChatConversationReducerV2.reduce(next, ChatConversationEventV2.JumpToMessage(event.messageId))
}

