package ai.saniou.thread.v2.channels

import ai.saniou.thread.v2.ChannelScreenV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * The forum-family controls are driven by connector presence, not by source id: the same page
 * shows the sort chip only for a source that registered the browse connector, and the overflow
 * lists only the connectors that exist.
 */
@OptIn(ExperimentalTestApi::class)
class ChannelForumAffordanceV2Test {

    @Test
    fun onlyRegisteredForumConnectorsRenderTheirEntryPoints() = runComposeUiTest {
        setContent {
            val dependencies = remember {
                FakeChannelDependencies(
                    source = testChannelSource.copy(supportsChannelSort = true),
                )
            }
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreenV2(dependencies = dependencies, sourceId = "nmb")
            }
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(CHANNEL_SORT_CHIP_TAG).assertExists()
        onNodeWithTag(CHANNEL_SIGN_CHIP_TAG).assertDoesNotExist()

        onNodeWithTag(CHANNEL_FORUM_MORE_TAG).performClick()
        waitForIdle()
        // No rules connector on this fixture: the row must not exist at all.
        onNodeWithText("版规").assertDoesNotExist()
        onNodeWithText("吧务名单").assertDoesNotExist()
        // Pin is a local preference and is offered without any server connector.
        onNodeWithText("置顶板块").assertExists()
    }

    @Test
    fun theOverflowListsEveryRegisteredForumConnector() = runComposeUiTest {
        setContent {
            val dependencies = remember {
                FakeChannelDependencies(
                    source = testChannelSource.copy(
                        supportsForumRules = true,
                        supportsChannelSign = true,
                        supportsChannelRoster = true,
                        supportsChannelNotifyLevel = true,
                    ),
                )
            }
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreenV2(dependencies = dependencies, sourceId = "nmb")
            }
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(CHANNEL_SIGN_CHIP_TAG).assertExists()

        onNodeWithTag(CHANNEL_FORUM_MORE_TAG).performClick()
        waitForIdle()
        onNodeWithText("版规").assertExists()
        onNodeWithText("吧务名单").assertExists()
        onNodeWithText("订阅级别").assertExists()
        onNodeWithText("一键签到").assertExists()
    }
}
