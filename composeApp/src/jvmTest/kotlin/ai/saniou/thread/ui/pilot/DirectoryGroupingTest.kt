package ai.saniou.thread.ui.pilot

import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test

/**
 * 版块目录 grouping: 我的关注 / 推荐 rows exist only when the catalog really reports follow
 * state, and the hero banner exists only when a channel carries artwork.
 */
@OptIn(ExperimentalTestApi::class)
class DirectoryGroupingTest {

    private val followed = threadTestChannel.copy(id = "c1", name = "综合版", isFollowed = true)
    private val notFollowed = ChannelItem(
        id = "c2",
        name = "技术交流",
        groupId = "g2",
        groupName = "技术",
        description = "开发 · 运维",
        topicCount = 64,
        postCount = 420,
        emoji = "🛠",
        isFollowed = false,
    )
    private val withBanner = notFollowed.copy(
        id = "c3",
        name = "摄影与旅行",
        bannerUrl = "https://h.test/banner.png",
        isFollowed = false,
    )

    @Test
    fun followRowsAppearOnlyWhenTheCatalogReportsFollowState() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        channels = listOf(followed, notFollowed),
                    ),
                )
            }
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.DirectoryScope).assertExists()
            onNodeWithText("我的关注").assertExists()
            onNodeWithText("推荐").assertExists()

            // 我的关注 is the same catalog narrowed to the boards really followed. Scoped to
            // the modal: the list column behind it also prints the board names.
            onNodeWithText("我的关注").performClick()
            waitForIdle()
            onNode(
                hasText("综合版") and hasAnyAncestor(hasTestTag(ThreadChannelsTestTags.Directory)),
            ).assertExists()
            onNode(
                hasText("技术交流") and hasAnyAncestor(hasTestTag(ThreadChannelsTestTags.Directory)),
            ).assertDoesNotExist()
        }

    @Test
    fun aCatalogWithoutFollowStateKeepsTheRawGroupsOnly() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        channels = listOf(notFollowed.copy(isFollowed = null)),
                    ),
                )
            }
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
            waitForIdle()

            // No `isFollowed` anywhere → no 关注 tab and no invented one.
            onNodeWithTag(ThreadChannelsTestTags.DirectoryScope).assertDoesNotExist()
            onNodeWithText("我的关注").assertDoesNotExist()
            // The connector's own groupName still groups the list.
            onNodeWithText("技术").assertExists()
        }

    @Test
    fun theBannerNeedsRealArtwork() = runDesktopComposeUiTest(width = 1024, height = 800) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(
                    channels = listOf(withBanner, notFollowed),
                ),
            )
        }
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.DirectoryBanner).assertExists()
    }

    @Test
    fun noArtworkMeansNoBanner() = runDesktopComposeUiTest(width = 1024, height = 800) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(
                    channels = listOf(notFollowed),
                ),
            )
        }
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.DirectoryBanner).assertDoesNotExist()
    }
}
