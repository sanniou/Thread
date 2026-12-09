package ai.saniou.thread.feature.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
internal fun onComposerChanged(
    state: ChatConversationState,
    event: ChatConversationEvent.ComposerChanged,
): ChatConversationReduction {
    if (state.composer.sending) return state.reduction()
    return state.copy(
        composer = state.composer.copy(text = event.text, failed = null),
    ).reduction(
        ChatConversationEffect.ScheduleDraftSave,
        ChatConversationEffect.SendTyping(true),
    )
}

internal fun onClearThreadTarget(
    state: ChatConversationState,
): ChatConversationReduction {
    val threadId = state.composer.threadId
    val effects = buildList {
        if (threadId != null) add(ChatConversationEffect.ClearThreadDraft(threadId))
        add(ChatConversationEffect.ScheduleDraftSave)
    }
    return state.copy(
        composer = state.composer.copy(threadId = null, threadTitle = null),
    ).reduction(*effects.toTypedArray())
}

internal fun onStartEdit(
    state: ChatConversationState,
    event: ChatConversationEvent.StartEdit,
): ChatConversationReduction {
    val message = state.message(event.messageId) ?: return state.reduction()
    if (!message.canEdit) return state.reduction()
    if (state.composer.editingId == message.id) return state.reduction()
    return state.copy(
        composer = state.composer.copy(
            text = message.body,
            editingId = message.id,
            editBackup = state.composer.text,
            threadId = null,
            threadTitle = null,
            failed = null,
            editBackupAttachments = state.composer.attachments,
            attachments = message.uploadIds.mapIndexed { index, uploadId ->
                ChatPendingAttachment(
                    localId = "edit:${message.id}:$index",
                    fileName = "已附带的附件 ${index + 1}",
                    uploadId = uploadId,
                    existing = true,
                    progressFraction = 1f,
                )
            },
        ),
        bannerMessage = null,
        bannerIsError = false,
    ).reduction()
}

internal fun onCancelEdit(state: ChatConversationState): ChatConversationReduction {
    if (!state.composer.isEditing) return state.reduction()
    return state.copy(
        composer = state.composer.copy(
            text = state.composer.editBackup,
            editingId = null,
            editBackup = "",
            attachments = state.composer.editBackupAttachments,
            editBackupAttachments = emptyList(),
            sending = false,
        ),
    ).reduction(ChatConversationEffect.ScheduleDraftSave)
}

internal fun onSend(state: ChatConversationState): ChatConversationReduction {
    val composer = state.composer
    if (composer.sending) return state.reduction()
    if (composer.isEditing) {
        val editingId = composer.editingId ?: return state.reduction()
        if (composer.text.isBlank() && composer.attachments.isEmpty()) {
            return state.copy(
                bannerMessage = "消息不能为空",
                bannerIsError = true,
            ).reduction()
        }
        if (!composer.attachmentsReady || composer.uploadingAttachments) {
            return state.copy(
                bannerMessage = "附件仍在上传，暂时不能发送",
                bannerIsError = true,
            ).reduction()
        }
        return state.copy(
            composer = composer.copy(sending = true),
        ).reduction(
            ChatConversationEffect.Edit(
                messageId = editingId,
                text = composer.text,
                uploadIds = composer.uploadIds,
            ),
        )
    }
    if (!composer.canSend) return state.reduction()
    val seq = state.pendingSendSeq + 1
    val pendingId = "local:$seq"
    val pending = ChatMessageV2(
        id = pendingId,
        channelId = state.channelId,
        authorName = "我",
        body = composer.text,
        timeLabel = "发送中",
        createdAtMs = state.messages.lastOrNull()?.createdAtMs?.plus(1) ?: 0L,
        own = true,
        pending = true,
        threadId = composer.threadId,
        uploadIds = composer.uploadIds,
    )
    val effects = buildList {
        add(
            ChatConversationEffect.Send(
                pendingId = pendingId,
                text = composer.text,
                threadId = composer.threadId,
                uploadIds = composer.uploadIds,
            ),
        )
        composer.threadId?.let { add(ChatConversationEffect.ClearThreadDraft(it)) }
        add(ChatConversationEffect.ScheduleDraftSave)
    }
    return state.copy(
        messages = state.messages + pending,
        pendingSendSeq = seq,
        composer = ChatComposer(),
        focusMessageId = null,
        bannerMessage = null,
        bannerIsError = false,
    ).reduction(*effects.toTypedArray())
}

internal fun onSendSucceeded(
    state: ChatConversationState,
    event: ChatConversationEvent.SendSucceeded,
): ChatConversationReduction {
    val pending = state.message(event.pendingId)
        ?: return state.copy(
            composer = state.composer.copy(sending = false),
        ).reduction()
    if (event.messageId.isBlank()) {
        return onSendFailed(
            state,
            ChatConversationEvent.SendFailed(
                pendingId = event.pendingId,
                message = "来源没有返回消息 ID",
            ),
        )
    }
    val confirmed = pending.copy(
        id = event.messageId,
        pending = false,
        timeLabel = "刚刚",
        deleted = false,
    )
    val messages = state.messages.map {
        if (it.id == event.pendingId) confirmed else it
    }
    val effects = buildList {
        add(ChatConversationEffect.ScheduleDraftSave)
        if (state.threadPanelOpen && pending.threadId != null) {
            add(ChatConversationEffect.LoadThreads)
        }
    }
    return state.copy(
        messages = messages,
        composer = state.composer.copy(sending = false),
    ).reduction(*effects.toTypedArray())
}

