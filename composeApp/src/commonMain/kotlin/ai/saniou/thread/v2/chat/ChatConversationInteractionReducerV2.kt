package ai.saniou.thread.v2.chat

/**
 * Reduced handlers for the conversation's secondary actions: thread detail/read, member
 * mutation, flagging and bookmarking. Kept separate from the window reducer so both files stay
 * readable; [ChatConversationReducerV2] remains the single dispatch point.
 */

internal fun onOpenThread(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.OpenThread,
): ChatConversationReductionV2 {
    if (event.threadId.isBlank()) return state.reduction()
    val effects = buildList {
        add(ChatConversationEffectV2.LoadThreadMessages(event.threadId))
        if (!state.threadDetail.isRead(event.threadId)) {
            add(ChatConversationEffectV2.MarkThreadRead(event.threadId))
        }
    }
    return state.copy(
        threadDetail = state.threadDetail.copy(
            openThreadId = event.threadId,
            messages = emptyList(),
            loading = true,
            error = null,
            readError = null,
            // The auto read-write is in flight too, so the manual action cannot fire twice.
            readPendingId = event.threadId.takeIf { !state.threadDetail.isRead(it) },
        ),
    ).reduction(*effects.toTypedArray())
}

internal fun onCloseThread(state: ChatConversationStateV2): ChatConversationReductionV2 =
    state.copy(
        threadDetail = state.threadDetail.copy(
            openThreadId = null,
            messages = emptyList(),
            loading = false,
            error = null,
        ),
    ).reduction()

internal fun onThreadMessagesLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ThreadMessagesLoaded,
): ChatConversationReductionV2 {
    if (state.threadDetail.openThreadId != event.threadId) return state.reduction()
    return state.copy(
        threadDetail = state.threadDetail.copy(
            messages = event.window.messages.distinctBy { it.id },
            loading = false,
            error = null,
        ),
    ).reduction()
}

internal fun onThreadMessagesFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ThreadMessagesFailed,
): ChatConversationReductionV2 {
    if (state.threadDetail.openThreadId != event.threadId) return state.reduction()
    return state.copy(
        threadDetail = state.threadDetail.copy(
            loading = false,
            error = event.message,
        ),
    ).reduction()
}

internal fun onMarkThreadRead(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MarkThreadRead,
): ChatConversationReductionV2 {
    if (state.threadDetail.readPendingId != null) return state.reduction()
    return state.copy(
        threadDetail = state.threadDetail.copy(
            readPendingId = event.threadId,
            readError = null,
        ),
    ).reduction(ChatConversationEffectV2.MarkThreadRead(event.threadId))
}

internal fun onThreadReadSettled(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ThreadReadSettled,
): ChatConversationReductionV2 = state.copy(
    threadDetail = state.threadDetail.copy(
        readIds = state.threadDetail.readIds + event.threadId,
        readPendingId = null,
        readError = null,
    ),
    bannerMessage = "已标记该线程为已读",
    bannerIsError = false,
).reduction()

internal fun onThreadReadFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ThreadReadFailed,
): ChatConversationReductionV2 = state.copy(
    threadDetail = state.threadDetail.copy(
        readPendingId = null,
        // The sheet shows this next to the action; the request really failed.
        readError = event.message,
    ),
    bannerMessage = "标记线程已读失败：${event.message}",
    bannerIsError = true,
).reduction()

/* ------------------------------------------------------------------------- */
/* Members                                                                    */
/* ------------------------------------------------------------------------- */

internal fun onToggleAddMembers(state: ChatConversationStateV2): ChatConversationReductionV2 {
    val actions = state.memberActions
    if (actions.adding) return state.reduction()
    return state.copy(
        memberActions = actions.copy(
            addOpen = !actions.addOpen,
            addText = if (actions.addOpen) "" else actions.addText,
            error = null,
        ),
    ).reduction()
}

internal fun onSubmitAddMembers(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    val actions = state.memberActions
    if (actions.adding) return state.reduction()
    val usernames = actions.addUsernames
    if (usernames.isEmpty()) {
        return state.copy(
            memberActions = actions.copy(error = "请填写要添加的用户名"),
        ).reduction()
    }
    return state.copy(
        memberActions = actions.copy(adding = true, error = null),
    ).reduction(ChatConversationEffectV2.AddMembers(usernames))
}

