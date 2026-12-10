package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.theme.ThreadSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The 订阅 toggle is wired to a repository, so its reducer must only write after a real read
 * and must roll back when the site refuses. These assertions are the store contract without
 * launching a coroutine.
 */
class ThreadSubscriptionReducerTest {

    private val header = ThreadHeader(
        topicId = "52946898",
        sourceId = "nmb",
        sourceName = "A岛",
        accent = ThreadSource.Nmbxd,
        title = "订阅测试",
    )

    @Test
    fun aToggleOnlyExistsAfterMembershipIsKnown() {
        val unknown = ThreadState(header = header, subscribed = null)

        assertNull(ThreadSubscriptionReducer.reduce(unknown, ThreadEvent.ToggleSubscription))
    }

    @Test
    fun anUnsubscribedTopicWritesTheSubscribeEffectAndFlipsOptimistically() {
        val state = ThreadState(header = header, subscribed = false)

        val reduction = ThreadSubscriptionReducer.reduce(state, ThreadEvent.ToggleSubscription)

        assertEquals(true, reduction?.state?.subscribed)
        assertEquals(
            ThreadEffect.SetSubscription("52946898", subscribed = true),
            reduction?.effects?.single(),
        )
    }

    @Test
    fun aSettledWriteKeepsTheServerAnswer() {
        val state = ThreadState(header = header, subscribed = true)

        val reduction = ThreadSubscriptionReducer.reduce(
            state,
            ThreadEvent.SubscriptionSettled(subscribed = false),
        )

        assertEquals(false, reduction?.state?.subscribed)
        assertTrue(reduction?.effects?.single() is ThreadEffect.Notify)
    }

    @Test
    fun aFailedWriteRollsBackAndSaysWhy() {
        val state = ThreadState(header = header, subscribed = true)

        val reduction = ThreadSubscriptionReducer.reduce(
            state,
            ThreadEvent.SubscriptionFailed("尚未设置订阅 ID"),
        )

        assertEquals(false, reduction?.state?.subscribed)
        assertEquals("尚未设置订阅 ID", reduction?.state?.bannerMessage)
    }

    @Test
    fun unrelatedEventsFallThroughToThePostReducer() {
        val state = ThreadState(header = header, subscribed = false)

        assertNull(ThreadSubscriptionReducer.reduce(state, ThreadEvent.DismissMenu))
    }
}
