package ai.saniou.thread.v2.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
internal fun onComposerChanged(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ComposerChanged,
): ChatConversationReductionV2 {
    if (state.composer.sending) return state.reduction()
    return state.copy(
        composer = state.composer.copy(text = event.text, failed = null),
    ).reduction(
        ChatConversationEffectV2.ScheduleDraftSave,
        ChatConversationEffectV2.SendTyping(true),
    )
}

internal fun onClearThreadTarget(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    val threadId = state.composer.threadId
    val effects = buildList {
        if (threadId != null) add(ChatConversationEffectV2.ClearThreadDraft(threadId))
        add(ChatConversationEffectV2.ScheduleDraftSave)
    }
    return state.copy(
        composer = state.composer.copy(threadId = null, threadTitle = null),
    ).reduction(*effects.toTypedArray())
}

internal fun onStartEdit(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.StartEdit,
): ChatConversationReductionV2 {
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
                ChatPendingAttachmentV2(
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

internal fun onCancelEdit(state: ChatConversationStateV2): ChatConversationReductionV2 {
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
    ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
}

internal fun onSend(state: ChatConversationStateV2): ChatConversationReductionV2 {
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
            ChatConversationEffectV2.Edit(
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
            ChatConversationEffectV2.Send(
                pendingId = pendingId,
                text = composer.text,
                threadId = composer.threadId,
                uploadIds = composer.uploadIds,
            ),
        )
        composer.threadId?.let { add(ChatConversationEffectV2.ClearThreadDraft(it)) }
        add(ChatConversationEffectV2.ScheduleDraftSave)
    }
    return state.copy(
        messages = state.messages + pending,
        pendingSendSeq = seq,
        composer = ChatComposerV2(),
        focusMessageId = null,
        bannerMessage = null,
        bannerIsError = false,
    ).reduction(*effects.toTypedArray())
}

internal fun onSendSucceeded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.SendSucceeded,
): ChatConversationReductionV2 {
    val pending = state.message(event.pendingId)
        ?: return state.copy(
            composer = state.composer.copy(sending = false),
        ).reduction()
    if (event.messageId.isBlank()) {
        return onSendFailed(
            state,
            ChatConversationEventV2.SendFailed(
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
        add(ChatConversationEffectV2.ScheduleDraftSave)
        if (state.threadPanelOpen && pending.threadId != null) {
            add(ChatConversationEffectV2.LoadThreads)
        }
    }
    return state.copy(
        messages = messages,
        composer = state.composer.copy(sending = false),
    ).reduction(*effects.toTypedArray())
}

internal fun onSendFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.SendFailed,
): ChatConversationReductionV2 {
    val pending = state.message(event.pendingId)
        ?: return state.copy(
            composer = state.composer.copy(sending = false),
        ).reduction()
    val messages = state.messages.filterNot { it.id == event.pendingId }
    return state.copy(
        messages = messages,
        composer = state.composer.copy(
            sending = false,
            failed = ChatFailedSendV2(
                text = pending.body,
                threadId = pending.threadId,
                uploadIds = pending.uploadIds,
            ),
        ),
    ).reduction()
}

internal fun onRetryFailedSend(state: ChatConversationStateV2): ChatConversationReductionV2 {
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
        ChatConversationEffectV2.Send(
            pendingId = pendingId,
            text = failed.text,
            threadId = failed.threadId,
            uploadIds = failed.uploadIds,
        ),
    )
}

internal fun onEditSucceeded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.EditSucceeded,
): ChatConversationReductionV2 {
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
        ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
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
    ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
}

internal fun onEditFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.EditFailed,
): ChatConversationReductionV2 = state.copy(
    composer = state.composer.copy(sending = false),
    bannerMessage = "保存修改失败：${event.message}",
    bannerIsError = true,
).reduction()

internal fun onDraftLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.DraftLoaded,
): ChatConversationReductionV2 {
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
                ChatPendingAttachmentV2(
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.ThreadDraftLoaded,
): ChatConversationReductionV2 {
    if (state.composer.threadId != event.threadId) return state.reduction()
    if (state.composer.text.isNotBlank()) return state.reduction()
    val snapshot = event.snapshot ?: return state.reduction()
    if (snapshot.isEmpty) return state.reduction()
    return state.copy(
        composer = state.composer.copy(
            text = snapshot.message,
            attachments = snapshot.uploadIds.mapIndexed { index, uploadId ->
                ChatPendingAttachmentV2(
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

