package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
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
 * Reading-tool chrome: the TOC panel, the live strip and the progress pill must show the
 * real numbers they are given, and a tap must reach the callback.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReadingToolsSmokeTest {

    @Composable
    private fun Host(content: @Composable () -> Unit) {
        TestTheme(width = 1280.dp, height = 900.dp) { content() }
    }

    @Test
    fun theTocPanelListsHeadingsAndSelectsOne() = runComposeUiTest {
        val selected = mutableListOf<String>()
        val headings = listOf(
            ThreadHeading(level = 2, text = "安装"),
            ThreadHeading(level = 3, text = "配置"),
            ThreadHeading(level = 2, text = "常见问题"),
        )
        setContent {
            Host {
                ThreadTocPanel(
                    headings = headings,
                    activeHeading = headings.first(),
                    onSelect = { selected += it.text },
                    onClose = {},
                )
            }
        }

        onNodeWithTag(TOC_PANEL_TAG).assertIsDisplayed()
        onNodeWithText("配置").performClick()

        assertEquals(listOf("配置"), selected)
    }

    @Test
    fun theLiveStripShowsTheRealNewReplyCount() = runComposeUiTest {
        var jumps = 0
        setContent {
            Host {
                ThreadLiveStrip(
                    live = ThreadLiveState(
                        supported = true,
                        newReplies = 3,
                        newestFloor = 42,
                    ),
                    typingLabel = "alice 正在输入…",
                    onJumpToNewest = { jumps += 1 },
                    onRefresh = {},
                    onDismissNotice = {},
                )
            }
        }

        onNodeWithTag(LIVE_NEW_REPLIES_TAG).assertIsDisplayed()
        onNodeWithText("3 条新回复 · 跳到最新").performClick()
        onNodeWithText("alice 正在输入…").assertIsDisplayed()

        assertEquals(1, jumps)
    }

    @Test
    fun theProgressPillNamesFloorAndPercentage() = runComposeUiTest {
        val state = ai.saniou.thread.feature.preview.previewThreadState().copy(serverWindows = false, totalItems = 29L)

        setContent {
            Host {
                ThreadProgressPill(
                    state = state,
                    currentFloor = 12,
                    onOpen = {},
                )
            }
        }

        onNodeWithTag(READ_PROGRESS_PILL_TAG).assertIsDisplayed()
        onNodeWithText("12/30 楼 · 40%").assertIsDisplayed()
    }

    @Test
    fun aNoIdentitySourceShowsPageProgressInsteadOfAReplyId() = runComposeUiTest {
        // NMB: `No.<id>` replies have no floor to divide. The pill used to print
        // `65471724/991 楼 · 100%`; it must page instead.
        val state = ai.saniou.thread.feature.preview.previewThreadState().copy(
            dialect = ai.saniou.thread.feature.dialect.threadDialect(
                ai.saniou.thread.feature.preview.PreviewTiebaCapabilities.copy(
                    hasPageJump = true,
                    hasJumpPage = false,
                    supportsTopicWindow = false,
                ),
            ),
            serverWindows = false,
            pageIndex = 3,
            totalPages = 52,
        )

        setContent {
            Host {
                ThreadProgressPill(state = state, currentFloor = 65471724, onOpen = {})
            }
        }

        onNodeWithText("第 3/52 页 · 5%").assertIsDisplayed()
    }

    @Test
    fun aSourceWithoutATotalShowsNoInventedPercentage() = runComposeUiTest {
        val state = ai.saniou.thread.feature.preview.previewThreadState().copy(serverWindows = false, totalItems = null)

        setContent {
            Host {
                ThreadProgressPill(
                    state = state,
                    currentFloor = 7,
                    onOpen = {},
                )
            }
        }

        onNodeWithText("第 7 楼").assertIsDisplayed()
    }
}
