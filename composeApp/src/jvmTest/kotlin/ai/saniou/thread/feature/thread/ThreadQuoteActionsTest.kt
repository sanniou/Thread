package ai.saniou.thread.feature.thread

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
class ThreadQuoteActionsTest {

    private val quote = PostQuote(
        postId = "op-1001",
        authorName = "alice",
        excerpt = "正文是阅读页的主角。",
        refLabel = "#1",
        floor = 1,
    )

    private fun floorPost(quote: PostQuote? = this.quote): ThreadPost = ThreadPost(
        id = "r2",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        timeLabel = "2 小时前",
        body = "我投 42em 一票。",
        quote = quote,
    )

    private fun state(
        quote: PostQuote? = this.quote,
        posts: List<ThreadPost> = listOf(floorPost(quote)),
    ) =
        threadState(posts = posts)

    private fun effectsFor(event: ThreadEvent, quote: PostQuote? = this.quote): List<ThreadEffect> =
        ThreadQuoteActionReducer.reduce(state(quote), event).effects

    @Test
    fun copiesTheExcerptTheServerDelivered() {
        val effects = effectsFor(CopyQuoteText("r2"))
        assertEquals(listOf("正文是阅读页的主角。"), effects.filterIsInstance<ThreadEffect.CopyText>().map { it.text })
        // No success notice in the reducer: the store reports the clipboard verdict, so a
        // failed copy cannot print 「已复制」.
        assertTrue(effects.filterIsInstance<ThreadEffect.Notify>().isEmpty())
    }

    @Test
    fun refusesToCopyAnEmptyExcerpt() {
        val effects = effectsFor(CopyQuoteText("r2"), quote.copy(excerpt = "   "))
        assertTrue(effects.filterIsInstance<ThreadEffect.CopyText>().isEmpty())
        assertTrue(effects.any { it is ThreadEffect.Notify && it.message == "这一楼没有可复制的引用内容" })
    }

    @Test
    fun copiesTheCarriedFloorAsAHashNumber() {
        val effects = effectsFor(CopyQuoteFloor("r2"), quote.copy(floor = 12))
        assertEquals(listOf("#12"), effects.filterIsInstance<ThreadEffect.CopyText>().map { it.text })
    }

    @Test
    fun refusesToCopyAFloorTheQuoteDoesNotCarry() {
        val effects = effectsFor(CopyQuoteFloor("r2"), quote.copy(floor = null, refLabel = null))
        assertTrue(
            effects.filterIsInstance<ThreadEffect.CopyText>().isEmpty(),
            "a quote without a floor must never fabricate one",
        )
        assertTrue(effects.any { it is ThreadEffect.Notify && it.message == "该引用没有楼层号" })
    }

    @Test
    fun opensOnlyARealUrl() {
        val real = effectsFor(OpenExternalUrl("https://example.test/t/1001#floor-2"))
        assertEquals(
            listOf("https://example.test/t/1001#floor-2"),
            real.filterIsInstance<ThreadEffect.OpenExternal>().map { it.url },
        )

        val blank = effectsFor(OpenExternalUrl("   "))
        assertTrue(blank.filterIsInstance<ThreadEffect.OpenExternal>().isEmpty())
        assertTrue(blank.any { it is ThreadEffect.Notify && it.message == "没有可打开的原帖链接" })
    }

    @Test
    fun aLoadedSamePageReferenceScrollsWithoutOpeningTheSheet() {
        val target = floorPost().copy(id = "r42", serverPostId = "42", postLabel = "No.42")
        val result = ThreadQuoteActionReducer.reduce(
            threadState(posts = listOf(target)),
            OpenReference(42),
        )

        assertFalse(result.state.reference.open, "a loaded row must not flash a loading sheet")
        assertEquals("r42", result.state.scrollRequest?.postId)
        assertTrue(result.effects.filterIsInstance<ThreadEffect.LoadReference>().isEmpty())
        assertEquals(
            listOf("r42"),
            result.effects.filterIsInstance<ThreadEffect.ScrollToPost>().map { it.postId },
        )
    }

    @Test
    fun noticesTravelThroughTheToastEffect() {
        val effects = effectsFor(ShowNotice("该楼层不在已加载范围内"))
        assertTrue(effects.any { it is ThreadEffect.Notify && it.message == "该楼层不在已加载范围内" })
    }
}
