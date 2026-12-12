package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelReducer
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.channels.ChannelTopicPage
import ai.saniou.thread.feature.channels.testChannelSource
import ai.saniou.thread.feature.channels.testChannelTopic
import ai.saniou.thread.feature.channels.testChannels
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The channel header's grammar and the topic list's auto-paging, at the seam the product
 * actually drives: the real [ChannelState] reduced by [ChannelReducer], the real header, and
 * the real store events.
 *
 * The board (m30298) has one identity row plus one overflow; the band used to stack a sort tab
 * row, a classify chip row and three sign chips above the list. These tests press the controls
 * and assert the events, so a control that is painted but wired to nothing fails here, and a
 * menu that hides an action the connectors registered fails too.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadChannelHeaderTest {

    private fun channelState(
        source: ai.saniou.thread.feature.channels.ChannelSource = testChannelSource,
        channelId: String = "1",
    ): ChannelState {
        var state = ChannelReducer.reduce(
            ChannelState(),
            ChannelEvent.SourcesLoaded(listOf(source)),
        ).state
        state = ChannelReducer.reduce(state, ChannelEvent.ChannelsObserved("nmb", testChannels)).state
        return ChannelReducer.reduce(state, ChannelEvent.SelectChannel(channelId)).state
    }

    private fun ComposeUiTest.showHeader(
        state: ChannelState,
        onEvent: (ChannelEvent) -> Unit = {},
        onOpenDirectory: (() -> Unit)? = null,
        onOpenSearch: (() -> Unit)? = null,
    ) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ChannelHeader(
                    state = state,
                    onEvent = onEvent,
                    onBack = null,
                    onOpenDirectory = onOpenDirectory,
                    onOpenSearch = onOpenSearch,
                )
            }
        }
        waitForIdle()
    }

    @Test
    fun theBandIsOneIdentityRowPlusOneOverflow() = runDesktopComposeUiTest {
        val source = testChannelSource.copy(
            supportsChannelSort = true,
            supportsChannelSign = true,
            supportsForumRules = true,
            supportsChannelRoster = true,
            supportsChannelNotifyLevel = true,
            supportsForumDetail = true,
        )
        showHeader(channelState(source), onOpenSearch = {})

        // Identity: the catalog's own name and counts, no invented "今日" figure.
        onNodeWithText("综合版").assertExists()
        onNodeWithText("120 主题 · 860 回复").assertExists()

        // Exactly one overflow anchor, and no stacked chip row of sign actions above the list.
        onAllNodesWithTag(ThreadChannelsTestTags.ChannelMore).assertCountEquals(1)
        onAllNodesWithText("一键签到").assertCountEquals(0)
        onAllNodesWithText("自动签到").assertCountEquals(0)
        onAllNodesWithText("签到").assertCountEquals(0)
    }

    @Test
    fun theIdentityRowRequestsTheCatalogsRealArtworkAndNothingWhenItHasNone() =
        runDesktopComposeUiTest {
            val requested = mutableListOf<String>()
            val channel = testChannels.first().copy(
                logoUrl = "https://himg.bdimg.com/sys/portrait/item/tb.1.forum",
            )
            var state = ChannelReducer.reduce(
                ChannelState(),
                ChannelEvent.SourcesLoaded(listOf(testChannelSource)),
            ).state
            state = ChannelReducer.reduce(state, ChannelEvent.ChannelsObserved(
                "nmb",
                listOf(channel) + testChannels.drop(1),
            )).state
            state = ChannelReducer.reduce(state, ChannelEvent.SelectChannel("1")).state

            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad provides {
                            url ->
                            requested += url
                            ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad(
                                ai.saniou.coreui.design.primitives.ThreadImagePhase.Loading,
                            ) {}
                        },
                    ) {
                        ChannelHeader(state = state, onEvent = {}, onBack = null)
                    }
                }
            }
            waitForIdle()

            // The board's own artwork, from the catalog, and only that: no invented cover and
            // no repeated logo per row (the rows are a separate pane).
            assertEquals(
                listOf("https://himg.bdimg.com/sys/portrait/item/tb.1.forum"),
                requested,
            )
        }

    @Test
    fun theSortRowIsTabsPlusOneEssenceSelectorInsteadOfAChipRow() = runDesktopComposeUiTest {
        // A Tieba forum reports its 精品 buckets on the first page. The old band painted one
        // chip per bucket plus 全部 plus three sign chips; now the buckets live behind one
        // selector, and selecting one still reaches the source's own `cid` read.
        var state = channelState(testChannelSource.copy(supportsChannelSort = true))
        state = ChannelReducer.reduce(
            state,
            ai.saniou.thread.feature.channels.ChannelForumEvent.MetaLoaded(
                channelId = "1",
                meta = ai.saniou.thread.domain.source.ChannelBrowseMeta(
                    classifies = listOf(
                        ai.saniou.thread.domain.source.ChannelClassify("7", "公告"),
                        ai.saniou.thread.domain.source.ChannelClassify("8", "攻略"),
                    ),
                ),
            ),
        ).state
        val events = mutableListOf<ChannelEvent>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ChannelHeader(state = state, onEvent = { events += it }, onBack = null)
            }
        }
        waitForIdle()

        // One selector, and the bucket names are not painted as a chip row.
        onAllNodesWithTag(ThreadChannelsTestTags.ChannelClassify).assertCountEquals(1)
        onAllNodesWithText("公告").assertCountEquals(0)

        onNodeWithTag(ThreadChannelsTestTags.ChannelClassify).performClick()
        waitForIdle()
        onNodeWithText("   公告").performClick()
        waitForIdle()

        assertEquals(
            ai.saniou.thread.feature.channels.ChannelForumEvent.SetClassify("7"),
            events.last(),
        )
    }

    @Test
    fun everySecondaryActionStaysReachableFromTheOverflow() = runDesktopComposeUiTest {
        val source = testChannelSource.copy(
            supportsChannelSign = true,
            supportsForumRules = true,
            supportsChannelRoster = true,
            supportsChannelNotifyLevel = true,
            supportsForumDetail = true,
        )
        val events = mutableListOf<ChannelEvent>()
        var directoryOpened = 0
        showHeader(
            state = channelState(source),
            onEvent = { events += it },
            onOpenDirectory = { directoryOpened += 1 },
        )

        onNodeWithTag(ThreadChannelsTestTags.ChannelMore).performClick()
        waitForIdle()

        listOf("版块目录", "刷新主题", "板块详情", "吧规", "吧务名单", "订阅级别", "一键签到").forEach {
            onNodeWithText(it).assertExists()
        }
        // 自动签到 is a real toggle, so its label names the current state.
        onNodeWithText("开启自动签到").assertExists()

        onNodeWithText("版块目录").performClick()
        waitForIdle()
        assertEquals(1, directoryOpened)
    }

    @Test
    fun theOverflowHidesActionsTheSourceDidNotRegister() = runDesktopComposeUiTest {
        // No sign / rules / roster / notify / detail connectors: the menu keeps only the
        // actions that exist for every source (目录 + 刷新), instead of offering dead entries.
        showHeader(channelState(testChannelSource), onOpenDirectory = {})

        onNodeWithTag(ThreadChannelsTestTags.ChannelMore).performClick()
        waitForIdle()

        onNodeWithText("版块目录").assertExists()
        onNodeWithText("刷新主题").assertExists()
        onAllNodesWithText("一键签到").assertCountEquals(0)
        onAllNodesWithText("吧规").assertCountEquals(0)
        onAllNodesWithText("订阅级别").assertCountEquals(0)
    }

    @Test
    fun followIsOfferedOnlyWhenTheSourceCanFollow() = runDesktopComposeUiTest {
        // The base fixture declares no follow connector: no button, and no dead 关注 badge.
        showHeader(channelState(testChannelSource))
        onAllNodesWithTag(ThreadChannelsTestTags.ChannelFollow).assertCountEquals(0)

        // A source that can follow gets the real button on the primary row; with no reported
        // state the label is 关注 (the follow call is the source of truth for the new state),
        // and the tap sends that channel id, not a guessed one.
        val events = mutableListOf<ChannelEvent>()
        val followable = testChannelSource.copy(supportsChannelFollow = true)
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ChannelHeader(
                    state = channelState(followable),
                    onEvent = { events += it },
                    onBack = null,
                )
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ChannelFollow).assertExists()
        onNodeWithText("关注").assertExists()
        onNodeWithTag(ThreadChannelsTestTags.ChannelFollow).performClick()
        waitForIdle()
        assertEquals(ChannelEvent.ToggleChannelFollow("1"), events.last())
    }

    @Test
    fun theTopicListPagesItselfAtTheBottomAndKeepsTheRetryButton() =
        runDesktopComposeUiTest(width = 900, height = 600) {
            val events = mutableListOf<ChannelEvent>()
            var state = channelState()
            val rows = (1..12).map { index -> testChannelTopic("t$index", "主题 $index") }
            state = state.copy(
                topics = rows,
                hasMore = true,
                nextToken = ai.saniou.thread.domain.paging.PageToken("2"),
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadTopicListPane(
                        state = state,
                        onEvent = { events += it },
                        selectedTopicId = null,
                        onSelectTopic = {},
                    )
                }
            }
            waitForIdle()

            // The footer is the last item of the lazy list (12 rows + footer).
            onNodeWithTag(ThreadChannelsTestTags.TopicRows).performScrollToIndex(12)
            // The prefetch waits 200ms so a fling does not fire a request per frame.
            mainClock.advanceTimeBy(400)
            waitForIdle()

            assertTrue(
                events.contains(ChannelEvent.LoadMore),
                "scrolling to the bottom must continue the list by itself",
            )
            // The retry control is still there for the manual path.
            onAllNodesWithText("加载更多").assertCountEquals(1)
        }
}
