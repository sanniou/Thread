package ai.saniou.thread.v2.readlater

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
class ReadLaterReducerV2Test {

    @Test
    fun appendDedupesRowsAlreadyLoaded() {
        val first = loaded(rows("a", "b"), nextToken = token("p1"))

        val appended = ReadLaterReducerV2.reduce(
            first,
            ReadLaterEventV2.Loaded(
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
            phase = ReadLaterPhaseV2.LoadingMore,
        )

        val restarted = ReadLaterReducerV2.reduce(
            state,
            ReadLaterEventV2.LoadFailed(message = "expired", append = true, staleToken = true),
        )

        assertNull(restarted.state.nextToken)
        assertTrue(!restarted.state.hasMore)
        assertNotNull(restarted.state.bannerMessage)
        val load = assertIs<ReadLaterEffectV2.Load>(restarted.effects.single())
        assertTrue(!load.append)
    }

    @Test
    fun failedAppendKeepsRowsAndTheToken() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val failed = ReadLaterReducerV2.reduce(
            state,
            ReadLaterEventV2.LoadFailed(message = "offline", append = true),
        )

        assertEquals(listOf("a", "b"), failed.state.items.map { it.id })
        assertEquals("offline", failed.state.appendError)
        assertEquals(token("p1"), failed.state.nextToken)

        val retried = ReadLaterReducerV2.reduce(failed.state, ReadLaterEventV2.Retry)
        val load = assertIs<ReadLaterEffectV2.Load>(retried.effects.single())
        assertTrue(load.append)
    }

    @Test
    fun removeOneDropsTheRowAndAFailedWriteReloadsTheFirstPage() {
        val state = loaded(rows("a", "b"))

        val requested = ReadLaterReducerV2.reduce(state, ReadLaterEventV2.RequestRemove("a"))
        assertEquals("a", requested.state.pendingRemovalId)

        val confirmed = ReadLaterReducerV2.reduce(requested.state, ReadLaterEventV2.ConfirmRemove)
        assertEquals(listOf("b"), confirmed.state.items.map { it.id })
        assertEquals(1, confirmed.state.totalItems)
        val effect = assertIs<ReadLaterEffectV2.RemoveRow>(confirmed.effects.single())
        assertEquals("a", effect.row.id)

        val failed = ReadLaterReducerV2.reduce(
            confirmed.state,
            ReadLaterEventV2.RemoveFailed(id = "a", message = "write failed"),
        )
        // The confirm step already dropped the row; the honest recovery is a real
        // re-read, not a guessed re-insert position.
        val reload = assertIs<ReadLaterEffectV2.Load>(failed.effects.first())
        assertTrue(!reload.append)
        assertEquals("write failed", failed.state.bannerMessage)
    }

    @Test
    fun refreshKeepsRowsWhileTheFirstPageIsReRead() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val refreshed = ReadLaterReducerV2.reduce(state, ReadLaterEventV2.Refresh)

