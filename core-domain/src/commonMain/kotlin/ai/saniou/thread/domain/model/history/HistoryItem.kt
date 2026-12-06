package ai.saniou.thread.domain.model.history

import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.reader.Article
import kotlin.time.Instant

sealed interface HistoryItem {
    val uniqueId: String
    val accessTime: Instant

    /**
     * The `History` table row id, when this item came from the persisted history
     * store (the v2 paged surface does; a freshly built item may not).
     *
     * It is the only identity a "remove this entry" write can use: [uniqueId] is a
     * presentation key, and the row is what the delete statement addresses. `0`
     * means "not loaded from the store", and a caller must not delete by it.
     */
    val historyId: Long get() = 0L
}

data class HistoryPost(
    val post: Topic,
    override val accessTime: Instant,
    override val historyId: Long = 0L,
    /** Floor the reader stopped at, when the row was written by a v2 read. */
    val position: Long? = null,
    /** PO-only mode the reader was in at that moment. */
    val poOnly: Boolean = false,
    /** 倒序 sort the reader was in at that moment. */
    val reverse: Boolean = false,
) : HistoryItem {
    override val uniqueId: String = "post_${post.sourceName}_${post.id}"
}

/**
 * One reply this app posted (我的回复).
 *
 * It is a local record, not a server tab: Tieba/NMB have none, so only replies
 * sent through this app appear. [postId] is null when the source returned no id;
 * the row then opens the thread itself instead of a floor.
 */
data class HistoryReply(
    val replyId: String,
    val sourceId: String,
    val topicId: String,
    val topicTitle: String,
    val postId: String?,
    val floor: Long?,
    val excerpt: String,
    override val accessTime: Instant,
) : HistoryItem {
    override val uniqueId: String = "reply_${sourceId}_$replyId"

    /** The floor is only addressable when the post id is known. */
    val canOpenAtFloor: Boolean get() = !postId.isNullOrBlank()
}

data class HistoryArticle(
    val article: Article,
    val sourceName: String,
    override val accessTime: Instant,
    override val historyId: Long = 0L,
) : HistoryItem {
    override val uniqueId: String = "article_${article.feedSourceId}_${article.id}"
}
