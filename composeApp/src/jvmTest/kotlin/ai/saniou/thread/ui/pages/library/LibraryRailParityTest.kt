package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.ui.pages.home.historyRows
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Library parity: the settings-style rail replaces the tab strip, every row carries a count
 * the store itself reported, and each section's empty state is the shared ThreadEmpty plate.
 */
@OptIn(ExperimentalTestApi::class)
class LibraryRailParityTest {

    @Test
    fun theRailReplacesTabsAndShowsRealCounts() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadLibraryPage(dependencies = libraryDependencies())
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadLibraryTestTags.Rail).assertExists()
        onNodeWithTag(ThreadLibraryTestTags.railRow("history")).assertExists()
        onNodeWithTag(ThreadLibraryTestTags.railRow("read-later")).assertExists()
        onNodeWithTag(ThreadLibraryTestTags.railRow("drafts")).assertExists()
        // Counts are the stores' own totals, not the number of loaded rows.
        onNodeWithText("7").assertExists()   // history totalItems
        onNodeWithText("3").assertExists()   // read-later totalItems
        onNodeWithText("2").assertExists()   // drafts size

        // Switching section keeps the keyset read; the read-later store answers with its row.
        onNodeWithTag(ThreadLibraryTestTags.railRow("read-later")).performClick()
        waitForIdle()
        onNodeWithText("稍后读条目").assertExists()
    }

    @Test
    fun theEmptySectionIsTheSharedThreadEmptyPlate() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadLibraryPage(
                    dependencies = libraryDependencies(
                        history = EmptyHistoryRepository,
                        readLater = EmptyReadLaterRepository,
                        drafts = EmptyDraftRepository,
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithText("还没有阅读记录").assertExists()
        onNodeWithText("打开帖子或文章后会出现在这里。").assertExists()
    }

    @Test
    fun theReadLaterEmptyPlateIsTheSharedThreadEmpty() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadLibraryPage(
                    dependencies = libraryDependencies(
                        history = EmptyHistoryRepository,
                        readLater = EmptyReadLaterRepository,
                    ),
                )
            }
        }
        waitForIdle()
        onNodeWithTag(ThreadLibraryTestTags.railRow("read-later")).performClick()
        waitForIdle()

        onNodeWithText("稍后读是空的").assertExists()
        onNodeWithText("在帖子里点收藏旁边的稍后读即可保存。").assertExists()
    }

    private fun libraryDependencies(
        history: HistoryRepository = CountedHistoryRepository(),
        readLater: ReadLaterRepository = CountedReadLaterRepository(),
        drafts: PostDraftRepository = CountedDraftRepository(),
    ) = ThreadLibraryDependencies(
        historyRepository = history,
        readLaterRepository = readLater,
        postDraftRepository = drafts,
    )
}

/** 7 history rows, only the first page loaded: the rail must show the store's total. */
private class CountedHistoryRepository : HistoryRepository {
    var pageReads = 0

    override fun getHistory(typeFilter: String?) = flowOf(PagingData.empty<HistoryItem>())
    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> = flowOf(emptyList())

    override suspend fun getHistoryPage(
        typeFilter: String?,
        request: PageRequest,
    ): Result<Page<HistoryItem>> {
        pageReads += 1
        return Result.success(
            Page(items = historyRows().take(2), totalItems = 7),
        )
    }

    override suspend fun addToHistory(item: HistoryItem) = Unit
    override suspend fun clearHistory() = Unit
}

private class CountedReadLaterRepository : ReadLaterRepository {
    var pageReads = 0

    override suspend fun add(item: ReadLaterItem): Result<ReadLaterItem> = Result.success(item)
    override suspend fun remove(id: String): Result<Unit> = Result.success(Unit)
    override fun isSaved(sourceId: String, sourceType: String, targetId: String): Flow<Boolean> =
        flowOf(false)
    override fun observeCount(): Flow<Long> = flowOf(3)

    override suspend fun getPage(request: PageRequest): Result<Page<ReadLaterItem>> {
        pageReads += 1
        return Result.success(
            Page(
                items = listOf(
                    ReadLaterItem(
                        id = "rl-1",
                        sourceId = "discourse",
                        sourceType = "topic",
                        targetId = "p1",
                        title = "稍后读条目",
                        excerpt = "摘要",
                        createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
                    ),
                ),
                totalItems = 3,
            ),
        )
    }

    override suspend fun clear(): Result<Unit> = Result.success(Unit)
}

private class CountedDraftRepository : PostDraftRepository {
    override suspend fun get(key: PostDraftKey): SavedPostDraft? = null

    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(
        listOf(
            draft("d1", "草稿一"),
            draft("d2", "草稿二"),
        ),
    )

    override suspend fun save(draft: SavedPostDraft) = Unit
    override suspend fun discard(key: PostDraftKey) = Unit

    private fun draft(id: String, title: String) = SavedPostDraft(
        key = PostDraftKey("discourse", PostDraftTargetKind.TOPIC, id),
        draft = PostDraft(content = "内容", title = title),
        updatedAtEpochMillis = 1_700_000_000_000,
    )
}

private object EmptyHistoryRepository : HistoryRepository {
    override fun getHistory(typeFilter: String?) = flowOf(PagingData.empty<HistoryItem>())
    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> = flowOf(emptyList())
    override suspend fun getHistoryPage(
        typeFilter: String?,
        request: PageRequest,
    ): Result<Page<HistoryItem>> = Result.success(Page(emptyList(), totalItems = 0))

    override suspend fun addToHistory(item: HistoryItem) = Unit
    override suspend fun clearHistory() = Unit
}

private object EmptyReadLaterRepository : ReadLaterRepository {
    override suspend fun add(item: ReadLaterItem): Result<ReadLaterItem> = Result.success(item)
    override suspend fun remove(id: String): Result<Unit> = Result.success(Unit)
    override fun isSaved(sourceId: String, sourceType: String, targetId: String): Flow<Boolean> =
        flowOf(false)

    override fun observeCount(): Flow<Long> = flowOf(0)
    override suspend fun getPage(request: PageRequest): Result<Page<ReadLaterItem>> =
        Result.success(Page(emptyList(), totalItems = 0))

    override suspend fun clear(): Result<Unit> = Result.success(Unit)
}

private object EmptyDraftRepository : PostDraftRepository {
    override suspend fun get(key: PostDraftKey): SavedPostDraft? = null

    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(emptyList())
    override suspend fun save(draft: SavedPostDraft) = Unit
    override suspend fun discard(key: PostDraftKey) = Unit
}
