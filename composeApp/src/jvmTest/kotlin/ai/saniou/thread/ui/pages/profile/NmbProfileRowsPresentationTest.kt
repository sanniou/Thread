package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

/**
 * Profile list rows: an A岛 (NMB) topic/reply must not print the payload's 无名氏/无标题
 * sentinels, and shows the body for a title-less topic. Tieba keeps its real title and
 * floor reference.
 *
 * The rows read the source's own [SourceCapabilities] from the loader boundary, never a
 * source id or a literal sentinel check inside the composable.
 */
@OptIn(ExperimentalTestApi::class)
class NmbProfileRowsPresentationTest {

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

    private fun nmbReply(id: String = "12345", title: String? = "无标题") = Comment(
        id = id,
        topicId = "1001",
        author = Author(id = "hash-$id", name = "无名氏", sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = title,
        content = "回复 $id",
        isAdmin = false,
        floor = 0,
        sourceId = "nmb",
        postLabel = "No.$id",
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

    private fun tiebaReply() = Comment(
        id = "9001",
        topicId = "2002",
        author = Author(id = "uid-1", name = "吧友甲", sourceName = "tieba"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = "回复正文",
        isAdmin = false,
        floor = 12,
        sourceId = "tieba",
    )

    private fun profile() = UserProfile(
        id = "u-1",
        username = "reader",
        name = "资料主人",
    )

    private fun dependencies(
        topics: List<Topic> = emptyList(),
        replies: List<Comment> = emptyList(),
        capabilities: SourceCapabilities = nmbCapabilities,
    ) = ThreadProfileDependencies(
        profile = profile(),
        topics = topics,
        replies = replies,
        // No activity connector keeps 动态 absent, so 帖子 is the first tab.
        showsActivityTab = false,
        sourceName = "A岛",
        capabilities = capabilities,
    )

    @Test
    fun theLoaderCarriesTheSourcesCapabilitiesIntoTheProfileDependencies() = runTest {
        val loader = ThreadProfileLoader(
            accountRepository = EmptyAccounts,
            connectorRegistry = DefaultConnectorRegistry(sources = setOf(NmbProfileSource())),
        )

        val dependencies = loader.load(sourceId = "nmb")

        assertTrue(
            dependencies.capabilities.authorIdentityIsId,
            "the profile boundary must pass the source's own identity dialect to its rows",
        )
        assertFalse(dependencies.capabilities.supportsAuthorAvatars)
        assertTrue(dependencies.capabilities.usesPlaceholderSentinels)
    }

    @Test
    fun nmbProfileTopicsShowTheBodyInsteadOfATitlePlaceholder() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadProfilePage(dependencies = dependencies(topics = listOf(nmbTopic())))
                }
            }
            waitForIdle()

            onNodeWithText("主楼正文").assertExists()
            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
            onAllNodesWithText("无名氏").assertCountEquals(0)
        }

    @Test
    fun tiebaProfileTopicsKeepTheirRealTitle() = runDesktopComposeUiTest(width = 1000, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadProfilePage(
                    dependencies = dependencies(
                        topics = listOf(tiebaTopic()),
                        capabilities = PreviewTiebaCapabilities,
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithText("贴吧标题").assertExists()
        onAllNodesWithText("（无标题）").assertCountEquals(0)
    }

    @Test
    fun nmbProfileRepliesUseTheHonestReplyFallback() = runDesktopComposeUiTest(width = 1000, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadProfilePage(dependencies = dependencies(replies = listOf(nmbReply())))
            }
        }
        waitForIdle()
        onNodeWithText("回复").performClick()
        waitForIdle()

        onNodeWithText("（回复）").assertExists()
        onAllNodesWithText("无标题").assertCountEquals(0)
        onAllNodesWithText("无名氏").assertCountEquals(0)
    }

    @Test
    fun tiebaProfileRepliesKeepTheirFloorReference() = runDesktopComposeUiTest(width = 1000, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadProfilePage(
                    dependencies = dependencies(
                        replies = listOf(tiebaReply()),
                        capabilities = PreviewTiebaCapabilities,
                    ),
                )
            }
        }
        waitForIdle()
        onNodeWithText("回复").performClick()
        waitForIdle()

        onNodeWithText("回复 #12").assertExists()
        onAllNodesWithText("（回复）").assertCountEquals(0)
    }
}

/** The loader's boundary: no account yet, but the source's declarations still resolve. */
private object EmptyAccounts : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

/** A岛's declarations, with no network behaviour needed by the boundary test. */
private class NmbProfileSource : Source {
    override val id: String = "nmb"
    override val name: String = "A岛"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsPagination = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}
