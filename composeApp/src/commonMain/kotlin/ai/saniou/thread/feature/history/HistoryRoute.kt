package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.feature.shell.WorkbenchRoute
import ai.saniou.thread.feature.shell.WorkbenchRoutes

/**
 * Route grammar for a History row, kept next to the row that produces it so the
 * shell host only dispatches what the row already knows.
 *
 * The stored item is the identity (`sourceId` + target id), never a route: the
 * route is derived here. Reader articles always live under the `feed` source id
 * the article pane expects, which is the same namespace the Library uses.
 */
internal fun historyRoute(row: HistoryRow): WorkbenchRoute? = when (val item = row.item) {
    is HistoryPost -> WorkbenchRoutes.thread(
        sourceId = item.post.sourceId,
        threadId = item.post.id,
        floor = item.position,
        poOnly = item.poOnly,
        reverse = item.reverse,
    )

    is HistoryReply -> WorkbenchRoutes.thread(
        sourceId = item.sourceId,
        threadId = item.topicId,
        postId = item.postId,
        floor = item.floor,
    )

    is HistoryArticle -> WorkbenchRoutes.article(ReaderSourceId, item.article.id)
}

/** The shell's single namespace for reader articles (see `WorkbenchEntry`). */
private const val ReaderSourceId = "feed"
