package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 版面 chip on the feed row: a board identity the source really delivered opens that board
 * through the host's route grammar; a row without one keeps the name as plain text.
 */
@OptIn(ExperimentalTestApi::class)
class FeedChannelChipV2Test {

    private val item = FeedItemV2(
        id = "tieba:0",
        sourceId = "tieba",
        sourceName = "贴吧",
        channelId = "42",
        channelName = "孙吧",
        title = "今天的帖子",
        excerpt = "一行摘要",
        authorName = "alice",
        timeLabel = "1 小时前",
    )

    private fun state(
        supportsChannelNavigation: Boolean = true,
        rows: List<FeedItemV2> = listOf(item),
    ) = FeedStateV2(
        sources = listOf(FeedSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba)),
        items = rows,
        supportsChannelNavigation = supportsChannelNavigation,
        phase = FeedLoadPhaseV2.Ready,
    )

    @Composable
    private fun Host(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
        V2TestTheme(width = 900.dp, height = 600.dp) {
            FeedRowV2(item = state.items.first(), state = state, onEvent = onEvent)
        }
    }

    @Test
    fun theChipOpensTheRowsBoard() = runComposeUiTest {
        val events = mutableListOf<FeedEventV2>()
        val state = state()
        setContent { Host(state) { events += it } }

        onNodeWithTag("feed-channel-tieba:0", useUnmergedTree = true).performClick()

        assertEquals(
            listOf<FeedEventV2>(FeedEventV2.OpenChannel("tieba", "42")),
            events.toList(),
        )
    }

    @Test
    fun theChipIsA44dpTargetAndDoesNotMoveTheRowsText() = runComposeUiTest {
        // One composition holds both rows: the row with a board identity and the same row
        // without one. Equal heights prove the 44dp target overflows the badge line instead
        // of reflowing the title/meta lines.
        val textOnly = item.copy(id = "tieba:1", channelId = "")
        val rows = state(rows = listOf(item, textOnly))
        setContent {
            V2TestTheme(width = 900.dp, height = 600.dp) {
                Column {
                    FeedRowV2(item = item, state = rows, onEvent = {})
                    FeedRowV2(item = textOnly, state = rows, onEvent = {})
                }
            }
        }

        val withChip = onNodeWithTag("feed-row-tieba:0").getBoundsInRoot()
        val withoutChip = onNodeWithTag("feed-row-tieba:1").getBoundsInRoot()
        val chip = onNodeWithTag("feed-channel-tieba:0", useUnmergedTree = true).getBoundsInRoot()
        val chipHeight = chip.bottom - chip.top
        val chipWidth = chip.right - chip.left

        assertEquals(withoutChip.bottom - withoutChip.top, withChip.bottom - withChip.top)
        assertTrue(chipHeight >= 44.dp, "chip target was $chipHeight")
        assertTrue(chipWidth >= 44.dp, "chip target was $chipWidth")
    }

    @Test
    fun aRowWithoutAChannelIdentityKeepsTheNameAsText() = runComposeUiTest {
        val textOnly = item.copy(channelId = "")
        setContent { Host(state(rows = listOf(textOnly))) {} }

        onNodeWithTag("feed-channel-tieba:0", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("feed-row-tieba:0").assertExists()
    }

    @Test
    fun aHostThatCannotRouteTheBoardRendersNoChip() = runComposeUiTest {
        // A preview or a standalone page has no route grammar: the chip would be a dead
        // control, so the row keeps the plain channel name instead.
        setContent { Host(state(supportsChannelNavigation = false)) {} }

        onNodeWithTag("feed-channel-tieba:0", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theReducerOnlyEmitsTheRouteForARealIdentityOnACapableHost() {
        val supported = FeedReducerV2.reduce(
            state(),
            FeedEventV2.OpenChannel("tieba", "42"),
        )
        assertEquals(
            listOf<FeedEffectV2>(FeedEffectV2.OpenChannel("tieba", "42")),
            supported.effects,
        )

        assertEquals(
            emptyList(),
            FeedReducerV2.reduce(
                state(supportsChannelNavigation = false),
                FeedEventV2.OpenChannel("tieba", "42"),
            ).effects,
        )
        assertEquals(
            emptyList(),
            FeedReducerV2.reduce(
                state(),
                FeedEventV2.OpenChannel("tieba", " "),
            ).effects,
        )
    }

    @Test
    fun theStoreReachesTheHostsChannelPort() = runTest {
        val dependencies = RecordingFeedDependencies()
        val store = FeedStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        assertTrue(store.state.value.supportsChannelNavigation)
        store.dispatch(FeedEventV2.OpenChannel("tieba", "42"))
        advanceUntilIdle()

        assertEquals(listOf("tieba" to "42"), dependencies.openedChannels)
    }

    private class RecordingFeedDependencies : FeedDependenciesV2 {
        val openedChannels = mutableListOf<Pair<String, String>>()

        override suspend fun sources(): List<FeedSourceV2> =
            listOf(FeedSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba))

        override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
            Result.success(FeedPageDataV2(items = emptyList()))

        override val supportsChannelNavigation: Boolean get() = true

        override fun openChannel(sourceId: String, channelId: String) {
            openedChannels += sourceId to channelId
        }
    }
}
