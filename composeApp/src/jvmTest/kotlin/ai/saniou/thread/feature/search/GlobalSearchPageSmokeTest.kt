package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.DI
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_reply
import thread.composeapp.generated.resources.label_activity
import thread.composeapp.generated.resources.label_article
import thread.composeapp.generated.resources.label_global_discovery
import thread.composeapp.generated.resources.label_topic
import thread.composeapp.generated.resources.s_0dfffe9881
import thread.composeapp.generated.resources.s_61bcd04508
import thread.composeapp.generated.resources.s_6c53fc701c
import thread.composeapp.generated.resources.s_98d1a2291c
import thread.composeapp.generated.resources.s_a970323576
import thread.composeapp.generated.resources.s_cf392f36e1
import thread.composeapp.generated.resources.s_e5acde55aa

/** Page-level smoke coverage for [GlobalSearchPage] driven through the real DI graph. */
@OptIn(ExperimentalTestApi::class)
class GlobalSearchPageSmokeTest {

    private val topicResult = GlobalSearchResult(
        type = GlobalSearchType.TOPIC,
        id = "topic-1",
        sourceId = "nmb",
        sourceName = "NMB",
        title = "Kotlin coroutines explained",
        snippet = "Structured concurrency notes",
        author = "Alice",
        publishedAtEpochMillis = 1_700_000_000_000,
    )

    private fun searchDi(repository: GlobalSearchRepository): DI = testAppDi {
        bindProvider<GlobalSearchRepository>(overrides = true) { repository }
    }

    @Test
    fun rendersScaffoldHeroGuidanceAndTypeFilters() = runComposeUiTest {
        val di = searchDi(FakeGlobalSearchRepository())
        var screenTitle = ""
        var eyebrow = ""
        var subtitle = ""
        var heroTitle = ""
        var guidanceTitle = ""
        var guidanceDetail = ""
        var placeholder = ""
        var topicLabel = ""
        var replyLabel = ""
        var articleLabel = ""
        var activityLabel = ""
        setContent {
            PageTestHost(di = di, page = GlobalSearchPage) {
                screenTitle = stringResource(Res.string.label_global_discovery)
                eyebrow = stringResource(Res.string.s_cf392f36e1)
                subtitle = stringResource(Res.string.s_61bcd04508)
                heroTitle = stringResource(Res.string.s_6c53fc701c)
                guidanceTitle = stringResource(Res.string.s_e5acde55aa)
                guidanceDetail = stringResource(Res.string.s_0dfffe9881)
                placeholder = stringResource(Res.string.s_a970323576)
                topicLabel = stringResource(Res.string.label_topic)
                replyLabel = stringResource(Res.string.action_reply)
                articleLabel = stringResource(Res.string.label_article)
                activityLabel = stringResource(Res.string.label_activity)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithText(eyebrow).assertIsDisplayed()
        onNodeWithText(subtitle).assertIsDisplayed()
        onNodeWithText(heroTitle).assertIsDisplayed()
        onNodeWithText(guidanceTitle).assertIsDisplayed()
        onNodeWithText(guidanceDetail).assertIsDisplayed()
        onNodeWithText(placeholder).assertIsDisplayed()
        onNodeWithTag(GlobalSearchPage.STATE_SLOT_TAG).assertExists()

        onNodeWithText(topicLabel).assertExists()
        onNodeWithText(replyLabel).assertExists()
        onNodeWithText(articleLabel).assertExists()
        onNodeWithText(activityLabel).assertExists()
    }

    @Test
    fun typingAQueryRendersResultRowsAndTheHitMetric() = runComposeUiTest {
        val repository = FakeGlobalSearchRepository(
            response = GlobalSearchResponse(
                query = "kot",
                results = listOf(topicResult),
                topicCount = 1,
                commentCount = 0,
                articleCount = 0,
            ),
        )
        val di = searchDi(repository)
        var placeholder = ""
        var hitMetric = ""
        setContent {
            PageTestHost(di = di, page = GlobalSearchPage) {
                placeholder = stringResource(Res.string.s_a970323576)
                hitMetric = stringResource(Res.string.s_98d1a2291c, 1L)
            }
        }
        waitForIdle()

        onNodeWithText(placeholder).performTextInput("kot")
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Kotlin coroutines explained").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText("Kotlin coroutines explained").assertIsDisplayed()
        onNodeWithText("Structured concurrency notes").assertIsDisplayed()
        onNodeWithText(hitMetric).assertExists()
        kotlin.test.assertEquals(listOf("kot"), repository.queries.toList())
    }

    @Test
    fun searchFailurePublishesTheMessageAndKeepsTheEmptyStateSlot() = runComposeUiTest {
        val repository = FakeGlobalSearchRepository(
            failure = IllegalStateException("offline-search"),
        )
        val di = searchDi(repository)
        var placeholder = ""
        setContent {
            PageTestHost(di = di, page = GlobalSearchPage) {
                placeholder = stringResource(Res.string.s_a970323576)
            }
        }
        waitForIdle()

        onNodeWithText(placeholder).performTextInput("kot")
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("offline-search").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText("offline-search").assertExists()
        onNodeWithTag(GlobalSearchPage.STATE_SLOT_TAG).assertExists()
        onNodeWithText("Kotlin coroutines explained").assertDoesNotExist()
    }

    private class FakeGlobalSearchRepository(
        private val response: GlobalSearchResponse? = null,
        private val failure: Throwable? = null,
    ) : GlobalSearchRepository {
        private val queryLog = CopyOnWriteArrayList<String>()

        /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
        val queries: List<String> get() = queryLog

        override suspend fun search(
            query: String,
            types: Set<GlobalSearchType>,
            limitPerType: Long,
        ): GlobalSearchResponse {
            queryLog += query
            failure?.let { throw it }
            return response ?: GlobalSearchResponse(
                query = query,
                results = emptyList(),
                topicCount = 0,
                commentCount = 0,
                articleCount = 0,
            )
        }
    }
}
