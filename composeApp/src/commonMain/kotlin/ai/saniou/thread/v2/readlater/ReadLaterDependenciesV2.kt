package ai.saniou.thread.v2.readlater

/**
 * The narrow port the 稍后读 tab needs.
 *
 * [load] takes one opaque keyset anchor; a token minted for another query surfaces
 * as `StalePageToken` so the store can restart. [remove] deletes one stored row by
 * its id. [openRow] is a host concern and defaults to a no-op.
 */
interface ReadLaterDependenciesV2 {
    suspend fun load(query: ReadLaterQueryV2): Result<ReadLaterPageDataV2>

    suspend fun remove(id: String): Result<Unit>

    fun openRow(row: ReadLaterRowV2) = Unit

    /** Opens the row's external link when it has one; the host owns the browser. */
    fun openLink(url: String) = Unit
}
