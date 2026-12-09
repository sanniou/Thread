package ai.saniou.thread.feature.readlater

import ai.saniou.thread.feature.shell.WorkbenchRoute
import ai.saniou.thread.feature.shell.WorkbenchRoutes

/**
 * Route grammar for one 稍后读 row, kept next to the row that produces it.
 *
 * The stored `sourceType` is the writer's own vocabulary (`Topic` / `Comment` /
 * `Article`), so the target kind is never re-guessed from the title or the URL.
 * A row with an unknown source type returns null: the list still shows it, but
 * no control promises a destination that does not exist. (A blank source or
 * target cannot reach here — [ReadLaterItem] refuses to be constructed.)
 */
internal fun readLaterRoute(row: ReadLaterRow): WorkbenchRoute? {
    val item = row.item
    return when (item.sourceType) {
        "Topic", "Comment" -> WorkbenchRoutes.thread(item.sourceId, item.targetId)
        "Article" -> WorkbenchRoutes.article(item.sourceId, item.targetId)
        else -> null
    }
}
