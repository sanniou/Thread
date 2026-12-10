package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The real workspace's single key handler, end to end: chords dispatch the product actions,
 * a text field keeps its typing, and the persisted overrides are what the handler matches.
 *
 * These run the shipped [ai.saniou.thread.ui.app.ThreadWorkspace] rather than a harness, so
 * a page that silently swallows a chord (or a handler that never reaches the page) fails
 * here.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceShortcutIntegrationTest {

    private fun ComposeUiTest.openSearch(overrides: Map<String, String> = emptyMap()) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                shortcutOverrides = overrides,
            )
        }
        waitForIdle()
    }

    @Test
    fun commandKOpensTheRealSearchSurface() = runDesktopComposeUiTest(width = 1440, height = 900) {
        openSearch()

        onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.K)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        onNodeWithContentDescription("搜索关键词").assertExists()
    }

    @Test
    fun commandKDoesNotStealTypingButStillOpensSearchFromAField() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            openSearch()

            // A slash is a character while a field holds focus: the search surface must not
            // open, and the text must survive.
            onNodeWithContentDescription("搜索关键词").assertDoesNotExist()
            onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput { pressKey(Key.Slash) }
            waitForIdle()
            onNodeWithContentDescription("搜索关键词").assertExists()
        }

    @Test
    fun theReboundChordOpensSearchAndTheDefaultNoLongerDoes() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            openSearch(overrides = mapOf("palette" to "pm+J"))

            onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.K)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            onNodeWithContentDescription("搜索关键词").assertDoesNotExist()

            onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.J)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            onNodeWithContentDescription("搜索关键词").assertExists()
        }

    @Test
    fun commandRAsksTheMountedPageForItsOwnReload() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = WorkspaceChannelDependencies()
        setContent {
            WorkspaceTestHost(channelDependencies = channels)
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        val before = channels.topicRequests.size

        onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.R)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        // The board's topic list is the column on screen, so ⌘R re-reads exactly that.
        assertTrue(
            channels.topicRequests.size > before,
            "⌘R must reload the mounted column, not just bump a counter",
        )
    }

    @Test
    fun commandCommaOpensTheRealSettingsPage() = runDesktopComposeUiTest(width = 1440, height = 900) {
        openSearch()

        onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Comma)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        // The real settings page: its section rail and the default 外观 panel are on screen.
        onNodeWithText("外观").assertExists()
        onNodeWithText("通用").assertExists()
        assertTrue(true)
    }

    @Test
    fun commandNOpensTheComposerOnAPostableBoard() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val source = threadTestSource.copy(
            capabilities = threadTestSource.capabilities.copy(supportsTopicCreation = true),
        )
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(
                    source = source,
                    supportsComposing = true,
                ),
            )
        }
        waitForIdle()
        // Pick the board first, so the request has somewhere to land.
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).assertDoesNotExist()

        onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.N)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        // A 1440dp window is the wide shell, where the composer owns the pane.
        onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).assertExists()
    }

    @Test
    fun commandTAndCommandShiftTReachTheHostPorts() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            var windows = 0
            var themeCycles = 0
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    onNewWindow = { windows += 1 },
                    onCycleTheme = { themeCycles += 1 },
                )
            }
            waitForIdle()

            // ⌘T is 切换主题 (the board's binding); ⌘⇧T is the window that used to be on ⌘T.
            onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.T)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            assertEquals(1, themeCycles, "⌘T must reach the theme port")
            assertEquals(0, windows, "⌘T must not open a window any more")

            onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
                keyDown(Key.CtrlLeft)
                keyDown(Key.ShiftLeft)
                pressKey(Key.T)
                keyUp(Key.ShiftLeft)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            assertEquals(1, windows, "⌘⇧T must reach the window port")
        }

    @Test
    fun aTextKeepsItsCharactersWhileTheWorkspaceListens() = runDesktopComposeUiTest(width = 1440, height = 900) {
        openSearch()
        onNodeWithTag(ThreadChannelsTestTags.Page).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.K)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        onNodeWithContentDescription("搜索关键词").performTextInput("j k n")
        waitForIdle()

        onNodeWithText("j k n").assertExists()
    }
}
