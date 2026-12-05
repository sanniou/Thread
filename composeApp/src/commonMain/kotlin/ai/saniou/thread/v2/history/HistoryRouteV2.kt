package ai.saniou.thread.v2.history

import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.v2.shell.WorkbenchRoute
import ai.saniou.thread.v2.shell.WorkbenchRoutes

/**
 * Route grammar for a History row, kept next to the row that produces it so the
 * shell host only dispatches what the row already knows.
 *
 * The stored item is the identity (`sourceId` + target id), never a route: the
 * route is derived here. Reader articles always live under the `feed` source id
 * the article pane expects, which is the same namespace the Library uses.
 */
internal fun historyRoute(row: HistoryRowV2): WorkbenchRoute? = when (val item = row.item) {
    is HistoryPost -> WorkbenchRoutes.thread(item.post.sourceId, item.post.id)
    is HistoryArticle -> WorkbenchRoutes.article(ReaderSourceId, item.article.id)
}

/** The shell's single namespace for reader articles (see `WorkbenchEntryV2`). */
private const val ReaderSourceId = "feed"
