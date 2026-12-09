package ai.saniou.thread.feature.readlater

import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Pure reducer transitions of the 稍后读 tab.
 *
 * Same contract as the Library and History reducers: an append dedupes by row id,
 * a stale token restarts from the first page with a banner, and a failed append
 * keeps the loaded rows plus the token for the footer retry.
 */
class ReadLaterReducerTest {

    @Test
    fun appendDedupesRowsAlreadyLoaded() {
        val first = loaded(rows("a", "b"), nextToken = token("p1"))

        val appended = ReadLaterReducer.reduce(
            first,
            ReadLaterEvent.Loaded(
                items = rows("b", "c"),
                nextToken = token("p2"),
                append = true,
                totalItems = 3,
            ),
        )

        assertEquals(listOf("a", "b", "c"), appended.state.items.map { it.id })
        assertEquals(token("p2"), appended.state.nextToken)
        assertEquals(3, appended.state.totalItems)
    }

    @Test
    fun staleTokenRestartsFromTheFirstPage() {
        val state = loaded(rows("a"), nextToken = token("p1")).copy(
            phase = ReadLaterPhase.LoadingMore,
        )

        val restarted = ReadLaterReducer.reduce(
            state,
            ReadLaterEvent.LoadFailed(message = "expired", append = true, staleToken = true),
        )

        assertNull(restarted.state.nextToken)
        assertTrue(!restarted.state.hasMore)
        assertNotNull(restarted.state.bannerMessage)
        val load = assertIs<ReadLaterEffect.Load>(restarted.effects.single())
        assertTrue(!load.append)
    }

    @Test
    fun failedAppendKeepsRowsAndTheToken() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val failed = ReadLaterReducer.reduce(
            state,
            ReadLaterEvent.LoadFailed(message = "offline", append = true),
        )

        assertEquals(listOf("a", "b"), failed.state.items.map { it.id })
        assertEquals("offline", failed.state.appendError)
        assertEquals(token("p1"), failed.state.nextToken)

