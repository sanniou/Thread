package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.compose.ThreadComposeTestTags
import ai.saniou.coreui.design.primitives.ThreadToastTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 发布成功 is a workspace toast, not a login-page one: a successful publish closes the
 * composer, re-reads the board, and toasts the real topic id so 「查看帖子 →」 can open it.
 *
 * A failure is the opposite: the card stays open and the server's own sentence is printed
 * inline — no toast, no invented success.
 */
@OptIn(ExperimentalTestApi::class)
class PublishToastTest {

    private val composingSource = threadTestSource.copy(
        capabilities = threadTestSource.capabilities.copy(supportsTopicCreation = true),
    )

    /** The editable node inside a tagged field wrapper (the wrapper itself owns no input). */
    private fun ComposeUiTest.typeInto(tag: String, text: String) {
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(tag))).performTextInput(text)
        waitForIdle()
    }

    private fun ComposeUiTest.publish(text: String) {
        onAllNodesWithTag(ThreadChannelsTestTags.ComposeAction).onFirst().performClick()
        waitForIdle()
        typeInto(ThreadComposeTestTags.Title, text)
        typeInto(ThreadComposeTestTags.Body, "正文 $text")
        onNodeWithTag(ThreadComposeTestTags.Publish).performClick()
        waitForIdle()
    }

    @Test
    fun aSuccessfulPublishToastsTheRealTopicAndClosesTheCard() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            val dependencies = WorkspaceChannelDependencies(
                source = composingSource,
                supportsComposing = true,
            )
            setContent { WorkspaceTestHost(channelDependencies = dependencies) }
            waitForIdle()

            onNodeWithText("综合版").performClick()
            waitForIdle()
            publish("发布成功的主题")

            onNodeWithText("发布成功").assertExists()
            onNodeWithText("查看帖子 →").assertExists()
            // The card is gone: the topic exists on the server, so editing it again would
            // only publish a second copy.
            onNodeWithTag(ThreadChannelsTestTags.ComposeCard).assertDoesNotExist()
            // The toast names the id the port really returned.
            check(dependencies.published.single().topicId == "new-topic")
        }

    /**
     * The toast is a workspace layer anchored to the bottom of the same root box the shell
     * fills. On the 1024×800 desktop window that means the lower half of the window, never
     * the titlebar strip — the E7 defect was a TopStart toast painting over the brand row.
     */
    @Test
    fun theToastSitsNearTheBottomAndNeverOverlapsTheTitleBar() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        source = composingSource,
                        supportsComposing = true,
                    ),
                    initialDestination = ThreadDestination.Channels,
                )
            }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()
            publish("要落在底部的主题")

            val shell = onNodeWithTag(ThreadShellTestTags.Shell).getBoundsInRoot()
            val titleBar = onNodeWithTag(ThreadShellTestTags.TitleBar).getBoundsInRoot()
            val toast = onNodeWithTag(ThreadToastTestTags.Card).getBoundsInRoot()
            val shellHeight = shell.bottom.value - shell.top.value

            assertTrue(
                toast.top.value > titleBar.bottom.value,
                "toast must not overlap the titlebar (toast=${toast.top}, titlebar bottom=${titleBar.bottom})",
            )
            assertTrue(
                toast.top.value - shell.top.value > shellHeight / 2f,
                "toast must sit in the lower half of the window (top=${toast.top}, shell=${shell.top}..${shell.bottom})",
            )
            // BottomStart on a desktop shell: near the left edge, not centred.
            assertTrue(
                toast.left.value - shell.left.value < (shell.right.value - shell.left.value) / 3f,
                "desktop toast must be anchored BottomStart (left=${toast.left})",
            )
        }

    /**
     * A compact window has the bottom navigation under the content: the toast is centred
     * and lifted clear of that 68dp bar, still well below the titlebar.
     */
    @Test
    fun aCompactWindowCentresTheToastAboveTheBottomBar() =
        runDesktopComposeUiTest(width = 600, height = 800) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        source = composingSource,
                        supportsComposing = true,
                    ),
                    initialDestination = ThreadDestination.Channels,
                )
            }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()
            publish("窄窗口里的主题")

            val shell = onNodeWithTag(ThreadShellTestTags.Shell).getBoundsInRoot()
            val titleBar = onNodeWithTag(ThreadShellTestTags.TitleBar).getBoundsInRoot()
            val bottomBar = onNodeWithTag(ThreadShellTestTags.BottomBar).getBoundsInRoot()
            val toast = onNodeWithTag(ThreadToastTestTags.Card).getBoundsInRoot()

            assertTrue(
                toast.top.value > titleBar.bottom.value,
                "compact toast must not overlap the titlebar",
            )
            assertTrue(
                toast.bottom.value <= bottomBar.top.value,
                "compact toast must sit above the bottom bar (toast=${toast.bottom}, bar=${bottomBar.top})",
            )
            // Centred: the toast's midpoint stays within a few dp of the window's midpoint.
            val toastMid = (toast.left.value + toast.right.value) / 2f
            val shellMid = (shell.left.value + shell.right.value) / 2f
            assertTrue(
                kotlin.math.abs(toastMid - shellMid) < 8f,
                "compact toast must be centred (toast mid=$toastMid, shell mid=$shellMid)",
            )
        }

    @Test
    fun aFailedPublishKeepsTheCardOpenWithTheRealError() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            val dependencies = WorkspaceChannelDependencies(
                source = composingSource,
                supportsComposing = true,
                publishOutcome = Result.failure(IllegalStateException("服务器拒绝了这次发布")),
            )
            setContent { WorkspaceTestHost(channelDependencies = dependencies) }
            waitForIdle()

            onNodeWithText("综合版").performClick()
            waitForIdle()
            publish("会被拒绝的主题")

            onNodeWithTag(ThreadComposeTestTags.SubmitError).assertExists()
            onNodeWithText("服务器拒绝了这次发布").assertExists()
            onNodeWithTag(ThreadChannelsTestTags.ComposeCard).assertExists()
            onNodeWithText("发布成功").assertDoesNotExist()
        }

    @Test
    fun aWideWindowGetsTheFullPaneComposerAndMediumKeepsTheCard() =
        runDesktopComposeUiTest(width = 1600, height = 900) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        source = composingSource,
                        supportsComposing = true,
                    ),
                )
            }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()
            onAllNodesWithTag(ThreadChannelsTestTags.ComposeAction).onFirst().performClick()
            waitForIdle()

            // Wide shell: the composer owns the pane, and no 560dp card is drawn.
            onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.ComposeCard).assertDoesNotExist()
        }

    @Test
    fun aMediumWindowKeepsTheFloatingCard() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        source = composingSource,
                        supportsComposing = true,
                    ),
                )
            }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()
            onAllNodesWithTag(ThreadChannelsTestTags.ComposeAction).onFirst().performClick()
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.ComposeCard).assertWidthIsEqualTo(560.dp)
            onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).assertDoesNotExist()
        }

    @Test
    fun theToastActionOpensThePublishedTopic() =
        runDesktopComposeUiTest(width = 1024, height = 800) {
            val thread = WorkspaceThreadDependencies()
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        source = composingSource,
                        supportsComposing = true,
                    ),
                    threadDependencies = thread,
                    initialDestination = ThreadDestination.Channels,
                )
            }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()
            publish("要打开的主题")

            onNodeWithText("查看帖子 →").performClick()
            waitForIdle()
            // The action routes the real id through the same pending-open path every list
            // uses, so the reader asks for exactly the topic the server created.
            check(thread.requests.any { it.topicId == "new-topic" }) {
                "查看帖子 → must open the published topic, requests=${thread.requests}"
            }
        }
}
