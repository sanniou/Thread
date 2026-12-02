package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.usecase.bookmark.GetBookmarksUseCase
import ai.saniou.thread.domain.usecase.bookmark.GetTagsUseCase
import ai.saniou.thread.domain.usecase.bookmark.RemoveBookmarkUseCase
import ai.saniou.thread.feature.FakeBookmarkRepository
import ai.saniou.thread.feature.FakeTagRepository
import ai.saniou.thread.feature.runAppViewModelTest
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [BookmarkViewModel]: paging/tags are exposed from the holder and the
 * selection/search events are forwarded without adapter-side decisions.
 */
class BookmarkViewModelTest {

    @Test
    fun exposesTheHolderInitialStateAndTags() = runAppViewModelTest {
        val harness = BookmarkViewModelHarness()
        harness.tags.tags.value = listOf(testTag("android"))

        val viewModel = harness.createViewModel()
        runCurrent()

        val state = viewModel.state.value
        assertEquals(listOf("tag-android"), state.allTags.map { it.id })
        assertEquals("", state.searchQuery)
        assertEquals(emptyList(), state.selectedTags)
        assertFalse(state.isSelectionMode)
    }

    @Test
    fun searchAndTagSelectionAreForwardedToTheHolder() = runAppViewModelTest {
        val harness = BookmarkViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(BookmarkContract.Event.OnSearchQueryChanged("kotlin"))
        assertEquals("kotlin", viewModel.state.value.searchQuery)

        viewModel.onEvent(BookmarkContract.Event.OnTagSelected(testTag("android")))
        assertEquals(listOf("android"), viewModel.state.value.selectedTags.map { it.name })
    }

    @Test
    fun selectionModeEventsAreForwardedToTheHolder() = runAppViewModelTest {
        val viewModel = BookmarkViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(BookmarkContract.Event.ToggleSelectionMode)
        assertTrue(viewModel.state.value.isSelectionMode)

        viewModel.onEvent(BookmarkContract.Event.ToggleBookmarkSelection("bookmark-1"))
        assertEquals(setOf("bookmark-1"), viewModel.state.value.selectedBookmarks)

        viewModel.onEvent(BookmarkContract.Event.ToggleSelectionMode)
        assertFalse(viewModel.state.value.isSelectionMode)
        assertEquals(emptySet(), viewModel.state.value.selectedBookmarks)
    }

    @Test
    fun deleteGoesThroughTheInjectedRepository() = runAppViewModelTest {
        val harness = BookmarkViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(BookmarkContract.Event.DeleteBookmark(testBookmark("bookmark-1")))
        runCurrent()

        assertEquals(listOf("bookmark-1"), harness.bookmarks.removed)
    }
}

private class BookmarkViewModelHarness(
    val bookmarks: FakeBookmarkRepository = FakeBookmarkRepository(),
    val tags: FakeTagRepository = FakeTagRepository(),
) {
    fun createViewModel(): BookmarkViewModel = BookmarkViewModel(
        getBookmarksUseCase = GetBookmarksUseCase(bookmarks),
        removeBookmarkUseCase = RemoveBookmarkUseCase(bookmarks),
        getTagsUseCase = GetTagsUseCase(tags),
    )
}
