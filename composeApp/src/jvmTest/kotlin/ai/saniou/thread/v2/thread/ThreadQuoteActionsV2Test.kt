package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The quote block's four actions.
 *
 * The excerpt and the floor number come from the payload, never from the row's position:
 * a quote without `floor` must not print `#2` just because it sits on floor 2.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadQuoteActionsV2Test {

    private val quote = PostQuoteV2(
        postId = "op-1001",
        authorName = "alice",
        excerpt = "正文是阅读页的主角。",
        refLabel = "#1",
        floor = 1,
    )

    private fun floorPost(quote: PostQuoteV2? = this.quote): ThreadPostV2 = ThreadPostV2(
        id = "r2",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        timeLabel = "2 小时前",
        body = "我投 42em 一票。",
        quote = quote,
    )

    private fun state(
        quote: PostQuoteV2? = this.quote,
        posts: List<ThreadPostV2> = listOf(floorPost(quote)),
    ) =
        threadState(posts = posts)

    private fun effectsFor(event: ThreadEventV2, quote: PostQuoteV2? = this.quote): List<ThreadEffectV2> =
        ThreadQuoteActionReducerV2.reduce(state(quote), event).effects

    @Test
    fun copiesTheExcerptTheServerDelivered() {
        val effects = effectsFor(CopyQuoteText("r2"))
        assertEquals(listOf("正文是阅读页的主角。"), effects.filterIsInstance<ThreadEffectV2.CopyText>().map { it.text })
        // No success notice in the reducer: the store reports the clipboard verdict, so a
        // failed copy cannot print 「已复制」.
        assertTrue(effects.filterIsInstance<ThreadEffectV2.Notify>().isEmpty())
    }

    @Test
    fun refusesToCopyAnEmptyExcerpt() {
        val effects = effectsFor(CopyQuoteText("r2"), quote.copy(excerpt = "   "))
        assertTrue(effects.filterIsInstance<ThreadEffectV2.CopyText>().isEmpty())
        assertTrue(effects.any { it is ThreadEffectV2.Notify && it.message == "这一楼没有可复制的引用内容" })
    }

    @Test
    fun copiesTheCarriedFloorAsAHashNumber() {
        val effects = effectsFor(CopyQuoteFloor("r2"), quote.copy(floor = 12))
        assertEquals(listOf("#12"), effects.filterIsInstance<ThreadEffectV2.CopyText>().map { it.text })
    }

    @Test
    fun refusesToCopyAFloorTheQuoteDoesNotCarry() {
        val effects = effectsFor(CopyQuoteFloor("r2"), quote.copy(floor = null))
        assertTrue(
            effects.filterIsInstance<ThreadEffectV2.CopyText>().isEmpty(),
            "a quote without a floor must never fabricate one",
        )
        assertTrue(effects.any { it is ThreadEffectV2.Notify && it.message == "该引用没有楼层号" })
    }

    @Test
    fun opensOnlyARealUrl() {
        val real = effectsFor(OpenExternalUrl("https://example.test/t/1001#floor-2"))
        assertEquals(
            listOf("https://example.test/t/1001#floor-2"),
            real.filterIsInstance<ThreadEffectV2.OpenExternal>().map { it.url },
        )

        val blank = effectsFor(OpenExternalUrl("   "))
        assertTrue(blank.filterIsInstance<ThreadEffectV2.OpenExternal>().isEmpty())
        assertTrue(blank.any { it is ThreadEffectV2.Notify && it.message == "没有可打开的原帖链接" })
    }

    @Test
    fun noticesTravelThroughTheToastEffect() {
        val effects = effectsFor(ShowNotice("该楼层不在已加载范围内"))
        assertTrue(effects.any { it is ThreadEffectV2.Notify && it.message == "该楼层不在已加载范围内" })
    }

    @Test
    fun theMenuOffersTheFourActionsAndDisablesTheFloorEntryWhenAbsent() = runComposeUiTest {
        val withoutFloor = quote.copy(floor = null)
        setContent {
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItemV2(
                    post = floorPost(withoutFloor),
                    state = state(withoutFloor),
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithTag(QUOTE_MENU_ANCHOR_TAG).performClick()
        waitForIdle()

        onNodeWithText("复制内容").assertExists()
        onNodeWithText("复制引用号（该引用未带楼层号）").assertIsNotEnabled()
        onNodeWithText("展开引用").assertExists()
        onNodeWithText("单独弹出").assertIsEnabled()
    }

    @Test
    fun theMenuPrintsTheRealFloorAndCopiesIt() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        setContent {
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItemV2(
                    post = floorPost(),
                    state = state(),
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(QUOTE_MENU_ANCHOR_TAG).performClick()
        waitForIdle()
        onNodeWithText("复制引用号 #1").performClick()
        waitForIdle()

        assertEquals(listOf<ThreadEventV2>(CopyQuoteFloor("r2")), events)
    }

    @Test
    fun anUnloadedQuotedFloorIsReportedInsteadOfOpened() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        // The reply quotes op-1001, but the window only holds the reply: nothing to open.
        val orphan = quote.copy(floor = null)
        setContent {
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItemV2(
                    post = floorPost(orphan),
                    state = state(orphan, posts = listOf(floorPost(orphan))),
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(QUOTE_MENU_ANCHOR_TAG).performClick()
        waitForIdle()
        onNodeWithText("单独弹出").performClick()
        waitForIdle()

        assertTrue(events.contains(ShowNotice("该楼层不在已加载范围内")), "events: $events")
        assertFalse(events.any { it is OpenExternalUrl })
    }
}
