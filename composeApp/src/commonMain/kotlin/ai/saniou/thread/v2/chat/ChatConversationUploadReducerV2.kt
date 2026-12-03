package ai.saniou.thread.v2.chat

/**
 * Composer attachment and typing-presence transitions.
 *
 * An attachment is never treated as sendable before the server returns an upload id;
 * a failed upload stays visible on its chip and keeps `canSend` false, so a send can
 * not silently drop the file. Typing users are always a server answer — nothing here
 * invents a name or an animation.
 */
internal fun onPickAttachment(state: ChatConversationStateV2): ChatConversationReductionV2 {
    if (!state.attachmentsSupported || state.composer.sending) return state.reduction()
    return state.reduction(ChatConversationEffectV2.PickAttachment)
}

internal fun onAttachmentChosen(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.AttachmentChosen,
): ChatConversationReductionV2 {
    if (!state.attachmentsSupported) return state.reduction()
    if (state.composer.attachments.any { it.localId == event.localId }) return state.reduction()
    val pending = ChatPendingAttachmentV2(
        localId = event.localId,
        fileName = event.fileName,
        sizeBytes = event.sizeBytes,
        uploading = true,
    )
    return state.copy(
        composer = state.composer.copy(
            attachments = state.composer.attachments + pending,
            failed = null,
        ),
        bannerMessage = null,
        bannerIsError = false,
    ).reduction()
}

internal fun onAttachmentUploadProgress(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.AttachmentUploadProgress,
): ChatConversationReductionV2 {
    val attachments = state.composer.attachments.map { attachment ->
        if (attachment.localId != event.localId) {
            attachment
        } else {
            attachment.copy(progressFraction = event.fraction?.coerceIn(0f, 1f))
        }
    }
    return state.copy(composer = state.composer.copy(attachments = attachments)).reduction()
}

internal fun onAttachmentUploaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.AttachmentUploaded,
): ChatConversationReductionV2 {
    val attachments = state.composer.attachments.map { attachment ->
        if (attachment.localId != event.localId) {
            attachment
        } else {
            attachment.copy(
                uploadId = event.upload.id,
                fileName = event.upload.fileName.takeIf { it.isNotBlank() }
                    ?: attachment.fileName,
                uploading = false,
                failed = null,
                progressFraction = 1f,
            )
        }
    }
    return state.copy(composer = state.composer.copy(attachments = attachments)).reduction()
}

internal fun onAttachmentUploadFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.AttachmentUploadFailed,
): ChatConversationReductionV2 {
    val attachments = state.composer.attachments.map { attachment ->
        if (attachment.localId != event.localId) {
            attachment
        } else {
            attachment.copy(uploading = false, failed = event.message)
        }
    }
    return state.copy(
        composer = state.composer.copy(attachments = attachments),
        bannerMessage = "附件上传失败：${event.message}",
        bannerIsError = true,
    ).reduction()
}

internal fun onRemoveAttachment(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.RemoveAttachment,
): ChatConversationReductionV2 = state.copy(
    composer = state.composer.copy(
        attachments = state.composer.attachments.filterNot { it.localId == event.localId },
    ),
).reduction()

internal fun onAttachmentPickFailed(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.AttachmentPickFailed,
): ChatConversationReductionV2 = state.copy(
    bannerMessage = event.message,
    bannerIsError = true,
).reduction()
