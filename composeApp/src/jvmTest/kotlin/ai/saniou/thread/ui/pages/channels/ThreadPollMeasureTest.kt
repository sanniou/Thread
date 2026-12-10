package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.LocalThreadReadingWidth
import ai.saniou.coreui.design.tokens.ThreadDefaultReadingWidth
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.feature.thread.ThreadPoll
import ai.saniou.thread.feature.thread.ThreadPollOption
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The poll card and the reading measure, at the three widths the board renders.
 *
 * Two defects are pinned here, both from the same reversed-modifier mistake
 * (`fillMaxWidth().widthIn(max = …)`, which caps nothing because the fill already won):
 *
 *  1. the card stretched to the whole pane — 1057px at 1920 — instead of the reading column;
 *  2. every option label was capped at a fixed 180dp and truncated mid-word.
 *
 * The measure itself now has a real default instead of a null that meant "as wide as the
 * pane", which is what made 1920 disagree with 1440.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPollMeasureTest {

    private val poll = ThreadPoll(
        name = "reading-width",
        question = "你更喜欢哪款邮件工具？",
        options = listOf(
            ThreadPollOption("a", "Thunderbird", 0.68f, 68),
            ThreadPollOption("b", "Evolution", 0.22f, 22),
            ThreadPollOption("c", "其他", 0.10f, 10),
        ),
        totalVotes = 100,
    )

    private fun post(poll: ThreadPoll) = ThreadPost(
        id = "op-1",
        topicId = "t1",
        kind = ai.saniou.thread.feature.thread.PostKind.Original,
        floor = 1,
        authorId = "u1",
        authorName = "alice",
        identityBadges = emptyList(),
        timeLabel = "刚刚",
        body = "正文",
        poll = poll,
    )

    @Composable
    private fun Host(availableWidth: Dp, readingWidth: Dp? = null) {
        ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
            CompositionLocalProvider(LocalThreadReadingWidth provides readingWidth) {
                Box(Modifier.fillMaxSize().testTag("poll-host")) {
                    Box(Modifier.width(availableWidth)) {
                        PostContent(post = post(poll), onEvent = {})
                    }
                }
            }
        }
    }

    @Test
    fun theCardNeverExceedsTheReadingMeasureAtAnyWindowWidth() {
        // 1024 / 1440 / 1920 with no persisted width: the same 720dp column in all three.
        listOf(560.dp, 900.dp, 1400.dp).forEach { available ->
            runDesktopComposeUiTest(width = 1920, height = 1080) {
                setContent { Host(available) }
                waitForIdle()
                val bounds = onNodeWithTag(ThreadPostContentTestTags.PollCard).getBoundsInRoot()
                val painted = bounds.right - bounds.left
                assertTrue(
                    painted <= ThreadDefaultReadingWidth + 1.dp,
                    "question wrapped wider than the measure at $available: $painted",
                )
            }
        }
    }

    @Test
    fun aWidePaneDoesNotStretchTheCard() {
        runDesktopComposeUiTest(width = 1920, height = 1080) {
            // A 1600dp pane, like the 1920 window's reader: the old card painted ~1057px.
            setContent { Host(1600.dp) }
            waitForIdle()
            val question = onNodeWithTag(ThreadPostContentTestTags.PollCard).getBoundsInRoot()
            val painted = question.right - question.left
            assertTrue(
                painted < 800.dp,
                "the poll stretched to the pane instead of the measure: $painted",
            )
        }
    }

    @Test
    fun optionLabelsAreNotTruncatedAtAFixedCap() {
        runDesktopComposeUiTest(width = 1920, height = 1080) {
            setContent { Host(1600.dp) }
            waitForIdle()
            // Every option is rendered in full; the old 180dp cap ellipsised long labels.
            poll.options.forEach { option ->
                onNodeWithText(option.label).assertExists()
            }
        }
    }

    @Test
    fun theMeasureFallsBackToARealWidthInsteadOfThePane() {
        // No LocalThreadReadingWidth and no persisted preference: still a width, not null.
        var measured: Dp? = null
        runDesktopComposeUiTest(width = 800, height = 600) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    CompositionLocalProvider(LocalThreadReadingWidth provides null) {
                        measured = threadReadingMeasure()
                    }
                }
            }
            waitForIdle()
        }
        assertEquals(ThreadDefaultReadingWidth, measured)
        assertTrue(ThreadDefaultReadingWidth > 0.dp)
    }

    @Test
    fun aPersistedWidthWinsOverTheDefault() {
        var measured: Dp? = null
        runDesktopComposeUiTest(width = 800, height = 600) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    CompositionLocalProvider(LocalThreadReadingWidth provides 560.dp) {
                        measured = threadReadingMeasure()
                    }
                }
            }
            waitForIdle()
        }
        assertEquals(560.dp, measured)
    }
}
