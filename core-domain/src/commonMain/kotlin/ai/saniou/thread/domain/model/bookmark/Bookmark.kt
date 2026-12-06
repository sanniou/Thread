package ai.saniou.thread.domain.model.bookmark

import ai.saniou.thread.domain.model.Tag
import kotlin.time.Instant

/**
 * 收藏的领域模型
 */
sealed class Bookmark(
    open val id: String,
    open val createdAt: Instant,
    open val tags: List<Tag>,
) {
    /**
     * 纯文本收藏
     */
    data class Text(
        override val id: String,
        override val createdAt: Instant,
        override val tags: List<Tag>,
        val content: String,
    ) : Bookmark(id, createdAt, tags)

    /**
     * 引用另一篇帖子的收藏
     */
    data class Quote(
        override val id: String,
        override val createdAt: Instant,
        override val tags: List<Tag>,
        val content: String,
        /**
         * Legacy target identity: the thread id for a `Topic` bookmark, the post id
         * for a `Comment` bookmark. The Tieba mirror reads it to call `addstore`.
         */
        val sourceId: String,
        val sourceType: String, // e.g., "post", "article"
        /**
         * Parent topic of a floor (`Comment`) bookmark.
         *
         * A floor bookmark's [sourceId] is the post, which names no thread; this is
         * the thread the row must open. Rows written before the column existed keep
         * `null` and are resolved through the cached `Comment` row at read time.
         */
        val topicId: String? = null,
        /** The exact post a floor bookmark points at; null for a topic bookmark. */
        val postId: String? = null,
        /** Floor number when the reader knew it, so the row can jump instead of guess. */
        val floor: Long? = null,
        /** User-given name shown instead of the excerpt; local metadata only. */
        val name: String? = null,
        /** Local reminder time; the Library surfaces due reminders and can clear them. */
        val reminderAt: Instant? = null,
    ) : Bookmark(id, createdAt, tags)

    /**
     * URL 收藏
     */
    data class Link(
        override val id: String,
        override val createdAt: Instant,
        override val tags: List<Tag>,
        val url: String,
        val title: String?,
        val description: String?,
        val favicon: String?,
    ) : Bookmark(id, createdAt, tags)

    /**
     * 图片收藏
     */
    data class Image(
        override val id: String,
        override val createdAt: Instant,
        override val tags: List<Tag>,
        val url: String,
        val width: Int?,
        val height: Int?,
    ) : Bookmark(id, createdAt, tags)

    /**
     * 媒体文件收藏 (视频/音频)
     */
    data class Media(
        override val id: String,
        override val createdAt: Instant,
        override val tags: List<Tag>,
        val url: String,
        val mimeType: String,
        val duration: Long?, // in seconds
    ) : Bookmark(id, createdAt, tags)
}
