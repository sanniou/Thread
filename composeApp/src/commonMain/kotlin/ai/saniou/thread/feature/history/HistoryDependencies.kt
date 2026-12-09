package ai.saniou.thread.feature.history

/**
 * The narrow port the History page needs.
 *
 * One call is one keyset page: [load] carries an opaque [HistoryQuery.anchor]
 * (`Start` for the first page, `After(previous.nextToken)` to append), and a
 * token minted for another filter surfaces as `StalePageToken` so the store can
 * restart instead of reusing it. Preview and test doubles implement this
 * interface directly; the production adapter lives in `feature/wiring`.
 */
interface HistoryDependencies {
    suspend fun load(query: HistoryQuery): Result<HistoryPageData>

    /** Deletes exactly one stored history row by its row id. */
    suspend fun remove(historyId: Long): Result<Unit>

    suspend fun clear(): Result<Unit>

    /** Navigation is a host concern; the page only reports the row. */
    fun openRow(row: HistoryRow) = Unit

    /**
     * True only when a real 稍后读 writer is bound.
     *
     * The row offers no 稍后读 action otherwise: a button that cannot write is a
     * lie, and the History surface must not claim the feature on a host that has
     * no read-later store.
     */
    val supportsReadLater: Boolean get() = false

    /** Saves one history row's target to 稍后读; failure is reported, never hidden. */
    suspend fun saveForLater(row: HistoryRow): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryDependencies 实现未接入稍后读"),
    )

    /**
     * Deletes one local 发言 record.
     *
     * A reply row is not a `History` row, so it has its own delete; the default
     * reports that this host has no reply store instead of deleting a wrong id.
     */
    suspend fun removeReply(replyId: String): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryDependencies 实现未接入发言记录"),
    )

    /** Recently visited forums; the default is "none recorded", never a fake row. */
    suspend fun recentChannels(): List<HistoryChannel> = emptyList()

    /** Opens a visited forum; the host owns the route grammar. */
    fun openChannel(channel: HistoryChannel) = Unit

    /**
     * Exports the given rows to Markdown and returns a human message describing
     * where it went. A host without a file service falls back to the clipboard,
     * and a host with neither fails instead of claiming a file was written.
     */
    suspend fun exportMarkdown(rows: List<HistoryRow>): Result<String> = Result.failure(
        UnsupportedOperationException("当前宿主没有导出入口"),
    )
}
