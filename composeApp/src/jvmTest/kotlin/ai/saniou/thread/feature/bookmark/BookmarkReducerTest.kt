package ai.saniou.thread.feature.bookmark

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BookmarkReducerTest {

    @Test
    fun queryChangeOnlyTouchesTheQuery() {
        val state = BookmarkUiState(selectedTags = listOf(testTag("a")))

        val next = BookmarkReducer.reduce(state, BookmarkAction.SearchQueryChanged("kotlin"))

        assertEquals("kotlin", next.searchQuery)
        assertEquals(state.selectedTags, next.selectedTags)
        assertFalse(next.isSelectionMode)
    }

    @Test
    fun selectingAnAlreadySelectedTagIsANoOp() {
        val tag = testTag("a")
        val state = BookmarkUiState(selectedTags = listOf(tag))

        val next = BookmarkReducer.reduce(state, BookmarkAction.TagSelected(tag))

        assertSame(state, next)
    }

    @Test
    fun selectedTagsCanBeAddedAndRemoved() {
        val first = testTag("a")
        val second = testTag("b")

        val added = BookmarkReducer.reduce(
            BookmarkUiState(selectedTags = listOf(first)),
            BookmarkAction.TagSelected(second),
        )
        assertEquals(listOf(first, second), added.selectedTags)

        val removed = BookmarkReducer.reduce(added, BookmarkAction.TagDeselected(first))
        assertEquals(listOf(second), removed.selectedTags)
    }

    @Test
    fun tagsLoadedReplacesTheAvailableTags() {
        val tags = listOf(testTag("a"), testTag("b"))

        val next = BookmarkReducer.reduce(
            BookmarkUiState(allTags = listOf(testTag("old"))),
            BookmarkAction.TagsLoaded(tags),
        )

        assertEquals(tags, next.allTags)
    }

    @Test
    fun selectionModeToggleClearsTheSelection() {
        val state = BookmarkUiState(isSelectionMode = false, selectedBookmarks = setOf("a"))

        val next = BookmarkReducer.reduce(state, BookmarkAction.SelectionModeToggled)

        assertTrue(next.isSelectionMode)
        assertTrue(next.selectedBookmarks.isEmpty())
    }

    @Test
    fun bookmarkSelectionTogglesMembership() {
        val selected = BookmarkReducer.reduce(
            BookmarkUiState(isSelectionMode = true),
            BookmarkAction.BookmarkSelectionToggled("a"),
        )
        assertEquals(setOf("a"), selected.selectedBookmarks)

        val deselected = BookmarkReducer.reduce(
            selected,
            BookmarkAction.BookmarkSelectionToggled("a"),
        )
        assertTrue(deselected.selectedBookmarks.isEmpty())
    }

    @Test
    fun selectionClearedLeavesSelectionMode() {
        val state = BookmarkUiState(isSelectionMode = true, selectedBookmarks = setOf("a", "b"))

        val next = BookmarkReducer.reduce(state, BookmarkAction.SelectionCleared)

        assertFalse(next.isSelectionMode)
        assertTrue(next.selectedBookmarks.isEmpty())
    }
}
