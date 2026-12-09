package ai.saniou.thread.feature.chat

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Compose-private-message dialog part of [ChatListReducer]: opening the sheet,
 * field edits, submit validation and the settled/failed transitions. Extracted so
 * the list reducer stays a list reducer.
 */
internal object ChatComposeReducer {

    internal fun onShowCompose(state: ChatListState): ChatListReduction {
        if (!state.privateMessagesSupported) return state.reduction()
        if (state.pmCompose != null) return state.reduction()
        val nextSeq = state.composeDraftSeq + 1
        return state.copy(
            pmCompose = ChatComposeDialog(
                // Discourse composer keys look like `new_private_message_<ts>`; a per-sheet
                // sequence keeps each new PM's saved draft distinct within this run.
                draftKey = "new_private_message_$nextSeq",
                selfUsername = state.selfUsername,
            ),
            composeDraftSeq = nextSeq,
            pendingArchiveId = null,
        ).reduction()
    }

    internal fun onRecipientRemoved(
        state: ChatListState,
        event: ChatListEvent.ComposeRecipientRemoved,
    ): ChatListReduction {
        val dialog = state.pmCompose ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        val remaining = dialog.recipientList.filterNot {
            it.equals(event.username, ignoreCase = true)
        }
        return state.copy(
            pmCompose = dialog.copy(
                recipients = remaining.joinToString(", "),
                error = null,
            ),
        ).reduction()
    }

    internal fun onDismissCompose(state: ChatListState): ChatListReduction {
        val dialog = state.pmCompose ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        return state.copy(pmCompose = null).reduction()
    }

    internal fun onSubmitCompose(state: ChatListState): ChatListReduction {
        val dialog = state.pmCompose ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        val error = when {
            dialog.recipientList.isEmpty() -> "请填写至少一位收件人"
            dialog.duplicateRecipients.isNotEmpty() ->
                "收件人重复：${dialog.duplicateRecipients.joinToString("、")}"
            dialog.selfRecipient != null -> "不能给自己发私信：${dialog.selfRecipient}"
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
            ChatListEffect.ComposePrivateMessage(
                recipients = next.recipientList,
                title = next.title,
                body = next.body,
                draftKey = next.draftKey,
            ),
        )
    }

    internal fun onComposeSettled(state: ChatListState): ChatListReduction = state.copy(
        pmCompose = null,
        tab = ChatListTab.PrivateMessages,
        pmFolder = ChatPmFolder.Inbox,
        pmItems = emptyList(),
        pmPhase = ChatListPhase.Loading,
        pmError = null,
        pmNextToken = null,
        pmLoadingMore = false,
        bannerMessage = "私信已发送",
        bannerIsError = false,
    ).reduction(
        ChatListEffect.LoadPrivateMessages(
            folder = ChatPmFolder.Inbox,
            anchor = PageAnchor.Start,
            append = false,
        ),
    )

    internal fun onComposeFailed(
        state: ChatListState,
        event: ChatListEvent.ComposeFailed,
    ): ChatListReduction {
        val dialog = state.pmCompose ?: return state.reduction()
        return state.copy(pmCompose = dialog.copy(saving = false, error = event.message))
            .reduction()
    }
}

internal fun ChatListState.updateCompose(
    transform: ChatComposeDialog.() -> ChatComposeDialog,
): ChatListReduction {
    val dialog = pmCompose ?: return reduction()
    if (dialog.saving) return reduction()
    return copy(pmCompose = dialog.transform().copy(error = null)).reduction()
}
