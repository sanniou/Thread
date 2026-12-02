package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class BookmarkStateHolderTest {

    @Test
    fun initialPagingStartsOnlyAfterTheDebounce() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        harness.collectPaging(backgroundScope)
        runCurrent()
        assertTrue(harness.queries.isEmpty())

        advanceTimeBy(BookmarkStateHolder.BOOKMARK_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(harness.queries.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("" to emptyList()), harness.queries)
    }

    @Test
    fun queryChangesAreDebouncedAndOnlyTheLastOneIsUsed() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        harness.collectPaging(backgroundScope)
        advanceTimeBy(BookmarkStateHolder.BOOKMARK_DEBOUNCE_MILLIS)
        runCurrent()
        harness.queries.clear()

        harness.holder.onEvent(BookmarkContract.Event.OnSearchQueryChanged("kot"))
        advanceTimeBy(150)
        harness.holder.onEvent(BookmarkContract.Event.OnSearchQueryChanged("kotlin"))
        advanceTimeBy(BookmarkStateHolder.BOOKMARK_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(harness.queries.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("kotlin" to emptyList()), harness.queries)
        assertEquals("kotlin", harness.state.searchQuery)
    }

    @Test
    fun tagSelectionIsIdempotentAndPassesTagNamesToPaging() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        harness.collectPaging(backgroundScope)
        val tag = testTag("read-later")
        advanceTimeBy(BookmarkStateHolder.BOOKMARK_DEBOUNCE_MILLIS)
        runCurrent()
        harness.queries.clear()

        harness.holder.onEvent(BookmarkContract.Event.OnTagSelected(tag))
        harness.holder.onEvent(BookmarkContract.Event.OnTagSelected(tag))
        advanceTimeBy(BookmarkStateHolder.BOOKMARK_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals(listOf(tag), harness.state.selectedTags)
        assertEquals(listOf("" to listOf("read-later")), harness.queries)
    }

    @Test
    fun deselectingATagDropsItFromTheFilter() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        val tag = testTag("read-later")
        harness.holder.onEvent(BookmarkContract.Event.OnTagSelected(tag))
        runCurrent()
        harness.holder.onEvent(BookmarkContract.Event.OnTagDeselected(tag))
        runCurrent()

        assertTrue(harness.state.selectedTags.isEmpty())
    }

    @Test
    fun observedTagsArePublishedInState() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        val tags = listOf(testTag("a"), testTag("b"))
        harness.tags.value = tags
        runCurrent()

        assertEquals(tags, harness.state.allTags)
    }

    @Test
    fun togglingSelectionModeAlwaysClearsTheSelection() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        harness.holder.onEvent(BookmarkContract.Event.ToggleSelectionMode)
        harness.holder.onEvent(BookmarkContract.Event.ToggleBookmarkSelection("bookmark-1"))
        assertTrue(harness.state.isSelectionMode)
        assertEquals(setOf("bookmark-1"), harness.state.selectedBookmarks)

        harness.holder.onEvent(BookmarkContract.Event.ToggleSelectionMode)
        assertFalse(harness.state.isSelectionMode)
        assertTrue(harness.state.selectedBookmarks.isEmpty())
    }

    @Test
    fun selectingABookmarkTwiceRemovesItFromTheSelection() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        harness.holder.onEvent(BookmarkContract.Event.ToggleBookmarkSelection("bookmark-1"))
        harness.holder.onEvent(BookmarkContract.Event.ToggleBookmarkSelection("bookmark-1"))

        assertTrue(harness.state.selectedBookmarks.isEmpty())
    }

    @Test
    fun deletingASingleBookmarkRemovesItAndShowsASnackbar() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        val bookmark = testBookmark("bookmark-1")

        harness.holder.onEvent(BookmarkContract.Event.DeleteBookmark(bookmark))
        runCurrent()

        assertEquals(listOf("bookmark-1"), harness.removed)
        assertEquals(
            "bookmark-removed",
            (harness.holder.effects.first() as BookmarkContract.Effect.ShowSnackbar).message,
        )
    }

    @Test
    fun emptyBulkDeleteDoesNothing() = runTest {
        val harness = BookmarkHarness(backgroundScope)

        harness.holder.onEvent(BookmarkContract.Event.DeleteSelectedBookmarks)
        runCurrent()

        assertTrue(harness.removed.isEmpty())
        assertFalse(harness.state.isSelectionMode)
    }

    @Test
    fun bulkDeleteRemovesEverySelectedIdThenLeavesSelectionMode() = runTest {
        val harness = BookmarkHarness(backgroundScope)
        harness.holder.onEvent(BookmarkContract.Event.ToggleSelectionMode)
        harness.holder.onEvent(BookmarkContract.Event.ToggleBookmarkSelection("bookmark-1"))
        harness.holder.onEvent(BookmarkContract.Event.ToggleBookmarkSelection("bookmark-2"))

        harness.holder.onEvent(BookmarkContract.Event.DeleteSelectedBookmarks)
        runCurrent()

        assertEquals(listOf("bookmark-1", "bookmark-2"), harness.removed)
        assertEquals(
            "bookmarks-removed:2",
            (harness.holder.effects.first() as BookmarkContract.Effect.ShowSnackbar).message,
        )
        assertFalse(harness.state.isSelectionMode)
        assertTrue(harness.state.selectedBookmarks.isEmpty())
    }

    @Test
    fun pagingReplacementKeepsTheRestOfTheState() {
        val paging = flowOf(PagingData.empty<Bookmark>())
        val state = BookmarkUiState(searchQuery = "q", isSelectionMode = true)

        val next = BookmarkReducer.reduce(
            state,
            BookmarkAction.BookmarksPagingDataReplaced(paging),
        )

        assertEquals(paging, next.bookmarksPagingData)
        assertEquals("q", next.searchQuery)
        assertTrue(next.isSelectionMode)
        assertNull(next.error)
    }
}

private const val REMOVED_MESSAGE = "bookmark-removed"

private class BookmarkHarness(scope: CoroutineScope) {
    val queries = mutableListOf<Pair<String, List<String>>>()
    val tags = MutableStateFlow<List<Tag>>(emptyList())
    val removed = mutableListOf<String>()

    val holder = BookmarkStateHolder(
        dependencies = BookmarkDependencies(
            getBookmarks = { query, tagNames ->
                queries += query to tagNames
                flowOf(PagingData.empty())
            },
            removeBookmark = { id -> removed += id },
            observeTags = { tags },
            texts = BookmarkTextResolver { text ->
                when (text) {
                    BookmarkText.BookmarkRemoved -> REMOVED_MESSAGE
                    is BookmarkText.BookmarksRemoved -> "bookmarks-removed:${text.count}"
                }
            },
        ),
        scope = scope,
    )

    val state: BookmarkUiState get() = holder.state.value

    /** Collects the state-owned paging flow so the cached pager actually starts. */
    fun collectPaging(scope: CoroutineScope) {
        scope.launch {
            holder.state
                .map { it.bookmarksPagingData }
                .distinctUntilChanged()
                .collectLatest { paging -> paging.collect { } }
        }
    }
}

internal fun testTag(name: String, id: String = "tag-$name") = Tag(
    id = id,
    name = name,
    type = TagType.USER,
)

internal fun testBookmark(id: String) = Bookmark.Text(
    id = id,
    createdAt = Instant.fromEpochSeconds(1),
    tags = emptyList(),
    content = "content-$id",
)
