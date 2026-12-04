package ai.saniou.thread.v2.library

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.V2LibraryFixtures
import ai.saniou.thread.v2.libraryItem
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
        nextToken = null,
        hasMore = false,
        totalCount = 4,
        typeCounts = mapOf(
            LibraryTypeV2.Quote to 2,
            LibraryTypeV2.Text to 1,
            LibraryTypeV2.Link to 1,
        ),
    )

    @Test
    fun typeChipIsADatabaseFilterReload() {
        val reduction = LibraryReducerV2.reduce(loaded, LibraryEventV2.SelectType(LibraryTypeV2.Text))

        assertEquals(LibraryTypeV2.Text, reduction.state.type)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(LibraryLoadPhaseV2.Loading, reduction.state.phase)
        val effect = reduction.effects.single() as LibraryEffectV2.Load
        assertEquals(LibraryTypeV2.Text, effect.query.type)
        assertEquals(PageAnchor.Start, effect.query.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun chipCountsComeFromTheReportedTypeTotals() {
        assertEquals(4, loaded.count(LibraryTypeV2.All))
        assertEquals(2, loaded.count(LibraryTypeV2.Quote))
        assertEquals(0, loaded.count(LibraryTypeV2.Media))
    }

    @Test
    fun selectingATagReloadsFromTheRepositoryWithThatTag() {
        val reduction = LibraryReducerV2.reduce(loaded, LibraryEventV2.SelectTag("技术"))

        assertEquals("技术", reduction.state.selectedTag)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(LibraryLoadPhaseV2.Loading, reduction.state.phase)
        val effect = reduction.effects.single() as LibraryEffectV2.Load
        assertEquals(listOf("技术"), effect.query.tags)
        assertEquals(LibraryTypeV2.All, effect.query.type)
        assertEquals(PageAnchor.Start, effect.query.anchor)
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

        // The submitted page lands with the search total.
        val withPage = LibraryReducerV2.reduce(
            submitted.state,
            LibraryEventV2.Loaded(
                items = listOf(V2LibraryFixtures.link("l1", "链接一")),
                nextToken = null,
                totalCount = 1,
            ),
        ).state

        val dismissed = LibraryReducerV2.reduce(withPage, LibraryEventV2.SearchDismissed)
        assertEquals("", dismissed.state.appliedQuery)
        assertEquals("", (dismissed.effects.single() as LibraryEffectV2.Load).query.keyword)
    }

    @Test
    fun removeThenUndoRestoresTheRowAndRecreatesTheStoredBookmark() {
        val confirmed = LibraryReducerV2.reduce(
            LibraryReducerV2.reduce(loaded, LibraryEventV2.RequestRemove("q1")).state,
            LibraryEventV2.ConfirmRemove,
        )
        assertEquals(listOf("q2", "t1", "l1"), confirmed.state.items.map { it.id })
        assertEquals("q1", confirmed.state.lastRemoved?.item?.id)
        assertEquals(3, confirmed.state.totalCount)
        val effect = confirmed.effects.single() as LibraryEffectV2.RemoveBookmark
        assertEquals("q1", effect.item.id)

        val undone = LibraryReducerV2.reduce(confirmed.state, LibraryEventV2.UndoRemove)

        assertEquals(listOf("q1", "q2", "t1", "l1"), undone.state.items.map { it.id })
        assertNull(undone.state.lastRemoved)
        val restore = undone.effects.filterIsInstance<LibraryEffectV2.RestoreBookmark>().single()
        assertEquals("q1", restore.bookmark.id)
        assertEquals(loaded.items.first().bookmark, restore.bookmark)
    }

    @Test
    fun failedUndoDropsTheRowAgainInsteadOfFakingIt() {
        val confirmed = LibraryReducerV2.reduce(
            LibraryReducerV2.reduce(loaded, LibraryEventV2.RequestRemove("q1")).state,
            LibraryEventV2.ConfirmRemove,
        )
        val undone = LibraryReducerV2.reduce(confirmed.state, LibraryEventV2.UndoRemove)

        val failed = LibraryReducerV2.reduce(
            undone.state,
            LibraryEventV2.RestoreFailed("q1", "数据库写入失败"),
        )

        assertEquals(listOf("q2", "t1", "l1"), failed.state.items.map { it.id })
        assertTrue(failed.state.bannerMessage!!.contains("数据库写入失败"))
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
        assertEquals(4, failure.state.totalCount)
        assertTrue(failure.state.bannerMessage!!.contains("数据库写入失败"))
    }

    @Test
    fun detailOpensTheStoredRowAndRoutesOnlyRealDestinations() {
        val note = loaded.items.first { it.id == "t1" }
        val opened = LibraryReducerV2.reduce(loaded, LibraryEventV2.ItemClicked(note.id))

        assertEquals(note.id, opened.state.detailId)
        assertEquals(note, opened.state.detailItem)
        // A note has no thread/article/link destination; no fake route is emitted.
        val open = LibraryReducerV2.reduce(opened.state, LibraryEventV2.OpenContent)
        assertTrue(open.effects.isEmpty())

        val link = LibraryReducerV2.reduce(loaded, LibraryEventV2.ItemClicked("l1"))
        val openLink = LibraryReducerV2.reduce(link.state, LibraryEventV2.OpenContent)
        assertEquals(
            "https://example.test/l1",
            (openLink.effects.filterIsInstance<LibraryEffectV2.OpenLink>().single()).link,
        )

        val quote = LibraryReducerV2.reduce(loaded, LibraryEventV2.ItemClicked("q1"))
        val openThread = LibraryReducerV2.reduce(quote.state, LibraryEventV2.OpenContent)
        assertEquals("q1", (openThread.effects.filterIsInstance<LibraryEffectV2.OpenItem>().single()).item.id)
    }

    @Test
    fun initialFailureShowsErrorAndAppendFailureKeepsRowsWithRetry() {
        val empty = LibraryStateV2(phase = LibraryLoadPhaseV2.Loading)
        val initial = LibraryReducerV2.reduce(empty, LibraryEventV2.LoadFailed("network"))
        assertEquals("network", initial.state.errorMessage)
        assertEquals(LibraryLoadPhaseV2.Ready, initial.state.phase)

        val token = PageToken("q1-page-2")
        val append = LibraryReducerV2.reduce(
            loaded.copy(nextToken = token, hasMore = true),
            LibraryEventV2.LoadFailed("timeout", append = true),
        )
        assertNull(append.state.errorMessage)
        assertEquals("timeout", append.state.appendError)
        assertEquals(4, append.state.items.size)
        assertEquals(token, append.state.nextToken)

        val retried = LibraryReducerV2.reduce(append.state, LibraryEventV2.Retry)
        val retriedLoad = retried.effects.single() as LibraryEffectV2.Load
        // Retry reuses the exact token the failed append was using.
        assertEquals(PageAnchor.After(token), retriedLoad.query.anchor)
        assertTrue(retriedLoad.append)
        assertNull(retried.state.appendError)
    }

    @Test
    fun loadMoreUsesTheReturnedTokenAndLoadedPagesAppendWithoutDuplicates() {
        val firstToken = PageToken("q1-page-2")
        val first = LibraryReducerV2.reduce(
            LibraryStateV2(),
            LibraryEventV2.Loaded(
                items = listOf(V2LibraryFixtures.quote("q1", "帖子一")),
                nextToken = firstToken,
                totalCount = 2,
                typeCounts = mapOf(LibraryTypeV2.Quote to 2),
            ),
        )
        assertEquals(LibraryLoadPhaseV2.Ready, first.state.phase)
        assertEquals(firstToken, first.state.nextToken)
        assertTrue(first.state.hasMore)
        assertEquals(2, first.state.totalCount)

        val loadMore = LibraryReducerV2.reduce(first.state, LibraryEventV2.LoadMore)
        assertEquals(
            PageAnchor.After(firstToken),
            (loadMore.effects.single() as LibraryEffectV2.Load).query.anchor,
        )

        val second = LibraryReducerV2.reduce(
            loadMore.state,
            LibraryEventV2.Loaded(
                items = listOf(
                    V2LibraryFixtures.quote("q1", "帖子一"),
                    V2LibraryFixtures.link("l1", "链接一"),
                ),
                nextToken = null,
                append = true,
                totalCount = 2,
            ),
        )
        assertEquals(listOf("q1", "l1"), second.state.items.map { it.id })
        assertNull(second.state.nextToken)
        assertFalse(second.state.hasMore)
    }

    @Test
    fun filterOrSearchChangeDropsTheTokenAndRestartsFromTheFirstPage() {
        val token = PageToken("library-page-2")
        val pageable = loaded.copy(nextToken = token, hasMore = true)

        val typed = LibraryReducerV2.reduce(pageable, LibraryEventV2.SelectType(LibraryTypeV2.Text))
        assertNull(typed.state.nextToken)
        assertFalse(typed.state.hasMore)
        val typeEffect = typed.effects.single() as LibraryEffectV2.Load
        assertEquals(PageAnchor.Start, typeEffect.query.anchor)
        assertFalse(typeEffect.append)

        val searched = LibraryReducerV2.reduce(
            pageable.copy(searchOpen = true, searchQuery = "kotlin"),
            LibraryEventV2.SearchSubmitted,
        )
        assertNull(searched.state.nextToken)
        assertFalse(searched.state.hasMore)
        val searchEffect = searched.effects.single() as LibraryEffectV2.Load
        assertEquals(PageAnchor.Start, searchEffect.query.anchor)
        assertFalse(searchEffect.append)
    }

    @Test
    fun staleTokenRestartsTheFirstPageInsteadOfReusingIt() {
        val stale = loaded.copy(nextToken = PageToken("old-filter"), hasMore = true)

        val restart = LibraryReducerV2.reduce(
            stale,
            LibraryEventV2.LoadFailed("stale", append = true, staleToken = true),
        )

        assertNull(restart.state.nextToken)
        assertFalse(restart.state.hasMore)
        assertNull(restart.state.appendError)
        val effect = restart.effects.single() as LibraryEffectV2.Load
        assertEquals(PageAnchor.Start, effect.query.anchor)
        assertFalse(effect.append)
        // The restart keeps the rows on screen while the first page reloads.
        assertEquals(4, restart.state.items.size)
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
                items = emptyList(),
                type = LibraryTypeV2.Text,
                phase = LibraryLoadPhaseV2.Ready,
            ).emptyReason(),
        )
    }

    @Test
    fun articleRowKeepsTheReaderReadFlagAndStoredBookmark() {
        val articleRow = libraryItem(
            id = "article_a1",
            type = LibraryTypeV2.Quote,
            title = "文章收藏",
            articleId = "a1",
            read = true,
        )
        assertEquals("a1", articleRow.articleId)
        assertTrue(articleRow.read)
        assertTrue(articleRow.opensArticle)
        assertTrue(articleRow.canOpenContent)
        assertEquals("article_a1", articleRow.bookmark.id)
    }
}
