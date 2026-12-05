package ai.saniou.thread.domain.model.readlater

import kotlin.time.Instant

/**
 * One "稍后读" row.
 *
 * A read-later entry is a pointer, not a copy: [targetId] plus [sourceId] and
 * [sourceType] identify the content the same way a `Bookmark` does, and the row
 * never stores the content itself. [excerpt] is what the user saw when saving, so
 * a deleted source still has a readable line in the list.
 *
 * [id] is `<sourceId>.<sourceType>.<targetId>` so the table can be keyed by the
 * identity itself: saving the same target twice updates one row instead of adding
 * a duplicate.
 */
data class ReadLaterItem(
    val id: String,
    val sourceId: String,
    val sourceType: String,
    val targetId: String,
    val title: String,
    val excerpt: String? = null,
    val url: String? = null,
    val createdAt: Instant,
) {
    init {
        require(id.isNotBlank()) { "Read-later id must not be blank" }
        require(sourceId.isNotBlank()) { "Read-later sourceId must not be blank" }
        require(sourceType.isNotBlank()) { "Read-later sourceType must not be blank" }
        require(targetId.isNotBlank()) { "Read-later targetId must not be blank" }
        require(title.isNotBlank()) { "Read-later title must not be blank" }
    }

    companion object {
        /**
         * The stored identity for a target. [sourceType] is the same vocabulary the
         * bookmark writer uses (`Topic`, `Comment`, `Article`), so a source adapter
         * that already knows its own target kind needs no new mapping.
         */
        fun idOf(sourceId: String, sourceType: String, targetId: String): String =
            "$sourceId.$sourceType.$targetId"
    }
}
