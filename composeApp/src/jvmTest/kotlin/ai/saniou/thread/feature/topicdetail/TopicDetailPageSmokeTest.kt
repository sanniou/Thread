package ai.saniou.thread.feature.topicdetail

import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.PageTestTopicRepository
import ai.saniou.thread.feature.PAGE_TEST_TOPIC_ID
import ai.saniou.thread.feature.pageTestComment
import ai.saniou.thread.feature.pageTestTopicMetadata
import ai.saniou.thread.feature.testAppDi
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import cafe.adriel.voyager.navigator.Navigator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

/** Page smoke coverage for the public [TopicDetailPage] route. */
@OptIn(ExperimentalTestApi::class)
class TopicDetailPageSmokeTest {

    private fun detailDi(repository: PageTestTopicRepository) = testAppDi {
        bindProvider<TopicRepository>(overrides = true) { repository }
        bindProvider<SourceRepository>(overrides = true) {
            PageTestSourceRepository(listOf())
        }
    }

    @Test
    fun rendersTheTopicHeroAndFirstReply() = runComposeUiTest {
        val repository = PageTestTopicRepository().apply {
            metadata = { _, topicId ->
                flowOf(pageTestTopicMetadata(id = topicId, title = "Topic title"))
            }
            comments = listOf(
                pageTestComment(
                    id = PAGE_TEST_TOPIC_ID,
                    content = "Opening post body",
                    floor = 1,
                ),
                pageTestComment(id = "reply-1", content = "first reply", floor = 2),
            )
        }
        val di = detailDi(repository)
        setContent {
            PageTestHost(di = di, page = TopicDetailPage(PAGE_TEST_TOPIC_ID))
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("first reply").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Topic title").assertIsDisplayed()
        onNodeWithText("Opening post body").assertIsDisplayed()
        onNodeWithText("first reply").assertIsDisplayed()
        assertEquals(
            listOf(Triple("nmb", PAGE_TEST_TOPIC_ID, false)),
            repository.metadataCalls,
        )
    }

    @Test
    fun twoTopicRoutesGetIndependentViewModels() = runComposeUiTest {
        val repository = PageTestTopicRepository().apply {
            metadata = { _, topicId ->
                flowOf(pageTestTopicMetadata(id = topicId, title = "topic $topicId"))
            }
            comments = listOf(pageTestComment(id = "reply-1", content = "shared reply"))
        }
        val di = detailDi(repository)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                org.kodein.di.compose.withDI(di) {
                    Navigator(TopicDetailPage("topic-1")) {
                        Column {
                            TopicDetailPage("topic-1").Content()
                            TopicDetailPage("topic-2").Content()
                        }
                    }
                }
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            repository.metadataCalls.map { it.second }.toSet() == setOf("topic-1", "topic-2")
        }
        // A shared ViewModel would only ever load the first route id.
        assertEquals(2, repository.metadataCalls.size)
        onNodeWithText("topic topic-1").assertExists()
        onNodeWithText("topic topic-2").assertExists()
    }

    @Test
    fun metadataFailureRendersTheErrorSlotInsteadOfTheHero() = runComposeUiTest {
        val repository = PageTestTopicRepository().apply {
            metadata = { _, _ ->
                flow { throw IllegalStateException("topic-broken") }
            }
        }
        val di = detailDi(repository)
        setContent {
            PageTestHost(di = di, page = TopicDetailPage(PAGE_TEST_TOPIC_ID))
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("topic-broken").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("topic-broken").assertIsDisplayed()
        onNodeWithText("Opening post body").assertDoesNotExist()
    }
}
