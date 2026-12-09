package ai.saniou.thread.feature.readlater

/**
 * The narrow port the 稍后读 tab needs.
 *
 * [load] takes one opaque keyset anchor; a token minted for another query surfaces
 * as `StalePageToken` so the store can restart. [remove] deletes one stored row by
 * its id. [openRow] is a host concern and defaults to a no-op.
 */
interface ReadLaterDependencies {
    suspend fun load(query: ReadLaterQuery): Result<ReadLaterPageData>

    suspend fun remove(id: String): Result<Unit>

    fun openRow(row: ReadLaterRow) = Unit

    /** Opens the row's external link when it has one; the host owns the browser. */
    fun openLink(url: String) = Unit
}