internal fun onMembersAdded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MembersAdded,
): ChatConversationReductionV2 = state.copy(
    memberActions = ChatMemberActionsStateV2(),
    bannerMessage = "已添加 ${event.usernames.size} 位成员",
    bannerIsError = false,
).reduction(ChatConversationEffectV2.LoadMembers(null))

internal fun onMembersAddFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MembersAddFailed,
): ChatConversationReductionV2 = state.copy(
    memberActions = state.memberActions.copy(adding = false, error = event.message),
).reduction()

internal fun onRequestRemoveMember(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RequestRemoveMember,
): ChatConversationReductionV2 {
    val member = state.members.firstOrNull { it.userId == event.userId }
        ?: return state.reduction()
    return state.copy(
        memberActions = state.memberActions.copy(
            pendingRemoveId = member.userId,
            error = null,
        ),
    ).reduction()
}

internal fun onConfirmRemoveMember(state: ChatConversationStateV2): ChatConversationReductionV2 {
    val userId = state.memberActions.pendingRemoveId ?: return state.reduction()
    if (state.memberActions.removingId != null) return state.reduction()
    return state.copy(
        memberActions = state.memberActions.copy(
            removingId = userId,
            pendingRemoveId = null,
        ),
    ).reduction(ChatConversationEffectV2.RemoveMember(userId))
}

internal fun onMemberRemoved(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MemberRemoved,
): ChatConversationReductionV2 = state.copy(
    members = state.members.filterNot { it.userId == event.userId },
    memberActions = state.memberActions.copy(removingId = null, error = null),
    bannerMessage = "已移除成员",
    bannerIsError = false,
).reduction()

internal fun onMemberRemoveFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.MemberRemoveFailed,
): ChatConversationReductionV2 = state.copy(
    memberActions = state.memberActions.copy(removingId = null, error = event.message),
    bannerMessage = "移除成员失败：${event.message}",
    bannerIsError = true,
).reduction()

/* ------------------------------------------------------------------------- */
/* Group-DM rename                                                            */
/* ------------------------------------------------------------------------- */

internal fun onToggleRename(state: ChatConversationStateV2): ChatConversationReductionV2 {
    val actions = state.memberActions
    if (actions.renaming) return state.reduction()
    if (actions.renameOpen) {
        return state.copy(
            memberActions = actions.copy(renameOpen = false, renameText = "", error = null),
        ).reduction()
    }
    return state.copy(
        memberActions = actions.copy(
            renameOpen = true,
            renameText = state.channel?.title.orEmpty(),
            error = null,
        ),
    ).reduction()
}

internal fun onRenameTextChanged(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RenameTextChanged,
): ChatConversationReductionV2 = state.copy(
    memberActions = state.memberActions.copy(renameText = event.value, error = null),
).reduction()

internal fun onSubmitRename(state: ChatConversationStateV2): ChatConversationReductionV2 {
    val actions = state.memberActions
    if (actions.renaming) return state.reduction()
    val name = actions.renameText.trim()
    if (name.isEmpty()) {
        return state.copy(
            memberActions = actions.copy(error = "频道名称不能为空"),
        ).reduction()
    }
    if (name == state.channel?.title) {
        return state.copy(
            memberActions = actions.copy(error = "频道名称没有变化"),
        ).reduction()
    }
    return state.copy(
        memberActions = actions.copy(renaming = true, error = null),
    ).reduction(ChatConversationEffectV2.RenameChannel(name))
}

internal fun onRenameSettled(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RenameSettled,
): ChatConversationReductionV2 = state.copy(
    channel = state.channel?.copy(title = event.name),
    memberActions = ChatMemberActionsStateV2(),
    bannerMessage = "频道已重命名为「${event.name}」",
    bannerIsError = false,
).reduction()

internal fun onRenameFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RenameFailed,
): ChatConversationReductionV2 = state.copy(
    memberActions = state.memberActions.copy(renaming = false, error = event.message),
    bannerMessage = "频道改名失败：${event.message}",
    bannerIsError = true,
).reduction()

/* ------------------------------------------------------------------------- */
/* Flag                                                                       */
/* ------------------------------------------------------------------------- */

