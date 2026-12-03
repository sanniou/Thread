package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_browse_history
import thread.composeapp.generated.resources.label_post

@OptIn(ExperimentalTestApi::class)
class HistoryPageSmokeTest {

    private val accessedAt = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private val topic = Topic(
        id = "topic-1",
        channelId = "channel-1",
        channelName = "General",
        title = "History topic title",
        content = "History body text",
        summary = null,
        author = Author(id = "author-1", name = "Alice"),
        createdAt = accessedAt,
        commentCount = 3,
        sourceId = "nmb",
        sourceName = "nmb",
        sourceUrl = "https://example.invalid/topic-1",
    )

    private fun historyDi(items: List<HistoryItem>) = testAppDi {
        bindProvider<HistoryRepository>(overrides = true) {
            object : HistoryRepository {
                override fun getHistory(typeFilter: String?): Flow<PagingData<HistoryItem>> =
                    flowOf(PagingData.from(items))

                override fun observeRecent(limit: Int): Flow<List<HistoryItem>> =
                    flowOf(items)

                override suspend fun addToHistory(item: HistoryItem) = Unit
                override suspend fun clearHistory() = Unit
            }
        }
    }

    @Test
    fun rendersScaffoldTitleFiltersAndTopicRows() = runComposeUiTest {
        val di = historyDi(listOf(HistoryPost(post = topic, accessTime = accessedAt)))
        var title = ""
        var allLabel = ""
        var postLabel = ""
        setContent {
            PageTestHost(di = di, page = HistoryPage()) {
                title = stringResource(Res.string.label_browse_history)
                allLabel = stringResource(Res.string.label_all)
                postLabel = stringResource(Res.string.label_post)
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("History topic title").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(title).assertIsDisplayed()
        onNodeWithText("History topic title").assertIsDisplayed()
        onNodeWithText(allLabel).assertIsSelected()

        onNodeWithText(postLabel).assertIsNotSelected().performClick()
        waitForIdle()

        onNodeWithText(postLabel).assertIsSelected()
        onNodeWithText(allLabel).assertIsNotSelected()
    }

    @Test
    fun emptyHistoryStillRendersTheShell() = runComposeUiTest {
        val di = historyDi(emptyList())
        var title = ""
        setContent {
            PageTestHost(di = di, page = HistoryPage()) {
                title = stringResource(Res.string.label_browse_history)
            }
        }
        waitForIdle()

        onNodeWithText(title).assertIsDisplayed()
        onNodeWithText("History topic title").assertDoesNotExist()
    }
}
