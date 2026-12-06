package ai.saniou.thread.v2.chat

/**
 * New-conversation half of the chat-list reducer: the group-DM / 1:1 creation form.
 *
 * The server decides whether the result is a group DM (`CFluxDo/lib/services/discourse/_chat.dart:36-63`),
 * so this reducer only validates the recipient list and never assumes the shape of the channel it
 * gets back — it re-reads the channel list and opens whatever id the server returned.
 */
object ChatNewChatReducerV2 {
    internal fun onShow(state: ChatListStateV2): ChatListReductionV2 = state.copy(
        newChat = ChatNewChatDialogV2(selfUsername = state.selfUsername),
    ).reduction()

    internal fun onDismiss(state: ChatListStateV2): ChatListReductionV2 =
        state.copy(newChat = null, creatingChat = false).reduction()

    internal fun onRecipientsChanged(
        state: ChatListStateV2,
        event: ChatListEventV2.NewChatRecipientsChanged,
    ): ChatListReductionV2 = state.updateNewChat { copy(recipients = event.value, error = null) }

    internal fun onNameChanged(
        state: ChatListStateV2,
        event: ChatListEventV2.NewChatNameChanged,
    ): ChatListReductionV2 = state.updateNewChat { copy(name = event.value, error = null) }

    internal fun onSubmit(state: ChatListStateV2): ChatListReductionV2 {
        val dialog = state.newChat ?: return state.reduction()
        if (dialog.recipientList.isEmpty()) {
            return state.updateNewChat { copy(error = "请填写至少一位收件人") }
        }
        if (dialog.duplicateRecipients.isNotEmpty()) {
            return state.updateNewChat {
                copy(error = "收件人重复：${dialog.duplicateRecipients.joinToString("、")}")
            }
        }
        val self = dialog.selfRecipient
        if (self != null) {
            return state.updateNewChat { copy(error = "不能把自己加进新会话：@$self") }
        }
        return state.copy(creatingChat = true).reduction(
            ChatListEffectV2.CreateDirectMessageChannel(
                usernames = dialog.recipientList,
                name = dialog.name.trim().takeIf(String::isNotBlank),
            ),
        )
    }

    internal fun onCreated(
        state: ChatListStateV2,
        event: ChatListEventV2.NewChatCreated,
    ): ChatListReductionV2 = state.copy(
        newChat = null,
        creatingChat = false,
        tab = ChatListTabV2.DirectMessages,
        pendingOpenChannelId = event.channelId,
        bannerMessage = "已创建会话",
        bannerIsError = false,
    ).reduction(ChatListEffectV2.LoadChannels)

    internal fun onFailed(
        state: ChatListStateV2,
        event: ChatListEventV2.NewChatFailed,
    ): ChatListReductionV2 = state.copy(creatingChat = false).updateNewChat {
        copy(error = event.message)
    }

}

/** Applies [transform] to the open sheet; a closed sheet ignores the event. */
internal fun ChatListStateV2.updateNewChat(
    transform: ChatNewChatDialogV2.() -> ChatNewChatDialogV2,
): ChatListReductionV2 {
    val dialog = newChat ?: return reduction()
    if (creatingChat) return reduction()
    return copy(newChat = dialog.transform()).reduction()
}
