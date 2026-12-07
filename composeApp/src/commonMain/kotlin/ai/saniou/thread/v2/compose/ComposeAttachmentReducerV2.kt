package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.isSameFileAs

/**
 * Attachment-list rules, split out of [ComposeReducerV2]: a pick appends until the
 * source's real limit, a duplicate is refused, a failed chip can be retried or removed,
 * and a failed chip keeps submit blocked until one of those happens.
 */
internal object ComposeAttachmentReducerV2 {

    fun picked(state: ComposeStateV2, attachment: PostAttachment): ComposeReductionV2 {
        val source = state.selectedSource
        if (source?.supportsAttachments != true || state.submitting || state.success != null) {
            return state.reduction()
        }
        val limit = source.attachmentLimit
        if (state.attachments.any { it.attachment.isSameFileAs(attachment) }) {
            return state.copy(
                attachmentNotice = "「${attachment.fileName}」已在附件列表里",
            ).reduction()
        }
        if (state.attachments.size >= limit) {
            val message = if (limit <= 1) {
                "${source.name} 每条内容只能附加 1 个文件"
            } else {
                "${source.name} 每条内容最多附加 $limit 个文件"
            }
            return state.copy(attachmentNotice = message).reduction()
        }
        val next = state.copy(
            attachments = state.attachments + ComposeAttachmentV2(attachment),
            attachmentNotice = null,
            error = null,
            draftError = null,
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    fun removed(state: ComposeStateV2, index: Int): ComposeReductionV2 {
        if (state.submitting || index !in state.attachments.indices) return state.reduction()
        val next = state.copy(
            attachments = state.attachments.filterIndexed { position, _ -> position != index },
            attachmentNotice = null,
            error = null,
            draftError = null,
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    fun retried(state: ComposeStateV2, index: Int): ComposeReductionV2 {
        if (state.submitting || index !in state.attachments.indices) return state.reduction()
        return state.copy(
            attachments = state.attachments.mapIndexed { position, chip ->
                if (position == index) chip.copy(failed = false) else chip
            },
            attachmentNotice = null,
        ).reduction()
    }

    fun pick(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting || state.success != null) return state.reduction()
        if (state.selectedSource?.supportsAttachments != true) return state.reduction()
        return state.reduction(ComposeEffectV2.PickAttachment)
    }

    /** Media picker; a source that only accepts images keeps the image picker. */
    fun pickMedia(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting || state.success != null) return state.reduction()
        if (state.selectedSource?.supportsMedia != true) return state.reduction()
        return state.reduction(ComposeEffectV2.PickMedia)
    }
}

/** The file the aggregate byte counter stopped inside, or -1 when it cannot be known. */
internal fun ComposeStateV2.failedAttachmentIndex(): Int {
    val uploaded = uploadedBytes ?: return -1
    var offset = 0L
    attachments.forEachIndexed { index, chip ->
        val start = offset
        val end = start + chip.attachment.bytes.size
        if (uploaded >= start && uploaded < end) return index
        offset = end
    }
    return -1
}
