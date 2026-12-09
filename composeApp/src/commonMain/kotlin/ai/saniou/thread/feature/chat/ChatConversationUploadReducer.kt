package ai.saniou.thread.feature.chat

/**
 * Composer attachment and typing-presence transitions.
 *
 * An attachment is never treated as sendable before the server returns an upload id;
 * a failed upload stays visible on its chip and keeps `canSend` false, so a send can
 * not silently drop the file. Typing users are always a server answer — nothing here
 * invents a name or an animation.
 */
internal fun onPickAttachment(state: ChatConversationState): ChatConversationReduction {
    if (!state.attachmentsSupported || state.composer.sending) return state.reduction()
    return state.reduction(ChatConversationEffect.PickAttachment)
}

internal fun onAttachmentChosen(
    state: ChatConversationState,
    event: ChatConversationEvent.AttachmentChosen,
): ChatConversationReduction {
    if (!state.attachmentsSupported) return state.reduction()
    if (state.composer.attachments.any { it.localId == event.localId }) return state.reduction()
    val pending = ChatPendingAttachment(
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
    state: ChatConversationState,
    event: ChatConversationEvent.AttachmentUploadProgress,
): ChatConversationReduction {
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
    state: ChatConversationState,
    event: ChatConversationEvent.AttachmentUploaded,
): ChatConversationReduction {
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
    state: ChatConversationState,
    event: ChatConversationEvent.AttachmentUploadFailed,
): ChatConversationReduction {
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
    state: ChatConversationState,
    event: ChatConversationEvent.RemoveAttachment,
): ChatConversationReduction = state.copy(
    composer = state.composer.copy(
        attachments = state.composer.attachments.filterNot { it.localId == event.localId },
    ),
).reduction()

internal fun onAttachmentPickFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.AttachmentPickFailed,
): ChatConversationReduction = state.copy(
    bannerMessage = event.message,
    bannerIsError = true,
).reduction()
