package ai.saniou.thread.v2.readlater

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The bubble's placement math and its durable store, without a composition.
 *
 * A floating entry that the reader dragged must come back where they left it after a
 * restart, and it must never end up half outside the window. Both properties are cheap
 * to prove here and expensive to prove through the UI, so they are proven here first.
 */
class ReadLaterBubblePlacementV2Test {

    private val bounds = ReadLaterBubbleBoundsV2(
        windowWidth = 1280f,
        windowHeight = 800f,
        bubbleWidth = 120f,
        bubbleHeight = 40f,
        margin = 16f,
        bottomMargin = 20f,
    )

    @Test
    fun theLeftEdgeTargetPutsTheBubbleAtTheMargin() {
        // Right edge 1280, margin 16, bubble 120 wide: farthest left travel leaves the
        // bubble's left edge exactly on the margin.
        assertEquals(-1128f, bounds.leftTravelLimit)
        assertEquals(-724f, bounds.topTravelLimit)
    }

    @Test
    fun aDragBeyondTheWindowIsClampedToTheWindow() {
        val placement = clampReadLaterBubbleDragV2(
            xTravel = -5000f,
            yTravel = -5000f,
            bounds = bounds,
        )
        assertEquals(-1128f, placement.xTravel)
        assertEquals(-724f, placement.yTravel)

        val pulledBack = clampReadLaterBubbleDragV2(
            xTravel = 400f,
            yTravel = 400f,
            bounds = bounds,
        )
        assertEquals(0f, pulledBack.xTravel)
        assertEquals(0f, pulledBack.yTravel)
    }

    @Test
    fun aReleasedDragSnapsToTheNearerEdge() {
        // Bubble centre in the right half: back to the right edge.
        assertEquals(0f, settleReadLaterBubbleDragV2(-100f, -60f, bounds).xTravel)
        // Bubble centre past the middle: snap to the left edge, keep the vertical offset.
        val left = settleReadLaterBubbleDragV2(-700f, -60f, bounds)
        assertEquals(-1128f, left.xTravel)
        assertEquals(-60f, left.yTravel)
        assertTrue(left.isAtLeftEdge)
    }

    @Test
    fun theDesktopFileStoreSurvivesANewStoreInstance() {
        val file = File.createTempFile("read-later-bubble", ".txt").apply { deleteOnExit() }
        val placement = ReadLaterBubblePlacementV2(xTravel = -1128f, yTravel = -120f)
        FileReadLaterBubblePlacementStoreV2(file).write(placement)

        assertEquals(placement, FileReadLaterBubblePlacementStoreV2(file).read())
    }

    @Test
    fun aMissingOrCorruptFileReadsTheDefaultInsteadOfFailing() {
        val missing = File.createTempFile("read-later-bubble", ".txt").apply { deleteOnExit() }
        assertTrue(missing.delete())
        assertEquals(
            ReadLaterBubblePlacementV2.Default,
            FileReadLaterBubblePlacementStoreV2(missing).read(),
        )

        val corrupt = File.createTempFile("read-later-bubble", ".txt").apply { deleteOnExit() }
        corrupt.writeText("not-a-placement")
        assertEquals(
            ReadLaterBubblePlacementV2.Default,
            FileReadLaterBubblePlacementStoreV2(corrupt).read(),
        )
    }
}
