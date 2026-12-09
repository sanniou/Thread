package ai.saniou.thread.feature.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
internal fun onToggleReaction(
    state: ChatConversationState,
    event: ChatConversationEvent.ToggleReaction,
): ChatConversationReduction {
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
        message.reactions + ChatReaction(emoji = event.emoji, count = 1, reacted = true)
    }
    val messages = state.messages.map {
        if (it.id == message.id) it.copy(reactions = updated) else it
    }
    return state.copy(messages = messages).reduction(
        ChatConversationEffect.React(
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
    state: ChatConversationState,
    event: ChatConversationEvent.ReactionFailed,
): ChatConversationReduction {
    val message = state.message(event.messageId) ?: return state.reduction()
    val reactions = if (event.wasReacted && message.reactions.none { it.emoji == event.emoji }) {
        message.reactions + ChatReaction(emoji = event.emoji, count = 1, reacted = true)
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
    state: ChatConversationState,
    event: ChatConversationEvent.RequestDelete,
): ChatConversationReduction {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (!message.canDelete || state.deleting) return state.reduction()
    return state.copy(confirmDeleteId = message.id).reduction()
}

internal fun onConfirmDelete(state: ChatConversationState): ChatConversationReduction {
    val id = state.confirmDeleteId ?: return state.reduction()
    if (state.deleting) return state.reduction()
    return state.copy(deleting = true).reduction(ChatConversationEffect.Delete(id))
}

internal fun onDeleted(
    state: ChatConversationState,
    event: ChatConversationEvent.Deleted,
): ChatConversationReduction {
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
    state: ChatConversationState,
    event: ChatConversationEvent.RestoreMessage,
): ChatConversationReduction {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (!message.canRestore) return state.reduction()
    return state.reduction(ChatConversationEffect.Restore(message.id))
}

internal fun onRestored(
    state: ChatConversationState,
    event: ChatConversationEvent.Restored,
): ChatConversationReduction {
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
    state: ChatConversationState,
    event: ChatConversationEvent.CopyMessage,
): ChatConversationReduction {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (message.body.isBlank()) return state.reduction()
    return state.reduction(ChatConversationEffect.CopyText(message.body))
}