internal fun onOpenFlag(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.OpenFlag,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (!message.canFlag) return state.reduction()
    val needsReasons = state.flagDialog.reasons.isEmpty()
    return state.copy(
        flagDialog = ChatFlagDialogStateV2(
            messageId = event.messageId,
            reasons = state.flagDialog.reasons,
            loading = needsReasons,
            loadError = null,
        ),
    ).reduction(
        *if (needsReasons) {
            arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadFlagReasons)
        } else {
            emptyArray()
        },
    )
}

internal fun onCloseFlag(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (state.flagDialog.submitting) return state.reduction()
    return state.copy(flagDialog = ChatFlagDialogStateV2(reasons = state.flagDialog.reasons))
        .reduction()
}

internal fun onFlagReasonsLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.FlagReasonsLoaded,
): ChatConversationReductionV2 = state.copy(
    flagDialog = state.flagDialog.copy(
        reasons = event.reasons,
        loading = false,
        loadError = null,
    ),
).reduction()

internal fun onFlagReasonsFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.FlagReasonsFailed,
): ChatConversationReductionV2 = state.copy(
    flagDialog = state.flagDialog.copy(loading = false, loadError = event.message),
).reduction()

internal fun onSubmitFlag(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    val dialog = state.flagDialog
    val messageId = dialog.messageId ?: return state.reduction()
    if (dialog.submitting) return state.reduction()
    val reason = dialog.reasons.firstOrNull { it.id == dialog.selectedReasonId }
        ?: return state.copy(
            flagDialog = dialog.copy(error = "请选择举报理由"),
        ).reduction()
    if (reason.requireMessage && dialog.note.isBlank()) {
        return state.copy(
            flagDialog = dialog.copy(error = "该举报理由需要补充说明"),
        ).reduction()
    }
    return state.copy(
        flagDialog = dialog.copy(submitting = true, error = null),
    ).reduction(
        ChatConversationEffectV2.Flag(
            messageId = messageId,
            flagTypeId = reason.id,
            note = dialog.note.trim().takeIf(String::isNotBlank),
        ),
    )
}

internal fun onFlagSettled(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.FlagSettled,
): ChatConversationReductionV2 {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(flagged = true) else it
    }
    val threadMessages = state.threadDetail.messages.map {
        if (it.id == event.messageId) it.copy(flagged = true) else it
    }
    return state.copy(
        messages = messages,
        threadDetail = state.threadDetail.copy(messages = threadMessages),
        flagDialog = ChatFlagDialogStateV2(reasons = state.flagDialog.reasons),
        bannerMessage = "已提交举报",
        bannerIsError = false,
    ).reduction()
}

internal fun onFlagFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.FlagFailed,
): ChatConversationReductionV2 = state.copy(
    // The server's 403/429 text stays in the sheet verbatim so the reader can act on it.
    flagDialog = state.flagDialog.copy(submitting = false, error = event.message),
).reduction()

/* ------------------------------------------------------------------------- */
/* Bookmark                                                                   */
/* ------------------------------------------------------------------------- */

internal fun onToggleBookmark(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ToggleBookmark,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (message.id in state.bookmarkPendingIds) return state.reduction()
    return state.copy(
        // No optimistic flip: the saved state only changes when the server answers, so the menu
        // never shows a bookmark the server did not create.
        bookmarkPendingIds = state.bookmarkPendingIds + message.id,
    ).reduction(
        if (message.bookmarked) {
            ChatConversationEffectV2.Unbookmark(message.id, message.bookmarkId)
        } else {
            ChatConversationEffectV2.Bookmark(message.id)
        },
    )
}

internal fun onBookmarkSettled(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.BookmarkSettled,
): ChatConversationReductionV2 {
    val saved = event.bookmarkId != null
    val messages = state.messages.map {
        if (it.id == event.messageId) {
            it.copy(bookmarked = saved, bookmarkId = event.bookmarkId)
        } else {
            it
        }
    }
    return state.copy(
        messages = messages,
        bookmarkPendingIds = state.bookmarkPendingIds - event.messageId,
        bannerMessage = if (saved) "已收藏消息" else "已取消收藏",
        bannerIsError = false,
    ).reduction()
}

internal fun onBookmarkFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.BookmarkFailed,
): ChatConversationReductionV2 {
    return state.copy(
        bookmarkPendingIds = state.bookmarkPendingIds - event.messageId,
        bannerMessage = "收藏操作失败：${event.message}",
        bannerIsError = true,
    ).reduction()
}
