package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.ui.app.ProfileSurface
import ai.saniou.thread.ui.pages.profile.ThreadProfileEditTestTags
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The E8b screenshot `design-profile-activity.png`: two panels from the real profile surface.
 *
 * 1. The 动态 tab over the real `/user_actions.json` rows the connector answered.
 * 2. The 编辑资料 sheet opened from the header of a source that declares
 *    `supportsProfileEdit`, with its real fields and save action.
 *
 * Both panels mount `ProfileSurface` on a production `DefaultConnectorRegistry`; only the
 * connectors are fakes, so the tabs and the button are gated exactly as in production.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileActivityScreenshotTest {

    @Test
    fun activityTabAndEditSheet() {
        val (activity, canvas) = shootActivity()
        val sheet = shootEditSheet()
        // Stitched on the theme canvas, not on raw ARGB: the two raw panels left 24% of the
        // board see-through, and the sheet's own width is narrower than the page's.
        val combined = stitchPanels(activity, sheet, gutterColor = canvas)
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(combined, "png", File(directory, "design-profile-activity.png"))
        assertTrue(combined.height > activity.height, "both panels must be stitched")
        combined.assertNoDefectBands("design-profile-activity.png")
    }

    private fun shootActivity(): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var canvas = 0
        runDesktopComposeUiTest(width = 1180, height = 760) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e8b-activity-root"),
                    ) {
                        canvas = ThreadTheme.colors.canvas.toArgb()
                        ProfileSurface(loader = loader(), sourceId = "tieba", onClose = {})
                    }
                }
            }
            waitForIdle()
            onNodeWithText("动态").performClick()
            waitForIdle()
            onNodeWithText("Pi Coding Agent 的邮件工具推荐").assertExists()
            image = onNodeWithTag("e8b-activity-root").captureToImage().toAwtImage()
        }
        return image to canvas
    }

    private fun shootEditSheet(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1180, height = 760) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e8b-edit-root"),
                    ) {
                        ProfileSurface(loader = loader(), sourceId = "tieba", onClose = {})
                    }
                }
            }
            waitForIdle()
            onNodeWithText("编辑资料").performClick()
            waitForIdle()
            onNodeWithTag(ThreadProfileEditTestTags.Sheet).assertExists()
            image = onNodeWithTag("e8b-edit-root").captureToImage().toAwtImage()
        }
        return image
    }

    private fun loader() = ThreadProfileLoader(
        ParityProfileAccounts,
        DefaultConnectorRegistry(
            sources = setOf(ParityProfileSource()),
            userProfileConnectors = setOf(ParityProfileConnector()),
            userRelationConnectors = setOf(ParityRelationConnector()),
        ),
    )
}

private val e8bNow = Instant.fromEpochMilliseconds(1_700_000_000_000)

private fun e8bAction(id: String, title: String, excerpt: String, label: String) = UserActionItem(
    kind = "opaque",
    topicId = id,
    postNumber = 3,
    title = title,
    excerpt = excerpt,
    username = "jichang.yu",
    createdAt = e8bNow,
    actionLabel = label,
)

private class ParityProfileSource : Source {
    override val id: String = "tieba"
    override val name: String = "Tieba"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsUserFollow = true,
        supportsProfileEdit = true,
        supportsUserContent = true,
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class ParityProfileConnector : UserProfileConnector {
    override val sourceId: String = "tieba"

    override suspend fun getProfile(username: String): Result<UserProfile> = Result.success(
        UserProfile(
            id = "778899",
            username = username,
            name = "jichang.yu",
            bio = "写代码，也写点东西。",
            topicCount = 120,
            postCount = 342,
            likesReceived = 1200,
            followerCount = 86,
        ),
    )

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        getProfile(username)

    override suspend fun getSummary(username: String): Result<UserSummary> =
        Result.success(UserSummary())

    override suspend fun getActions(username: String, filter: String?, offset: Int) =
        Result.success(
            listOf(
                e8bAction(
                    "t1",
                    "Pi Coding Agent 的邮件工具推荐",
                    "最近在用 Pi Coding Agent 处理邮件，想请教社区里有没有推荐的邮件工具？",
                    "点赞",
                ),
                e8bAction(
                    "t2",
                    "Linux 体验分享",
                    "Arch 用了一年，记录一下换回发行版的原因。",
                    "回复",
                ),
                e8bAction(
                    "t3",
                    "摄影与旅行",
                    "用镜头记录生活，这一年走过的地方。",
                    "点赞",
                ),
            ),
        )

    override suspend fun getCreatedTopics(username: String, page: Int): Result<PagedResult<Topic>> =
        Result.success(PagedResult(emptyList()))
}

private class ParityRelationConnector : UserRelationConnector {
    override val sourceId: String = "tieba"

    override suspend fun getProfile(userId: String): Result<UserRelationProfile> =
        Result.success(UserRelationProfile(userId = userId, name = "jichang.yu"))

    override suspend fun follow(userId: String): Result<String> = Result.success("已关注")
    override suspend fun unfollow(userId: String): Result<String> = Result.success("已取消关注")
    override suspend fun updateProfile(request: ProfileEditRequest): Result<String> =
        Result.success("资料已更新")
}

private object ParityProfileAccounts : AccountRepository {
    private val account = Account(
        id = "tieba-778899",
        sourceId = "tieba",
        alias = "jichang.yu",
        value = "jichang.yu",
        uid = "778899",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = e8bNow,
        createdAt = e8bNow,
    )

    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(listOf(account))
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(listOf(account))
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(account)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
