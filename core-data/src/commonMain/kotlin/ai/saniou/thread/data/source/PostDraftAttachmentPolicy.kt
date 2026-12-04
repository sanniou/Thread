package ai.saniou.thread.data.source

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft

/**
 * One attachment policy shared by every posting connector.
 *
 * A source that accepts only one file must reject a longer list with an explicit error
 * instead of publishing the first file and dropping the rest. The message names the source
 * and the real counts so the composer can show it verbatim.
 */
internal fun PostDraft.requireAttachmentsWithinLimit(
    sourceLabel: String,
    limit: Int,
): List<PostAttachment> {
    val files = resolvedAttachments
    require(files.size <= limit) {
        if (limit <= 1) {
            "$sourceLabel 每条内容只能附带 1 个附件，当前 ${files.size} 个，请先移除多余的文件"
        } else {
            "$sourceLabel 每条内容最多附带 $limit 个附件，当前 ${files.size} 个"
        }
    }
    return files
}
