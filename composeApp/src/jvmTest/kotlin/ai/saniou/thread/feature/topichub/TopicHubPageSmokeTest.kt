package ai.saniou.thread.feature.topichub

import ai.saniou.forum.workflow.topichub.TopicHubPage
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.PageTestTopicRepository
import ai.saniou.thread.feature.pageTestChannel
import ai.saniou.thread.feature.pageTestSource
import ai.saniou.thread.feature.pageTestTopic
import ai.saniou.thread.feature.pageTestTopicMetadata
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

private const val HUB_SOURCE_ID = "tieba"

private class FakeTopicHubRepository(
    var result: Result<TopicHub> = Result.success(
        TopicHub(
            id = "hub-1",
            name = "Hub name",
            description = "Hub description",
            discussCount = 12,
            relatedThreads = listOf(pageTestTopic(id = "hub-thread", title = "Hub thread")),
            relatedForums = listOf(pageTestChannel(name = "Related channel")),
        ),
    ),
) : TopicHubRepository {
    val calls = mutableListOf<Triple<String, String, String>>()

    override suspend fun getTopicHub(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<TopicHub> {
        calls += Triple(sourceId, topicId, topicName)
        return result
    }
}

/** Rendered smoke coverage for the read-only topic aggregation hub. */
@OptIn(ExperimentalTestApi::class)
class TopicHubPageSmokeTest {

    private fun hubDi(
        repository: FakeTopicHubRepository,
        topics: PageTestTopicRepository = PageTestTopicRepository(),
    ) = testAppDi {
        bindProvider<TopicHubRepository>(overrides = true) { repository }
        bindProvider<TopicRepository>(overrides = true) { topics }
        bindProvider<SourceRepository>(overrides = true) {
            PageTestSourceRepository(
                listOf(
                    pageTestSource(
                        id = HUB_SOURCE_ID,
                        capabilities = SourceCapabilities(supportsTopicHub = true),
                    ),
                ),
            )
        }
    }

    @Test
    fun rendersTheHubHeaderRelatedForumAndOpensARelatedThread() = runComposeUiTest {
        val repository = FakeTopicHubRepository()
        val topics = PageTestTopicRepository().apply {
            metadata = { _, topicId ->
                flowOf(pageTestTopicMetadata(id = topicId, title = "Topic detail"))
            }
        }
        val di = hubDi(repository, topics)
        setContent {
            PageTestHost(
                di = di,
                page = TopicHubPage(
                    sourceId = HUB_SOURCE_ID,
                    topicId = "hub-1",
                    topicName = "Hub fallback",
                ),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Hub thread").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(onAllNodesWithText("Hub name").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("Hub description").assertIsDisplayed()
        onNodeWithText("Related channel").assertIsDisplayed()
        onNodeWithText("Hub thread").assertIsDisplayed()

        onNodeWithText("Hub thread").performClick()
        waitUntil(timeoutMillis = 10_000) { topics.metadataCalls.any { it.second == "hub-thread" } }
        onNodeWithText("Topic detail").assertIsDisplayed()
    }

    @Test
    fun anEmptyHubKeepsTheHeaderAndOmitsThreadRows() = runComposeUiTest {
        val repository = FakeTopicHubRepository(
            result = Result.success(
                TopicHub(
                    id = "hub-empty",
                    name = "Empty hub",
                    description = "No threads yet",
                    relatedThreads = emptyList(),
                ),
            ),
        )
        val di = hubDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = TopicHubPage(sourceId = HUB_SOURCE_ID, topicId = "hub-empty"),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Empty hub").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(onAllNodesWithText("Empty hub").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("Hub thread").assertDoesNotExist()
    }

    @Test
    fun aFailedHubLoadRendersTheErrorSlot() = runComposeUiTest {
        val repository = FakeTopicHubRepository(
            result = Result.failure(IllegalStateException("hub-offline")),
        )
        val di = hubDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = TopicHubPage(sourceId = HUB_SOURCE_ID, topicId = "hub-1"),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("hub-offline").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("hub-offline").assertIsDisplayed()
    }
}
