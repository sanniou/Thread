package ai.saniou.thread.domain.model.forum

enum class PostDraftTargetKind { CHANNEL, TOPIC }

data class PostDraftKey(
    val sourceId: String,
    val targetKind: PostDraftTargetKind,
    val targetId: String,
) {
    val stableKey: String get() = "$sourceId:${targetKind.name.lowercase()}:$targetId"

    init {
        require(sourceId.isNotBlank())
        require(targetId.isNotBlank())
    }
}

data class SavedPostDraft(
    val version: Int = CURRENT_VERSION,
    val key: PostDraftKey,
    val draft: PostDraft,
    val updatedAtEpochMillis: Long,
) {
    companion object {
        /**
         * Version 3 adds topic tags. Version 2 stores an ordered attachment list; version 1
         * documents (one optional `attachment`) still decode: their single file becomes the
         * list's first entry. Missing tag fields decode as an empty list.
         */
        const val CURRENT_VERSION = 3
    }
}
