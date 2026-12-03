package ai.saniou.thread.v2.library

import ai.saniou.thread.v2.V2LibraryFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryReducerV2Test {

    private val loaded = LibraryStateV2(
        items = listOf(
            V2LibraryFixtures.quote("q1", "帖子一", tags = listOf("技术")),
            V2LibraryFixtures.quote("q2", "帖子二", tags = listOf("日常")),
            V2LibraryFixtures.text("t1", "笔记一", tags = listOf("技术")),
            V2LibraryFixtures.link("l1", "链接一"),
        ),
        knownTags = listOf("技术", "日常"),
        phase = LibraryLoadPhaseV2.Ready,
        nextOffset = null,
    )

    @Test
    fun typeFilterNarrowsLoadedRowsWithoutReloading() {
        val reduction = LibraryReducerV2.reduce(
            loaded,
            LibraryEventV2.SelectType(LibraryTypeV2.Text),
        )

        assertEquals(LibraryTypeV2.Text, reduction.state.type)
        assertEquals(listOf("t1"), reduction.state.visibleItems.map { it.id })
        assertEquals(
            listOf(LibraryTypeV2.Text to listOf("t1")),
            reduction.state.groupedItems.map { group -> group.first to group.second.map { it.id } },
        )
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun selectingATagReloadsFromTheRepositoryWithThatTag() {
        val reduction = LibraryReducerV2.reduce(loaded, LibraryEventV2.SelectTag("技术"))

        assertEquals("技术", reduction.state.selectedTag)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(LibraryLoadPhaseV2.Loading, reduction.state.phase)
        val effect = reduction.effects.single() as LibraryEffectV2.Load
        assertEquals(listOf("技术"), effect.query.tags)
        assertEquals(0, effect.query.offset)
        assertFalse(effect.append)
    }

    @Test
    fun searchSubmitReloadsAndDismissClearsTheAppliedQuery() {
        val typed = LibraryReducerV2.reduce(
            loaded.copy(searchOpen = true),
            LibraryEventV2.SearchQueryChanged("kotlin"),
        )
        val submitted = LibraryReducerV2.reduce(typed.state, LibraryEventV2.SearchSubmitted)
        assertEquals("kotlin", submitted.state.appliedQuery)
        assertEquals("kotlin", (submitted.effects.single() as LibraryEffectV2.Load).query.keyword)

        val dismissed = LibraryReducerV2.reduce(submitted.state, LibraryEventV2.SearchDismissed)
        assertEquals("", dismissed.state.appliedQuery)
        assertEquals("", (dismissed.effects.single() as LibraryEffectV2.Load).query.keyword)
    }

    @Test
    fun removeNeedsConfirmationThenDeletesOptimistically() {
        val requested = LibraryReducerV2.reduce(
            loaded,
            LibraryEventV2.RequestRemove("q1"),
        )
        assertEquals("q1", requested.state.pendingRemovalId)
        assertEquals(4, requested.state.items.size)
        assertTrue(requested.effects.isEmpty())

        val confirmed = LibraryReducerV2.reduce(requested.state, LibraryEventV2.ConfirmRemove)
        assertNull(confirmed.state.pendingRemovalId)
        assertEquals(listOf("q2", "t1", "l1"), confirmed.state.items.map { it.id })
        assertEquals("q1", confirmed.state.lastRemoved?.item?.id)
        val effect = confirmed.effects.single() as LibraryEffectV2.RemoveBookmark
        assertEquals("q1", effect.item.id)
    }

    @Test
    fun failedRemoveRestoresRowAtItsOriginalIndex() {
        val confirmed = LibraryReducerV2.reduce(
            LibraryReducerV2.reduce(loaded, LibraryEventV2.RequestRemove("q1")).state,
            LibraryEventV2.ConfirmRemove,
        )

        val failure = LibraryReducerV2.reduce(
            confirmed.state,
            LibraryEventV2.RemoveFailed("q1", "数据库写入失败"),
        )

        assertEquals(listOf("q1", "q2", "t1", "l1"), failure.state.items.map { it.id })
        assertTrue(failure.state.bannerMessage!!.contains("数据库写入失败"))
    }

    @Test
    fun initialFailureShowsErrorAndAppendFailureKeepsRows() {
        val empty = LibraryStateV2(phase = LibraryLoadPhaseV2.Loading, nextOffset = 0)
        val initial = LibraryReducerV2.reduce(
            empty,
            LibraryEventV2.LoadFailed("network", offset = 0),
        )
        assertEquals("network", initial.state.errorMessage)
        assertEquals(LibraryLoadPhaseV2.Ready, initial.state.phase)

        val append = LibraryReducerV2.reduce(
            loaded.copy(nextOffset = 30),
            LibraryEventV2.LoadFailed("timeout", offset = 30),
        )
        assertNull(append.state.errorMessage)
        assertEquals("timeout", append.state.bannerMessage)
        assertEquals(4, append.state.items.size)
    }

    @Test
    fun loadedPagesAppendWithoutDuplicatesAndTrackNextOffset() {
        val first = LibraryReducerV2.reduce(
            LibraryStateV2(),
            LibraryEventV2.Loaded(
                items = listOf(V2LibraryFixtures.quote("q1", "帖子一")),
                nextOffset = 30,
            ),
        )
        assertEquals(LibraryLoadPhaseV2.Ready, first.state.phase)
        assertEquals(30, first.state.nextOffset)

        val second = LibraryReducerV2.reduce(
            first.state,
            LibraryEventV2.Loaded(
                items = listOf(
                    V2LibraryFixtures.quote("q1", "帖子一"),
                    V2LibraryFixtures.link("l1", "链接一"),
                ),
                nextOffset = null,
                offset = 30,
                append = true,
            ),
        )
        assertEquals(listOf("q1", "l1"), second.state.items.map { it.id })
        assertNull(second.state.nextOffset)
    }

    @Test
    fun emptyReasonDistinguishesNoContentFromFilteredEmpty() {
        assertNull(loaded.emptyReason())
        assertEquals(
            ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.NoContent,
            LibraryStateV2(phase = LibraryLoadPhaseV2.Ready).emptyReason(),
        )
        assertEquals(
            ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.FilteredEmpty,
            LibraryStateV2(
                items = listOf(V2LibraryFixtures.link("l1", "链接一")),
                type = LibraryTypeV2.Text,
                phase = LibraryLoadPhaseV2.Ready,
            ).emptyReason(),
        )
    }
}