internal fun onSendFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.SendFailed,
): ChatConversationReduction {
    val pending = state.message(event.pendingId)
        ?: return state.copy(
            composer = state.composer.copy(sending = false),
        ).reduction()
    val messages = state.messages.filterNot { it.id == event.pendingId }
    return state.copy(
        messages = messages,
        composer = state.composer.copy(
            sending = false,
            failed = ChatFailedSend(
                text = pending.body,
                threadId = pending.threadId,
                uploadIds = pending.uploadIds,
            ),
        ),
    ).reduction()
}

internal fun onRetryFailedSend(state: ChatConversationState): ChatConversationReduction {
    val failed = state.composer.failed ?: return state.reduction()
    if (state.composer.sending) return state.reduction()
    val seq = state.pendingSendSeq + 1
    val pendingId = "local:$seq"
    val pending = ChatMessageV2(
        id = pendingId,
        channelId = state.channelId,
        authorName = "我",
        body = failed.text,
        timeLabel = "发送中",
        createdAtMs = state.messages.lastOrNull()?.createdAtMs?.plus(1) ?: 0L,
        own = true,
        pending = true,
        threadId = failed.threadId,
        uploadIds = failed.uploadIds,
    )
    return state.copy(
        messages = state.messages + pending,
        pendingSendSeq = seq,
        composer = state.composer.copy(failed = null),
    ).reduction(
        ChatConversationEffect.Send(
            pendingId = pendingId,
            text = failed.text,
            threadId = failed.threadId,
            uploadIds = failed.uploadIds,
        ),
    )
}

internal fun onEditSucceeded(
    state: ChatConversationState,
    event: ChatConversationEvent.EditSucceeded,
): ChatConversationReduction {
    val message = state.message(event.messageId)
        ?: return state.copy(
            composer = state.composer.copy(
                text = "",
                editingId = null,
                editBackup = "",
                attachments = emptyList(),
                editBackupAttachments = emptyList(),
                sending = false,
            ),
            bannerMessage = "已保存修改，但该消息不在当前窗口",
            bannerIsError = false,
        ).reduction(ChatConversationEffect.ScheduleDraftSave)
    val messages = state.messages.map {
        if (it.id == event.messageId) {
            message.copy(
                body = state.composer.text,
                edited = true,
                uploadIds = state.composer.uploadIds,
            )
        } else {
            it
        }
    }
    return state.copy(
        messages = messages,
        composer = state.composer.copy(
            text = "",
            editingId = null,
            editBackup = "",
            attachments = emptyList(),
            editBackupAttachments = emptyList(),
            sending = false,
        ),
        bannerMessage = "已保存修改",
        bannerIsError = false,
    ).reduction(ChatConversationEffect.ScheduleDraftSave)
}

internal fun onEditFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.EditFailed,
): ChatConversationReduction = state.copy(
    composer = state.composer.copy(sending = false),
    bannerMessage = "保存修改失败：${event.message}",
    bannerIsError = true,
).reduction()

internal fun onDraftLoaded(
    state: ChatConversationState,
    event: ChatConversationEvent.DraftLoaded,
): ChatConversationReduction {
    if (state.draftLoaded) return state.reduction()
    val snapshot = event.snapshot
    if (snapshot == null || snapshot.isEmpty || state.composer.isEditing ||
        state.composer.text.isNotBlank()
    ) {
        return state.copy(draftLoaded = true).reduction()
    }
    val threadTitle = snapshot.threadId?.let { id ->
        state.threads.firstOrNull { it.id == id }?.title
    }
    // `replyToMessageId` is preserved by the server draft, but the committed
    // send endpoint has no reply parameter; restoring a visible reply chip
    // would promise context the sent message cannot carry.
    return state.copy(
        draftLoaded = true,
        draftRestored = true,
        composer = state.composer.copy(
            text = snapshot.message,
            threadId = snapshot.threadId,
            threadTitle = threadTitle,
            attachments = snapshot.uploadIds.mapIndexed { index, uploadId ->
                ChatPendingAttachment(
                    localId = "draft:$index",
                    fileName = "草稿附件 ${index + 1}",
                    uploadId = uploadId,
                    existing = true,
                    progressFraction = 1f,
                )
            },
        ),
    ).reduction()
}

internal fun onThreadDraftLoaded(
    state: ChatConversationState,
    event: ChatConversationEvent.ThreadDraftLoaded,
): ChatConversationReduction {
    if (state.composer.threadId != event.threadId) return state.reduction()
    if (state.composer.text.isNotBlank()) return state.reduction()
    val snapshot = event.snapshot ?: return state.reduction()
    if (snapshot.isEmpty) return state.reduction()
    return state.copy(
        composer = state.composer.copy(
            text = snapshot.message,
            attachments = snapshot.uploadIds.mapIndexed { index, uploadId ->
                ChatPendingAttachment(
                    localId = "thread-draft:$index",
                    fileName = "草稿附件 ${index + 1}",
                    uploadId = uploadId,
                    existing = true,
                    progressFraction = 1f,
                )
            },
        ),
    ).reduction()
}

