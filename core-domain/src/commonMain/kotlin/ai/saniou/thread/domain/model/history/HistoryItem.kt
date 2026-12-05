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
) : HistoryItem {
    override val uniqueId: String = "post_${post.sourceName}_${post.id}"
}

data class HistoryArticle(
    val article: Article,
    val sourceName: String,
    override val accessTime: Instant,
    override val historyId: Long = 0L,
) : HistoryItem {
    override val uniqueId: String = "article_${article.feedSourceId}_${article.id}"
}
