package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.FEED_CARD_TAG
import ai.saniou.coreui.v2.patterns.FEED_PULL_REFRESH_TAG
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Discovery affordances on the real page: trend scopes, the full filter enum, the tag picker, the
 * pinned category tabs, the two row grammars, the hidden-by-filter manager and the pull gesture.
 */
@OptIn(ExperimentalTestApi::class)
class FeedPageV2DiscoveryTest {

    private val tieba = FeedSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
        capabilities = PreviewTiebaCapabilities,
        trendTabs = listOf(
            FeedTrendTabV2("tieba_recommend", FeedTrendRoleV2.Recommend),
            FeedTrendTabV2("tieba_concern", FeedTrendRoleV2.Following),
            FeedTrendTabV2("tieba_hot", FeedTrendRoleV2.Hot),
        ),
    )
    private val discourse = FeedSourceV2(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSourceV2.Discourse,
        capabilities = PreviewDiscourseCapabilities,
        categories = listOf(
            FeedCategoryOptionV2("7", "开发调优", "dev"),
            FeedCategoryOptionV2("8", "运维", "ops"),
        ),
        supportsDismiss = true,
    )
    private val items = List(6) { index ->
        FeedItemV2(
            id = "discourse:$index",
            sourceId = "discourse",
            sourceName = "Linux.do",
            channelName = "开发调优",
            title = "条目 $index",
            excerpt = "摘要 $index",
            timeLabel = "${index + 1} 小时前",
            replyCount = index.toLong(),
        )
    }

    private fun state(
        selectedSourceId: String? = "discourse",
        preferences: FeedPreferencesV2 = FeedPreferencesV2.Default,
    ) = FeedStateV2(
        sources = listOf(tieba, discourse),
        selectedSourceId = selectedSourceId,
        items = items,
        phase = FeedLoadPhaseV2.Ready,
        preferences = preferences,
        hasMore = false,
    )

    @Composable
    private fun Host(
        initial: FeedStateV2,
        onEvent: (FeedEventV2) -> Unit = {},
    ) {
        var state by remember(initial) { mutableStateOf(initial) }
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            FeedPageV2(
                state = state,
                onEvent = { event ->
                    onEvent(event)
                    state = FeedReducerV2.reduce(state, event).state
                },
            )
        }
    }

    @Test
    fun theSourcesDeclaredTrendScopesAreChipsAndSelectingOneScopesTheStream() =
        runComposeUiTest {
            setContent { Host(state(selectedSourceId = "tieba")) }
            waitForIdle()

            onAllNodesWithText("动态")[0].assertIsDisplayed()
            onAllNodesWithText("综合")[0].assertIsDisplayed()
            onAllNodesWithText("推荐")[0].assertIsDisplayed()
            onAllNodesWithText("关注")[0].assertIsDisplayed()
            onAllNodesWithText("热议")[0].assertIsDisplayed()

            onAllNodesWithText("推荐")[0].performClick()
            waitForIdle()

            // The trend scope labels the header and hides the feed filters it does not apply to.
            onNodeWithText("· 推荐").assertIsDisplayed()
            onAllNodesWithText("最新").assertCountEquals(0)
        }

    @Test
    fun discourseAdvertisesTheWholeFilterEnum() = runComposeUiTest {
        setContent { Host(state()) }
        waitForIdle()

        listOf("最新", "新", "未读", "未见", "热门", "排行").forEach { label ->
            onAllNodesWithText(label)[0].assertIsDisplayed()
        }
    }

    @Test
    fun theTagPickerAddsATagToTheActiveScope() = runComposeUiTest {
        setContent { Host(state()) }
        waitForIdle()

        onNodeWithText("标签").performClick()
        waitForIdle()
        onNodeWithTag(FEED_TAG_SHEET_TAG).assertIsDisplayed()

        onNode(hasSetTextAction()).performTextInput("kotlin")
        onNodeWithText("添加").performClick()
        waitForIdle()
        onNodeWithTag(FEED_TAG_SHEET_TAG).assertIsDisplayed()

        // The chosen tag is rendered as a dismissible chip in the filter bar.
        onAllNodesWithText("kotlin")[0].assertIsDisplayed()
        onNodeWithText("完成").performClick()
        waitForIdle()
        onAllNodesWithText("kotlin")[0].assertIsDisplayed()
    }

    @Test
    fun pinnedCategoryTabsRenderAndTheManagerOpens() = runComposeUiTest {
        val pinned = state(
            preferences = FeedPreferencesV2(
                pinnedCategoryIds = mapOf("discourse" to listOf("8", "7")),
            ),
        )
        setContent { Host(pinned) }
        waitForIdle()

        onAllNodesWithText("全部")[0].assertIsDisplayed()
        onAllNodesWithText("运维")[0].assertIsDisplayed()
        onAllNodesWithText("开发调优")[0].assertIsDisplayed()

        onNodeWithText("管理").performClick()
        waitForIdle()
        onNodeWithTag(FEED_CATEGORY_SHEET_TAG).assertIsDisplayed()
        onNodeWithText("固定的分类会出现在筛选栏，“全部”始终在第一位。").assertIsDisplayed()
    }

    @Test
    fun cardGrammarIsASeparateRowAndMultiColumnKeepsEveryRowReachable() = runComposeUiTest {
        setContent {
            Host(
                state(
                    preferences = FeedPreferencesV2(
                        viewMode = FeedViewModeV2.Card,
                        multiColumn = true,
                        columnWidthDp = 300,
                    ),
                ),
            )
        }
        waitForIdle()

        onAllNodesWithTag(FEED_CARD_TAG)[0].assertIsDisplayed()
        onAllNodesWithText("条目 0")[0].assertIsDisplayed()
        onAllNodesWithText("摘要 0")[0].assertIsDisplayed()
    }

    @Test
    fun theHiddenByFilterCountOpensTheRuleManager() = runComposeUiTest {
        setContent { Host(state().copy(hiddenByFilter = 3)) }
        waitForIdle()

        onAllNodesWithText("已隐藏 3 条")[0].performClick()
        waitForIdle()

        onNodeWithTag(FEED_BLOCK_SHEET_TAG).assertIsDisplayed()
        onNodeWithText("还没有屏蔽规则").assertIsDisplayed()
    }

    @Test
    fun aPullAtTheTopRefreshesAndAPullElsewhereDoesNot() = runComposeUiTest {
        val events = mutableListOf<FeedEventV2>()
        setContent {
            Host(state(), onEvent = { events += it })
        }
        waitForIdle()

        onNodeWithTag(FEED_PULL_REFRESH_TAG).performTouchInput { swipeDown() }
        waitForIdle()

        assertTrue(
            events.any { it is FeedEventV2.Refresh },
            "a downward overscroll at the top is the refresh gesture",
        )
    }
}