        assertEquals(listOf("a", "b"), refreshed.state.items.map { it.id })
        assertEquals(ReadLaterPhaseV2.Refreshing, refreshed.state.phase)
        val load = assertIs<ReadLaterEffectV2.Load>(refreshed.effects.single())
        assertTrue(!load.append)
    }

    @Test
    fun openingARowEmitsTheOpenEffect() {
        val state = loaded(rows("a"))

        val opened = ReadLaterReducerV2.reduce(state, ReadLaterEventV2.RowClicked("a"))

        assertEquals("a", opened.state.selectedId)
        assertIs<ReadLaterEffectV2.OpenRow>(opened.effects.single())
    }

    @Test
    fun loadMoreWithoutATokenDoesNothing() {
        val state = loaded(rows("a"), nextToken = null)

        val loadMore = ReadLaterReducerV2.reduce(state, ReadLaterEventV2.LoadMore)

        assertTrue(loadMore.effects.isEmpty())
        assertEquals(ReadLaterPhaseV2.Ready, loadMore.state.phase)
    }

    // ---- Multi-select + bulk delete ----

    @Test
    fun aClickInSelectionModeTogglesInsteadOfOpening() {
        val state = ReadLaterReducerV2.reduce(
            loaded(rows("a", "b")),
            ReadLaterEventV2.ToggleSelectionMode,
        ).state

        val toggled = ReadLaterReducerV2.reduce(state, ReadLaterEventV2.RowClicked("a"))

        assertNull(toggled.state.selectedId)
        assertEquals(setOf("a"), toggled.state.selectedIds)
        assertTrue(toggled.effects.isEmpty())
    }

    @Test
    fun bulkRemoveDropsExactlyTheSelectedRowsAndAsksForOneWritePerRow() {
        val selecting = ReadLaterReducerV2.reduce(
            loaded(rows("a", "b", "c")),
            ReadLaterEventV2.ToggleSelectionMode,
        ).state
        val selected = ReadLaterReducerV2.reduce(
            ReadLaterReducerV2.reduce(selecting, ReadLaterEventV2.ToggleSelection("a")).state,
            ReadLaterEventV2.ToggleSelection("c"),
        ).state

        val reduction = ReadLaterReducerV2.reduce(
            ReadLaterReducerV2.reduce(selected, ReadLaterEventV2.RequestBulkRemove).state,
            ReadLaterEventV2.ConfirmBulkRemove,
        )

        assertEquals(listOf("b"), reduction.state.items.map { it.id })
        assertEquals(1, reduction.state.totalItems)
        assertEquals(false, reduction.state.selectionMode)
        assertTrue(reduction.state.selectedIds.isEmpty())
        val effect = assertIs<ReadLaterEffectV2.RemoveRows>(reduction.effects.single())
        assertEquals(listOf("a", "c"), effect.rows.map { it.id })
    }

    @Test
    fun aFailedBulkRowIsReportedAndNeverSilentlyKept() {
        val selecting = ReadLaterReducerV2.reduce(
            loaded(rows("a", "b")),
            ReadLaterEventV2.ToggleSelectionMode,
        ).state
        val selected = ReadLaterReducerV2.reduce(selecting, ReadLaterEventV2.SelectAllLoaded).state
        val removed = ReadLaterReducerV2.reduce(
            ReadLaterReducerV2.reduce(selected, ReadLaterEventV2.RequestBulkRemove).state,
            ReadLaterEventV2.ConfirmBulkRemove,
        ).state

        val failed = ReadLaterReducerV2.reduce(
            removed,
            ReadLaterEventV2.BulkRemoveFailed(ids = listOf("b")),
        )

        assertEquals("有 1 条稍后读未能移除", failed.state.bannerMessage)
    }

    @Test
    fun selectAllTogglesAgainstTheLoadedRowsOnly() {
        val selecting = ReadLaterReducerV2.reduce(
            loaded(rows("a", "b")),
            ReadLaterEventV2.ToggleSelectionMode,
        ).state
        val all = ReadLaterReducerV2.reduce(selecting, ReadLaterEventV2.SelectAllLoaded).state
        assertEquals(setOf("a", "b"), all.selectedIds)

        val none = ReadLaterReducerV2.reduce(all, ReadLaterEventV2.SelectAllLoaded).state
        assertTrue(none.selectedIds.isEmpty())
    }

    private fun loaded(
        rows: List<ReadLaterRowV2>,
        nextToken: PageToken? = null,
    ): ReadLaterStateV2 = ReadLaterReducerV2.reduce(
        ReadLaterStateV2(),
        ReadLaterEventV2.Loaded(items = rows, nextToken = nextToken, totalItems = rows.size),
    ).state

    private fun token(value: String) = PageToken(value)

    private fun rows(vararg ids: String): List<ReadLaterRowV2> = ids.mapIndexed { index, id ->
        ReadLaterRowV2(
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
