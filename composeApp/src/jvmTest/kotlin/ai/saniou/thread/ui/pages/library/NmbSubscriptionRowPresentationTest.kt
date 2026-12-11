package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The 订阅 shelf row: an A岛 (NMB) feed topic names its author by hash, hides the 无名氏/无标题
 * sentinels and shows the body when the title is absent. Tieba keeps its display name and title.
 *
 * The capabilities arrive through [ThreadLibraryDependencies.capabilitiesOf], the same
 * boundary every other stored/list row uses; the row never tests a source id.
 */
@OptIn(ExperimentalTestApi::class)
class NmbSubscriptionRowPresentationTest {

    private val nmbCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsPagination = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    private fun nmbTopic(title: String = "无标题") = Topic(
        id = "1001",
        channelId = "4",
        channelName = "综合版1",
        title = title,
        content = "主楼正文",
        summary = null,
        author = Author(id = "po-hash", name = "无名氏", sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = 3,
        sourceId = "nmb",
        sourceName = "A岛",
        sourceUrl = "https://nmb.ai/thread/1001",
    )

    private fun tiebaTopic() = Topic(
        id = "2002",
        channelId = "dev",
        channelName = "开发",
        title = "贴吧标题",
        content = "正文",
        summary = null,
        author = Author(id = "uid-1", name = "吧友甲", sourceName = "tieba"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = 1,
        sourceId = "tieba",
        sourceName = "贴吧",
        sourceUrl = "https://tieba.baidu.com/p/2002",
    )

    @Test
    fun nmbSubscriptionRowNamesTheHashAndHidesTheSentinels() =
        runDesktopComposeUiTest(width = 960, height = 640) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    SubscriptionTopicRow(
                        topic = nmbTopic(),
                        capabilities = nmbCapabilities,
                        onClick = null,
                    )
                }
            }
            waitForIdle()

            onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
            onNodeWithText("主楼正文").assertExists()
            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无名氏").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
        }

    @Test
    fun tiebaSubscriptionRowKeepsItsNameAndTitle() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                SubscriptionTopicRow(
                    topic = tiebaTopic(),
                    capabilities = PreviewTiebaCapabilities,
                    onClick = null,
                )
            }
        }
        waitForIdle()

        onNodeWithText("贴吧标题").assertExists()
        onAllNodesWithText("吧友甲", substring = true).onFirst().assertExists()
        onAllNodesWithText("（无标题）").assertCountEquals(0)
    }

    @Test
    fun theSectionResolvesCapabilitiesFromTheLibraryBoundary() =
        runDesktopComposeUiTest(width = 960, height = 640) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    SubscriptionLibrarySection(
                        repository = FakeSubscriptionRepository(listOf(nmbTopic())),
                        onOpen = null,
                        capabilitiesOf = { nmbCapabilities },
                    )
                }
            }
            waitForIdle()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithTag("library-subscription-row-1001").fetchSemanticsNodes().isNotEmpty()
            }

            onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
            onNodeWithText("主楼正文").assertExists()
            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无名氏").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
        }
}

/** One subscription key and one fixed page; the section reads both through the interface. */
private class FakeSubscriptionRepository(
    private val topics: List<Topic>,
) : SubscriptionRepository {

    override suspend fun getActiveSubscriptionKey(): String = "key"

    override fun observeActiveSubscriptionKey(): Flow<String?> = flowOf("key")

    override fun getSubscriptionFeed(subscriptionKey: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.from(topics))

    override suspend fun toggleSubscription(
        subscriptionKey: String,
        subscriptionId: String,
        isSubscribed: Boolean,
    ): Result<String> = Result.success("")

    override fun isSubscribed(subscriptionKey: String, postId: String): Flow<Boolean> =
        flowOf(false)

    override suspend fun syncLocalSubscriptions(subscriptionKey: String) = Unit

    override suspend fun hasLocalSubscriptions(subscriptionKey: String): Boolean = false

    override fun getSubscriptionKeys(): Flow<List<String>> = flowOf(listOf("key"))

    override suspend fun addSubscriptionKey(key: String) = Unit

    override suspend fun setActiveSubscriptionKey(key: String) = Unit

    override fun generateRandomSubscriptionId(): String = "key"
}
