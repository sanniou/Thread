package ai.saniou.thread.feature.library

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.LibraryFixtures
import ai.saniou.thread.feature.libraryItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryReducerTest {

    private val loaded = LibraryState(
        items = listOf(
            LibraryFixtures.quote("q1", "帖子一", tags = listOf("技术")),
            LibraryFixtures.quote("q2", "帖子二", tags = listOf("日常")),
            LibraryFixtures.text("t1", "笔记一", tags = listOf("技术")),
            LibraryFixtures.link("l1", "链接一"),
        ),
        knownTags = listOf("技术", "日常"),
        phase = LibraryLoadPhase.Ready,
        nextToken = null,
        hasMore = false,
        totalCount = 4,
        typeCounts = mapOf(
            LibraryType.Quote to 2,
            LibraryType.Text to 1,
            LibraryType.Link to 1,
        ),
    )

    @Test
    fun typeChipIsADatabaseFilterReload() {
        val reduction = LibraryReducer.reduce(loaded, LibraryEvent.SelectType(LibraryType.Text))

        assertEquals(LibraryType.Text, reduction.state.type)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(LibraryLoadPhase.Loading, reduction.state.phase)
        val effect = reduction.effects.single() as LibraryEffect.Load
        assertEquals(LibraryType.Text, effect.query.type)
        assertEquals(PageAnchor.Start, effect.query.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun chipCountsComeFromTheReportedTypeTotals() {
        assertEquals(4, loaded.count(LibraryType.All))
        assertEquals(2, loaded.count(LibraryType.Quote))
        assertEquals(0, loaded.count(LibraryType.Media))
    }

    @Test
    fun selectingATagReloadsFromTheRepositoryWithThatTag() {
        val reduction = LibraryReducer.reduce(loaded, LibraryEvent.SelectTag("技术"))

        assertEquals("技术", reduction.state.selectedTag)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(LibraryLoadPhase.Loading, reduction.state.phase)
        val effect = reduction.effects.single() as LibraryEffect.Load
        assertEquals(listOf("技术"), effect.query.tags)
        assertEquals(LibraryType.All, effect.query.type)
        assertEquals(PageAnchor.Start, effect.query.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun searchSubmitReloadsAndDismissClearsTheAppliedQuery() {
        val typed = LibraryReducer.reduce(
            loaded.copy(searchOpen = true),
            LibraryEvent.SearchQueryChanged("kotlin"),
        )
        val submitted = LibraryReducer.reduce(typed.state, LibraryEvent.SearchSubmitted)
        assertEquals("kotlin", submitted.state.appliedQuery)
        assertEquals("kotlin", (submitted.effects.single() as LibraryEffect.Load).query.keyword)

        // The submitted page lands with the search total.
        val withPage = LibraryReducer.reduce(
            submitted.state,
            LibraryEvent.Loaded(
                items = listOf(LibraryFixtures.link("l1", "链接一")),
                nextToken = null,
                totalCount = 1,
            ),
        ).state

        val dismissed = LibraryReducer.reduce(withPage, LibraryEvent.SearchDismissed)
        assertEquals("", dismissed.state.appliedQuery)
        assertEquals("", (dismissed.effects.single() as LibraryEffect.Load).query.keyword)
    }

    @Test
    fun removeThenUndoRestoresTheRowAndRecreatesTheStoredBookmark() {
        val confirmed = LibraryReducer.reduce(
            LibraryReducer.reduce(loaded, LibraryEvent.RequestRemove("q1")).state,
            LibraryEvent.ConfirmRemove,
        )
        assertEquals(listOf("q2", "t1", "l1"), confirmed.state.items.map { it.id })
        assertEquals("q1", confirmed.state.lastRemoved?.item?.id)
        assertEquals(3, confirmed.state.totalCount)
        val effect = confirmed.effects.single() as LibraryEffect.RemoveBookmark
        assertEquals("q1", effect.item.id)

        val undone = LibraryReducer.reduce(confirmed.state, LibraryEvent.UndoRemove)

        assertEquals(listOf("q1", "q2", "t1", "l1"), undone.state.items.map { it.id })
        assertNull(undone.state.lastRemoved)
        val restore = undone.effects.filterIsInstance<LibraryEffect.RestoreBookmark>().single()
        assertEquals("q1", restore.bookmark.id)
        assertEquals(loaded.items.first().bookmark, restore.bookmark)
    }

    @Test
    fun failedUndoDropsTheRowAgainInsteadOfFakingIt() {
        val confirmed = LibraryReducer.reduce(
            LibraryReducer.reduce(loaded, LibraryEvent.RequestRemove("q1")).state,
            LibraryEvent.ConfirmRemove,
        )
        val undone = LibraryReducer.reduce(confirmed.state, LibraryEvent.UndoRemove)

        val failed = LibraryReducer.reduce(
            undone.state,
            LibraryEvent.RestoreFailed("q1", "数据库写入失败"),
        )

        assertEquals(listOf("q2", "t1", "l1"), failed.state.items.map { it.id })
        assertTrue(failed.state.bannerMessage!!.contains("数据库写入失败"))
    }

    @Test
    fun failedRemoveRestoresRowAtItsOriginalIndex() {
        val confirmed = LibraryReducer.reduce(
            LibraryReducer.reduce(loaded, LibraryEvent.RequestRemove("q1")).state,
            LibraryEvent.ConfirmRemove,
        )

        val failure = LibraryReducer.reduce(
            confirmed.state,
            LibraryEvent.RemoveFailed("q1", "数据库写入失败"),
        )

        assertEquals(listOf("q1", "q2", "t1", "l1"), failure.state.items.map { it.id })
        assertEquals(4, failure.state.totalCount)
        assertTrue(failure.state.bannerMessage!!.contains("数据库写入失败"))
    }

    @Test
    fun detailOpensTheStoredRowAndRoutesOnlyRealDestinations() {
        val note = loaded.items.first { it.id == "t1" }
        val opened = LibraryReducer.reduce(loaded, LibraryEvent.ItemClicked(note.id))

        assertEquals(note.id, opened.state.detailId)
        assertEquals(note, opened.state.detailItem)
        // A note has no thread/article/link destination; no fake route is emitted.
        val open = LibraryReducer.reduce(opened.state, LibraryEvent.OpenContent)
        assertTrue(open.effects.isEmpty())

        val link = LibraryReducer.reduce(loaded, LibraryEvent.ItemClicked("l1"))
        val openLink = LibraryReducer.reduce(link.state, LibraryEvent.OpenContent)
        assertEquals(
            "https://example.test/l1",
            (openLink.effects.filterIsInstance<LibraryEffect.OpenLink>().single()).link,
        )

        val quote = LibraryReducer.reduce(loaded, LibraryEvent.ItemClicked("q1"))
        val openThread = LibraryReducer.reduce(quote.state, LibraryEvent.OpenContent)
        assertEquals("q1", (openThread.effects.filterIsInstance<LibraryEffect.OpenItem>().single()).item.id)
    }

    @Test
    fun initialFailureShowsErrorAndAppendFailureKeepsRowsWithRetry() {
        val empty = LibraryState(phase = LibraryLoadPhase.Loading)
        val initial = LibraryReducer.reduce(empty, LibraryEvent.LoadFailed("network"))
        assertEquals("network", initial.state.errorMessage)
        assertEquals(LibraryLoadPhase.Ready, initial.state.phase)

        val token = PageToken("q1-page-2")
        val append = LibraryReducer.reduce(
            loaded.copy(nextToken = token, hasMore = true),
            LibraryEvent.LoadFailed("timeout", append = true),
        )
        assertNull(append.state.errorMessage)
        assertEquals("timeout", append.state.appendError)
        assertEquals(4, append.state.items.size)
        assertEquals(token, append.state.nextToken)

        val retried = LibraryReducer.reduce(append.state, LibraryEvent.Retry)
        val retriedLoad = retried.effects.single() as LibraryEffect.Load
        // Retry reuses the exact token the failed append was using.
        assertEquals(PageAnchor.After(token), retriedLoad.query.anchor)
        assertTrue(retriedLoad.append)
        assertNull(retried.state.appendError)
    }

    @Test
    fun loadMoreUsesTheReturnedTokenAndLoadedPagesAppendWithoutDuplicates() {
        val firstToken = PageToken("q1-page-2")
        val first = LibraryReducer.reduce(
            LibraryState(),
            LibraryEvent.Loaded(
                items = listOf(LibraryFixtures.quote("q1", "帖子一")),
                nextToken = firstToken,
                totalCount = 2,
                typeCounts = mapOf(LibraryType.Quote to 2),
            ),
        )
        assertEquals(LibraryLoadPhase.Ready, first.state.phase)
        assertEquals(firstToken, first.state.nextToken)
        assertTrue(first.state.hasMore)
        assertEquals(2, first.state.totalCount)

        val loadMore = LibraryReducer.reduce(first.state, LibraryEvent.LoadMore)
        assertEquals(
            PageAnchor.After(firstToken),
            (loadMore.effects.single() as LibraryEffect.Load).query.anchor,
        )

        val second = LibraryReducer.reduce(
            loadMore.state,
            LibraryEvent.Loaded(
                items = listOf(
                    LibraryFixtures.quote("q1", "帖子一"),
                    LibraryFixtures.link("l1", "链接一"),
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

        val typed = LibraryReducer.reduce(pageable, LibraryEvent.SelectType(LibraryType.Text))
        assertNull(typed.state.nextToken)
        assertFalse(typed.state.hasMore)
        val typeEffect = typed.effects.single() as LibraryEffect.Load
        assertEquals(PageAnchor.Start, typeEffect.query.anchor)
        assertFalse(typeEffect.append)

        val searched = LibraryReducer.reduce(
            pageable.copy(searchOpen = true, searchQuery = "kotlin"),
            LibraryEvent.SearchSubmitted,
        )
        assertNull(searched.state.nextToken)
        assertFalse(searched.state.hasMore)
        val searchEffect = searched.effects.single() as LibraryEffect.Load
        assertEquals(PageAnchor.Start, searchEffect.query.anchor)
        assertFalse(searchEffect.append)
    }

    @Test
    fun staleTokenRestartsTheFirstPageInsteadOfReusingIt() {
        val stale = loaded.copy(nextToken = PageToken("old-filter"), hasMore = true)

        val restart = LibraryReducer.reduce(
            stale,
            LibraryEvent.LoadFailed("stale", append = true, staleToken = true),
        )

        assertNull(restart.state.nextToken)
        assertFalse(restart.state.hasMore)
        assertNull(restart.state.appendError)
        val effect = restart.effects.single() as LibraryEffect.Load
        assertEquals(PageAnchor.Start, effect.query.anchor)
        assertFalse(effect.append)
        // The restart keeps the rows on screen while the first page reloads.
        assertEquals(4, restart.state.items.size)
    }

    @Test
    fun emptyReasonDistinguishesNoContentFromFilteredEmpty() {
        assertNull(loaded.emptyReason())
        assertEquals(
            ai.saniou.coreui.components.primitives.ThreadEmptyReason.NoContent,
            LibraryState(phase = LibraryLoadPhase.Ready).emptyReason(),
        )
        assertEquals(
            ai.saniou.coreui.components.primitives.ThreadEmptyReason.FilteredEmpty,
            LibraryState(
                items = emptyList(),
                type = LibraryType.Text,
                phase = LibraryLoadPhase.Ready,
            ).emptyReason(),
        )
    }

    @Test
    fun articleRowKeepsTheReaderReadFlagAndStoredBookmark() {
        val articleRow = libraryItem(
            id = "article_a1",
            type = LibraryType.Quote,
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

    // ---- Multi-select + bulk delete ----

    @Test
    fun enteringSelectionClearsOpenSheetsAndSelection() {
        val state = loaded.copy(detailId = "q1", metaId = "q1", pendingRemovalId = "q2")
        val next = LibraryReducer.reduce(state, LibraryEvent.ToggleSelectionMode).state

        assertTrue(next.selectionMode)
        assertNull(next.detailId)
        assertNull(next.metaId)
        assertNull(next.pendingRemovalId)
        assertTrue(next.selectedIds.isEmpty())
    }

    @Test
    fun aClickInSelectionModeTogglesInsteadOfOpening() {
        val selecting = LibraryReducer.reduce(loaded, LibraryEvent.ToggleSelectionMode).state
        val toggled = LibraryReducer.reduce(selecting, LibraryEvent.ItemClicked("q1"))

        assertNull(toggled.state.detailId)
        assertEquals(setOf("q1"), toggled.state.selectedIds)
        assertTrue(toggled.effects.isEmpty())
    }

    @Test
    fun selectAllSelectsExactlyTheLoadedRows() {
        val selecting = LibraryReducer.reduce(loaded, LibraryEvent.ToggleSelectionMode).state
        val all = LibraryReducer.reduce(selecting, LibraryEvent.SelectAllLoaded).state

        assertEquals(loaded.items.map { it.id }.toSet(), all.selectedIds)
        // The unloaded tail is unknown, so 全选 never claims it.
        assertEquals(loaded.items.size, all.selectedItems.size)

        val none = LibraryReducer.reduce(all, LibraryEvent.SelectAllLoaded).state
        assertTrue(none.selectedIds.isEmpty())
    }

    @Test
    fun bulkRemoveIsOptimisticAndKeepsTheRowsForUndo() {
        val selecting = LibraryReducer.reduce(loaded, LibraryEvent.ToggleSelectionMode).state
        val selected = LibraryReducer.reduce(
            LibraryReducer.reduce(selecting, LibraryEvent.ToggleSelection("q1")).state,
            LibraryEvent.ToggleSelection("t1"),
        ).state
        val requested = LibraryReducer.reduce(selected, LibraryEvent.RequestBulkRemove).state
        assertTrue(requested.bulkConfirmOpen)

        val reduction = LibraryReducer.reduce(requested, LibraryEvent.ConfirmBulkRemove)

        assertEquals(listOf("q2", "l1"), reduction.state.items.map { it.id })
        assertEquals(2, reduction.state.lastBulkRemoved.size)
        assertEquals(2, reduction.state.totalCount)
        assertFalse(reduction.state.selectionMode)
        assertTrue(reduction.state.selectedIds.isEmpty())
        val effect = reduction.effects.single() as LibraryEffect.RemoveBookmarks
        assertEquals(listOf("q1", "t1"), effect.items.map { it.id })
    }

    @Test
    fun aPartialBulkFailureRestoresOnlyTheRowsThatSurvived() {
        val selecting = LibraryReducer.reduce(loaded, LibraryEvent.ToggleSelectionMode).state
        val selected = LibraryReducer.reduce(selecting, LibraryEvent.SelectAllLoaded).state
        val removed = LibraryReducer.reduce(
            LibraryReducer.reduce(selected, LibraryEvent.RequestBulkRemove).state,
            LibraryEvent.ConfirmBulkRemove,
        ).state

        val failed = LibraryReducer.reduce(
            removed,
            LibraryEvent.BulkRemoveFailed(ids = listOf("t1")),
        )

        assertEquals(1, failed.state.items.size)
        assertEquals("t1", failed.state.items.single().id)
        // All four were removed optimistically; only the failed one comes back.
        assertEquals(1, failed.state.totalCount)
        assertEquals("有 1 条收藏未能移除，已恢复", failed.state.bannerMessage)
    }

    @Test
    fun undoBulkReinsertsEveryRowAndAsksTheRepositoryToRestore() {
        val selecting = LibraryReducer.reduce(loaded, LibraryEvent.ToggleSelectionMode).state
        val selected = LibraryReducer.reduce(selecting, LibraryEvent.SelectAllLoaded).state
        val removed = LibraryReducer.reduce(
            LibraryReducer.reduce(selected, LibraryEvent.RequestBulkRemove).state,
            LibraryEvent.ConfirmBulkRemove,
        ).state

        val undone = LibraryReducer.reduce(removed, LibraryEvent.UndoBulkRemove)

        assertEquals(loaded.items.map { it.id }, undone.state.items.map { it.id })
        assertTrue(undone.state.lastBulkRemoved.isEmpty())
        val effect = undone.effects.filterIsInstance<LibraryEffect.RestoreBookmarks>().single()
        assertEquals(4, effect.bookmarks.size)
    }

    // ---- Name + reminder ----

    @Test
    fun openingMetaPrefillsTheStoredNameAndNeverReArmsAnExpiredReminder() {
        val state = loaded.copy(
            items = loaded.items.map { row ->
                if (row.id != "q1") {
                    row
                } else {
                    val quote = row.bookmark as ai.saniou.thread.domain.model.bookmark.Bookmark.Quote
                    row.copy(bookmark = quote.copy(name = "我的收藏"), name = "我的收藏", reminderDue = true)
                }
            },
        )
        val opened = LibraryReducer.reduce(state, LibraryEvent.OpenMeta("q1")).state

        assertEquals("q1", opened.metaId)
        assertEquals("我的收藏", opened.metaNameDraft)
        assertEquals(LibraryReminderChoice.None, opened.metaReminderDraft)
    }

    @Test
    fun submittingMetaEmitsARealWriteAndSavingUpdatesTheRow() {
        val opened = LibraryReducer.reduce(loaded, LibraryEvent.OpenMeta("q1")).state
        val typed = LibraryReducer.reduce(
            LibraryReducer.reduce(opened, LibraryEvent.MetaNameChanged("新名字")).state,
            LibraryEvent.MetaReminderChanged(LibraryReminderChoice.Tomorrow),
        ).state

        val submitting = LibraryReducer.reduce(typed, LibraryEvent.SubmitMeta)
        assertTrue(submitting.state.metaSaving)
        val effect = submitting.effects.single() as LibraryEffect.SaveMeta
        assertEquals("新名字", effect.name)
        assertEquals(86_400_000L, effect.reminderAtMs)

        val saved = LibraryReducer.reduce(submitting.state, LibraryEvent.MetaSaved)
        assertNull(saved.state.metaId)
        assertFalse(saved.state.metaSaving)
        assertEquals("新名字", saved.state.item("q1")?.displayTitle)
    }

    @Test
    fun aBlankNameClearsItInsteadOfStoringWhitespace() {
        val opened = LibraryReducer.reduce(loaded, LibraryEvent.OpenMeta("q1")).state
        val typed = LibraryReducer.reduce(opened, LibraryEvent.MetaNameChanged("   ")).state

        val effect = LibraryReducer.reduce(typed, LibraryEvent.SubmitMeta)
            .effects.single() as LibraryEffect.SaveMeta

        assertNull(effect.name)
        assertNull(effect.reminderAtMs)
    }

    // ---- Cloud sync (NMB only) ----

    @Test
    fun theSyncSheetOpensOnlyWhenTheHostBoundACloudSet() {
        val closed = LibraryReducer.reduce(loaded, LibraryEvent.OpenSync)
        assertFalse(closed.state.syncSheetOpen)
        assertTrue(closed.effects.isEmpty())

        val available = loaded.copy(syncAvailable = true)
        val opened = LibraryReducer.reduce(available, LibraryEvent.OpenSync)
        assertTrue(opened.state.syncSheetOpen)
    }

    @Test
    fun pushAndPullRunOneEffectAtATime() {
        val available = loaded.copy(syncAvailable = true, syncSheetOpen = true)
        val pushing = LibraryReducer.reduce(available, LibraryEvent.SyncPush)
        assertTrue(pushing.state.syncBusy)
        assertEquals(LibraryEffect.SyncPush, pushing.effects.single())

        val second = LibraryReducer.reduce(pushing.state, LibraryEvent.SyncPull)
        assertTrue(second.effects.isEmpty())

        val done = LibraryReducer.reduce(pushing.state, LibraryEvent.SyncSucceeded("已推送 2 条"))
        assertFalse(done.state.syncBusy)
        assertEquals("已推送 2 条", done.state.syncMessage)
    }

    @Test
    fun dueRemindersAreClearedThroughTheAdapter() {
        val due = loaded.copy(dueReminderCount = 3)
        val reduction = LibraryReducer.reduce(due, LibraryEvent.ClearDueReminders)

        assertEquals(LibraryEffect.ClearDueReminders, reduction.effects.single())
        assertEquals(0, LibraryReducer.reduce(due, LibraryEvent.DueRemindersCleared).state.dueReminderCount)
    }

}
