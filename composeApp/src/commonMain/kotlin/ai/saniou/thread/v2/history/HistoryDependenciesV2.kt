package ai.saniou.thread.v2.history

/**
 * The narrow port the History page needs.
 *
 * One call is one keyset page: [load] carries an opaque [HistoryQueryV2.anchor]
 * (`Start` for the first page, `After(previous.nextToken)` to append), and a
 * token minted for another filter surfaces as `StalePageToken` so the store can
 * restart instead of reusing it. Preview and test doubles implement this
 * interface directly; the production adapter lives in `v2/wiring`.
 */
interface HistoryDependenciesV2 {
    suspend fun load(query: HistoryQueryV2): Result<HistoryPageDataV2>

    /** Deletes exactly one stored history row by its row id. */
    suspend fun remove(historyId: Long): Result<Unit>

    suspend fun clear(): Result<Unit>

    /** Navigation is a host concern; the page only reports the row. */
    fun openRow(row: HistoryRowV2) = Unit

    /**
     * True only when a real 稍后读 writer is bound.
     *
     * The row offers no 稍后读 action otherwise: a button that cannot write is a
     * lie, and the History surface must not claim the feature on a host that has
     * no read-later store.
     */
    val supportsReadLater: Boolean get() = false

    /** Saves one history row's target to 稍后读; failure is reported, never hidden. */
    suspend fun saveForLater(row: HistoryRowV2): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryDependenciesV2 实现未接入稍后读"),
    )
}
