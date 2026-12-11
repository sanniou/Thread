package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply

/** The source a stored history row belongs to; empty for rows without a forum source. */
internal fun HistoryItem.sourceIdOrEmpty(): String = when (this) {
    is HistoryPost -> post.sourceId
    is HistoryArticle -> article.feedSourceId
    is HistoryReply -> sourceId
}

/**
 * The stored title, with the payload's blank-field sentinel treated as absent.
 *
 * History rows are written from a `Topic` snapshot, so an A岛 topic whose title was left
 * blank stores the literal 无标题. Normalizing here keeps the library and the home grid from
 * printing the sentinel as if it were the reader's own title; the rows keep their existing
 * honest fallback for a genuinely absent title.
 */
internal fun HistoryItem.displayTitle(capabilities: SourceCapabilities): String = when (this) {
    is HistoryPost -> post.title.displayTitle(capabilities)
    is HistoryArticle -> article.title
    is HistoryReply -> topicTitle.displayTitle(capabilities)
}