        val retried = ReadLaterReducer.reduce(failed.state, ReadLaterEvent.Retry)
        val load = assertIs<ReadLaterEffect.Load>(retried.effects.single())
        assertTrue(load.append)
    }

    @Test
    fun removeOneDropsTheRowAndAFailedWriteReloadsTheFirstPage() {
        val state = loaded(rows("a", "b"))

        val requested = ReadLaterReducer.reduce(state, ReadLaterEvent.RequestRemove("a"))
        assertEquals("a", requested.state.pendingRemovalId)

        val confirmed = ReadLaterReducer.reduce(requested.state, ReadLaterEvent.ConfirmRemove)
        assertEquals(listOf("b"), confirmed.state.items.map { it.id })
        assertEquals(1, confirmed.state.totalItems)
        val effect = assertIs<ReadLaterEffect.RemoveRow>(confirmed.effects.single())
        assertEquals("a", effect.row.id)

        val failed = ReadLaterReducer.reduce(
            confirmed.state,
            ReadLaterEvent.RemoveFailed(id = "a", message = "write failed"),
        )
        // The confirm step already dropped the row; the honest recovery is a real
        // re-read, not a guessed re-insert position.
        val reload = assertIs<ReadLaterEffect.Load>(failed.effects.first())
        assertTrue(!reload.append)
        assertEquals("write failed", failed.state.bannerMessage)
    }

    @Test
    fun refreshKeepsRowsWhileTheFirstPageIsReRead() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val refreshed = ReadLaterReducer.reduce(state, ReadLaterEvent.Refresh)

        assertEquals(listOf("a", "b"), refreshed.state.items.map { it.id })
        assertEquals(ReadLaterPhase.Refreshing, refreshed.state.phase)
        val load = assertIs<ReadLaterEffect.Load>(refreshed.effects.single())
        assertTrue(!load.append)
    }

    @Test
    fun openingARowEmitsTheOpenEffect() {
        val state = loaded(rows("a"))

        val opened = ReadLaterReducer.reduce(state, ReadLaterEvent.RowClicked("a"))

        assertEquals("a", opened.state.selectedId)
        assertIs<ReadLaterEffect.OpenRow>(opened.effects.single())
    }

    @Test
    fun loadMoreWithoutATokenDoesNothing() {
        val state = loaded(rows("a"), nextToken = null)

        val loadMore = ReadLaterReducer.reduce(state, ReadLaterEvent.LoadMore)

        assertTrue(loadMore.effects.isEmpty())
        assertEquals(ReadLaterPhase.Ready, loadMore.state.phase)
    }

    // ---- Multi-select + bulk delete ----

    @Test
    fun aClickInSelectionModeTogglesInsteadOfOpening() {
        val state = ReadLaterReducer.reduce(
            loaded(rows("a", "b")),
            ReadLaterEvent.ToggleSelectionMode,
        ).state

        val toggled = ReadLaterReducer.reduce(state, ReadLaterEvent.RowClicked("a"))

        assertNull(toggled.state.selectedId)
        assertEquals(setOf("a"), toggled.state.selectedIds)
        assertTrue(toggled.effects.isEmpty())
    }

    @Test
    fun bulkRemoveDropsExactlyTheSelectedRowsAndAsksForOneWritePerRow() {
        val selecting = ReadLaterReducer.reduce(
            loaded(rows("a", "b", "c")),
            ReadLaterEvent.ToggleSelectionMode,
        ).state
        val selected = ReadLaterReducer.reduce(
            ReadLaterReducer.reduce(selecting, ReadLaterEvent.ToggleSelection("a")).state,
            ReadLaterEvent.ToggleSelection("c"),
        ).state

        val reduction = ReadLaterReducer.reduce(
            ReadLaterReducer.reduce(selected, ReadLaterEvent.RequestBulkRemove).state,
            ReadLaterEvent.ConfirmBulkRemove,
        )

        assertEquals(listOf("b"), reduction.state.items.map { it.id })
        assertEquals(1, reduction.state.totalItems)
        assertEquals(false, reduction.state.selectionMode)
        assertTrue(reduction.state.selectedIds.isEmpty())
        val effect = assertIs<ReadLaterEffect.RemoveRows>(reduction.effects.single())
        assertEquals(listOf("a", "c"), effect.rows.map { it.id })
    }

    @Test
    fun aFailedBulkRowIsReportedAndNeverSilentlyKept() {
        val selecting = ReadLaterReducer.reduce(
            loaded(rows("a", "b")),
            ReadLaterEvent.ToggleSelectionMode,
        ).state
        val selected = ReadLaterReducer.reduce(selecting, ReadLaterEvent.SelectAllLoaded).state
        val removed = ReadLaterReducer.reduce(
            ReadLaterReducer.reduce(selected, ReadLaterEvent.RequestBulkRemove).state,
            ReadLaterEvent.ConfirmBulkRemove,
        ).state

        val failed = ReadLaterReducer.reduce(
            removed,
            ReadLaterEvent.BulkRemoveFailed(ids = listOf("b")),
        )

        assertEquals("有 1 条稍后读未能移除", failed.state.bannerMessage)
    }

    @Test
    fun selectAllTogglesAgainstTheLoadedRowsOnly() {
        val selecting = ReadLaterReducer.reduce(
            loaded(rows("a", "b")),
            ReadLaterEvent.ToggleSelectionMode,
        ).state
        val all = ReadLaterReducer.reduce(selecting, ReadLaterEvent.SelectAllLoaded).state
        assertEquals(setOf("a", "b"), all.selectedIds)

        val none = ReadLaterReducer.reduce(all, ReadLaterEvent.SelectAllLoaded).state
        assertTrue(none.selectedIds.isEmpty())
    }

    private fun loaded(
        rows: List<ReadLaterRow>,
        nextToken: PageToken? = null,
    ): ReadLaterState = ReadLaterReducer.reduce(
        ReadLaterState(),
        ReadLaterEvent.Loaded(items = rows, nextToken = nextToken, totalItems = rows.size),
    ).state

    private fun token(value: String) = PageToken(value)

    private fun rows(vararg ids: String): List<ReadLaterRow> = ids.mapIndexed { index, id ->
        ReadLaterRow(
            item = ReadLaterItem(
                id = id,
                sourceId = "nmb",
                sourceType = "Topic",
                targetId = "topic-$id",
                title = "Topic $id",
                excerpt = "summary $id",
                url = null,
                createdAt = Instant.fromEpochMilliseconds(1_000L - index),
            ),
            sourceName = "nmb",
            relativeLabel = "1 小时前",
            absoluteLabel = "2026-12-05 10:00",
        )
    }
}
