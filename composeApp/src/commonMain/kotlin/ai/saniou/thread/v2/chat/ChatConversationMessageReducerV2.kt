package ai.saniou.thread.v2.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
internal fun onToggleReaction(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ToggleReaction,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (message.deleted || message.pending) return state.reduction()
    val existing = message.reactions.firstOrNull { it.emoji == event.emoji }
    val wasReacted = existing?.reacted == true
    val updated = if (wasReacted) {
        message.reactions.mapNotNull { reaction ->
            when {
                reaction.emoji != event.emoji -> reaction
                reaction.count <= 1 -> null
                else -> reaction.copy(count = reaction.count - 1, reacted = false)
            }
        }
    } else if (existing != null) {
        message.reactions.map { reaction ->
            if (reaction.emoji == event.emoji) {
                reaction.copy(count = reaction.count + 1, reacted = true)
            } else {
                reaction
            }
        }
    } else {
        message.reactions + ChatReactionV2(emoji = event.emoji, count = 1, reacted = true)
    }
    val messages = state.messages.map {
        if (it.id == message.id) it.copy(reactions = updated) else it
    }
    return state.copy(messages = messages).reduction(
        ChatConversationEffectV2.React(
            messageId = message.id,
            emoji = event.emoji,
            action = if (wasReacted) {
                ChatReactionActionV2.Remove
            } else {
                ChatReactionActionV2.Add
            },
        ),
    )
}

internal fun onReactionFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ReactionFailed,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    val reactions = if (event.wasReacted && message.reactions.none { it.emoji == event.emoji }) {
        message.reactions + ChatReactionV2(emoji = event.emoji, count = 1, reacted = true)
    } else {
        message.reactions.mapNotNull { reaction ->
            when {
                reaction.emoji != event.emoji -> reaction
                event.wasReacted -> reaction.copy(count = reaction.count + 1, reacted = true)
                reaction.count <= 1 -> null
                else -> reaction.copy(count = reaction.count - 1, reacted = false)
            }
        }
    }
    val messages = state.messages.map {
        if (it.id == message.id) it.copy(reactions = reactions) else it
    }
    return state.copy(
        messages = messages,
        bannerMessage = event.message,
        bannerIsError = true,
    ).reduction()
}

internal fun onRequestDelete(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RequestDelete,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (!message.canDelete || state.deleting) return state.reduction()
    return state.copy(confirmDeleteId = message.id).reduction()
}

internal fun onConfirmDelete(state: ChatConversationStateV2): ChatConversationReductionV2 {
    val id = state.confirmDeleteId ?: return state.reduction()
    if (state.deleting) return state.reduction()
    return state.copy(deleting = true).reduction(ChatConversationEffectV2.Delete(id))
}

internal fun onDeleted(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.Deleted,
): ChatConversationReductionV2 {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(deleted = true) else it
    }
    val editing = state.composer.editingId == event.messageId
    return state.copy(
        messages = messages,
        confirmDeleteId = null,
        deleting = false,
        composer = if (editing) {
            state.composer.copy(
                text = "",
                editingId = null,
                editBackup = "",
                sending = false,
            )
        } else {
            state.composer
        },
        bannerMessage = "已删除消息",
        bannerIsError = false,
    ).reduction()
}

internal fun onRestoreMessage(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RestoreMessage,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (!message.canRestore) return state.reduction()
    return state.reduction(ChatConversationEffectV2.Restore(message.id))
}

internal fun onRestored(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.Restored,
): ChatConversationReductionV2 {
    val messages = state.messages.map {
        if (it.id == event.messageId) it.copy(deleted = false) else it
    }
    return state.copy(
        messages = messages,
        bannerMessage = "已恢复消息",
        bannerIsError = false,
    ).reduction()
}

internal fun onCopyMessage(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.CopyMessage,
): ChatConversationReductionV2 {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (message.body.isBlank()) return state.reduction()
    return state.reduction(ChatConversationEffectV2.CopyText(message.body))
}

