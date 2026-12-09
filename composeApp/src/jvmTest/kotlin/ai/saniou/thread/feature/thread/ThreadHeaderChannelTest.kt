package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The channel breadcrumb is an affordance only when the host can really open the channel.
 *
 * The reference's topic header names the board (`{name}吧`, category) on a line of its own; a
 * page that cannot route to that board must keep the plain text instead of drawing a control
 * whose only outcome is nothing.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadHeaderChannelTest {

    private val channelId = "dev"

    private fun stateWithChannel(channelId: String = this.channelId, channelName: String = "开发调优") =
        previewThreadState().let { base -> base.copy(header = base.header!!.copy(channelId = channelId, channelName = channelName)) }

    @Composable
    private fun HeaderHost(
        onOpenChannel: ((String) -> Unit)?,
        state: ThreadState = stateWithChannel(),
    ) {
        TestTheme(width = 1_280.dp, height = 800.dp) {
            ThreadReadingHeader(
                state = state,
                onEvent = {},
                onBack = null,
                onOpenParticipants = null,
                onOpenChannel = onOpenChannel,
            )
        }
    }

    @Test
    fun aWiredChannelOpensThatChannel() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent { HeaderHost(onOpenChannel = { opened += it }) }
        waitForIdle()

        onNodeWithTag(THREAD_HEADER_CHANNEL_TAG).assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(listOf(channelId), opened)
    }

    @Test
    fun aHostWithoutAChannelRouteKeepsPlainText() = runComposeUiTest {
        setContent { HeaderHost(onOpenChannel = null) }
        waitForIdle()

        onNodeWithText("开发调优").assertIsDisplayed()
        onNodeWithTag(THREAD_HEADER_CHANNEL_TAG).assertDoesNotExist()
    }

    @Test
    fun aPayloadWithoutAChannelIdDrawsNoControl() = runComposeUiTest {
        // A name with no id is a label the source printed, not a page the app can open.
        setContent {
            HeaderHost(
                onOpenChannel = {},
                state = stateWithChannel(channelId = ""),
            )
        }
        waitForIdle()

        onNodeWithText("开发调优").assertIsDisplayed()
        onNodeWithTag(THREAD_HEADER_CHANNEL_TAG).assertDoesNotExist()
    }

    @Test
    fun thePagePassesTheHeaderSourceAlongWithTheChannel() = runComposeUiTest {
        val opened = mutableListOf<Pair<String, String>>()
        val state = stateWithChannel()
        setContent {
            TestTheme(width = 900.dp, height = 900.dp) {
                Box(Modifier.fillMaxSize()) {
                    ThreadPage(
                        state = state,
                        onEvent = {},
                        onOpenChannel = { sourceId, channelId -> opened += sourceId to channelId },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag(THREAD_HEADER_CHANNEL_TAG).performClick()
        waitForIdle()

        assertEquals(listOf(state.header!!.sourceId to channelId), opened)
    }
}
