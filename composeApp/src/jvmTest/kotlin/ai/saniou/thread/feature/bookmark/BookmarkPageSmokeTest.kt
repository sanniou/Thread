package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.TagRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.StaticPagingSource
import ai.saniou.thread.feature.staticFlow
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.DI
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_edit
import thread.composeapp.generated.resources.s_d4dcb361a4
import thread.composeapp.generated.resources.s_e6f497d8b4

@OptIn(ExperimentalTestApi::class)
class BookmarkPageSmokeTest {

    private val reading = Tag(id = "tag-reading", name = "reading")

    private val bookmark = Bookmark.Text(
        id = "bookmark-1",
        createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
        tags = listOf(reading),
        content = "Saved thought",
    )

    private fun bookmarkDi(): DI = testAppDi {
        bindProvider<BookmarkRepository>(overrides = true) {
            FakeBookmarkRepository(listOf(bookmark))
        }
        bindProvider<TagRepository>(overrides = true) {
            object : TagRepository {
                override fun getAllTags(): Flow<List<Tag>> = staticFlow(listOf(reading))
            }
        }
    }

    @Test
    fun rendersScaffoldTitleContentRowAndTagFilters() = runComposeUiTest {
        val di = bookmarkDi()
        var screenTitle = ""
        var editLabel = ""
        setContent {
            PageTestHost(di = di, page = BookmarkPage) {
                screenTitle = stringResource(Res.string.s_e6f497d8b4)
                editLabel = stringResource(Res.string.action_edit)
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Saved thought").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithText("Saved thought").assertIsDisplayed()
        // The item's tag chip and the filter bar both expose the tag name.
        onAllNodesWithText("reading").fetchSemanticsNodes().let { nodes ->
            kotlin.test.assertTrue(nodes.size >= 2, "expected tag chip + filter chip, got ${nodes.size}")
        }
        onNodeWithText(editLabel).assertIsDisplayed()
    }

    @Test
    fun editActionEntersSelectionMode() = runComposeUiTest {
        val di = bookmarkDi()
        var editLabel = ""
        var selectionSubtitle = ""
        setContent {
            PageTestHost(di = di, page = BookmarkPage) {
                editLabel = stringResource(Res.string.action_edit)
                selectionSubtitle = stringResource(Res.string.s_d4dcb361a4)
            }
        }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Saved thought").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText(editLabel).performClick()
        waitForIdle()

        onNodeWithText(selectionSubtitle).assertIsDisplayed()
        onNodeWithText(editLabel).assertDoesNotExist()
    }

    @Test
    fun emptyRepositoryKeepsTheScaffoldAndRendersNoRows() = runComposeUiTest {
        val di = testAppDi {
            bindProvider<BookmarkRepository>(overrides = true) {
                FakeBookmarkRepository(emptyList())
            }
            bindProvider<TagRepository>(overrides = true) {
                object : TagRepository {
                    override fun getAllTags(): Flow<List<Tag>> = staticFlow(emptyList())
                }
            }
        }
        var screenTitle = ""
        var editLabel = ""
        setContent {
            PageTestHost(di = di, page = BookmarkPage) {
                screenTitle = stringResource(Res.string.s_e6f497d8b4)
                editLabel = stringResource(Res.string.action_edit)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithText(editLabel).assertIsDisplayed()
        onNodeWithText("Saved thought").assertDoesNotExist()
    }

    @Test
    fun repositoryFailureRendersTheErrorSlot() = runComposeUiTest {
        val di = testAppDi {
            bindProvider<BookmarkRepository>(overrides = true) {
                object : BookmarkRepository {
                    override fun getBookmarks(
                        query: String?,
                        tags: List<String>?,
                    ): PagingSource<Int, Bookmark> = FailingPagingSource()

                    override suspend fun addBookmark(bookmark: Bookmark) = Unit
                    override suspend fun removeBookmark(id: String) = Unit
                    override fun isBookmarked(id: String): Flow<Boolean> = staticFlow(false)
                }
            }
            bindProvider<TagRepository>(overrides = true) {
                object : TagRepository {
                    override fun getAllTags(): Flow<List<Tag>> = staticFlow(emptyList())
                }
            }
        }
        setContent {
            PageTestHost(di = di, page = BookmarkPage)
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("offline-bookmarks").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("offline-bookmarks").assertIsDisplayed()
    }

    private class FailingPagingSource : PagingSource<Int, Bookmark>() {
        override fun getRefreshKey(state: PagingState<Int, Bookmark>): Int? = null

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Bookmark> =
            LoadResult.Error(IllegalStateException("offline-bookmarks"))
    }

    private class FakeBookmarkRepository(
        private val bookmarks: List<Bookmark>,
    ) : BookmarkRepository {
        override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
            StaticPagingSource(bookmarks)

        override suspend fun addBookmark(bookmark: Bookmark) = Unit

        override suspend fun removeBookmark(id: String) = Unit

        override fun isBookmarked(id: String): Flow<Boolean> =
            staticFlow(bookmarks.any { it.id == id })
    }
}
