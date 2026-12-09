package ai.saniou.coreui.components.patterns

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The pull gesture's arithmetic is the only part of it that cannot be seen in a screenshot:
 * the arm distance, the ceiling, the “only downward counts” rule and the one-shot release.
 */
class ThreadFeedPullRefreshTest {

    private val threshold = 100f

    @Test
    fun aShortPullDoesNotArmAndReleasesNothing() {
        val controller = FeedPullRefreshController(threshold)

        val consumed = controller.drag(40f)

        assertEquals(40f, consumed)
        assertEquals(0.4f, controller.progress)
        assertFalse(controller.armed)
        assertFalse(controller.release())
        assertEquals(0f, controller.distance)
    }

    @Test
    fun theThresholdArmsTheGestureAndReleaseFiresOnce() {
        val controller = FeedPullRefreshController(threshold)
        controller.drag(60f)
        controller.drag(60f)

        assertTrue(controller.armed)
        assertTrue(controller.release())
        assertEquals(0f, controller.distance)
        // A second release without a new pull must not fire again.
        assertFalse(controller.release())
    }

    @Test
    fun upwardDistanceIsNotAPull() {
        val controller = FeedPullRefreshController(threshold)

        assertEquals(0f, controller.drag(-40f))
        assertEquals(0f, controller.distance)
    }

    @Test
    fun thePullIsCappedSoTheIndicatorCannotGrowForever() {
        val controller = FeedPullRefreshController(threshold)

        val consumed = controller.drag(10_000f)

        assertEquals(threshold * 1.6f, consumed)
        assertEquals(1f, controller.progress)
        assertTrue(controller.armed)
    }

    @Test
    fun aPositiveThresholdIsRequired() {
        val failure = runCatching { FeedPullRefreshController(0f) }

        assertTrue(failure.isFailure)
    }
}
