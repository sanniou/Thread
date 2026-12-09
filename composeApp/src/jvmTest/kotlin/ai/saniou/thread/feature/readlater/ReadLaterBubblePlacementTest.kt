package ai.saniou.thread.feature.readlater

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
class ReadLaterBubblePlacementTest {

    private val bounds = ReadLaterBubbleBounds(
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
        val placement = clampReadLaterBubbleDrag(
            xTravel = -5000f,
            yTravel = -5000f,
            bounds = bounds,
        )
        assertEquals(-1128f, placement.xTravel)
        assertEquals(-724f, placement.yTravel)

        val pulledBack = clampReadLaterBubbleDrag(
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
        assertEquals(0f, settleReadLaterBubbleDrag(-100f, -60f, bounds).xTravel)
        // Bubble centre past the middle: snap to the left edge, keep the vertical offset.
        val left = settleReadLaterBubbleDrag(-700f, -60f, bounds)
        assertEquals(-1128f, left.xTravel)
        assertEquals(-60f, left.yTravel)
        assertTrue(left.isAtLeftEdge)
    }

    @Test
    fun theDesktopFileStoreSurvivesANewStoreInstance() {
        val file = File.createTempFile("read-later-bubble", ".txt").apply { deleteOnExit() }
        val placement = ReadLaterBubblePlacement(xTravel = -1128f, yTravel = -120f)
        FileReadLaterBubblePlacementStore(file).write(placement)

        assertEquals(placement, FileReadLaterBubblePlacementStore(file).read())
    }

    @Test
    fun aMissingOrCorruptFileReadsTheDefaultInsteadOfFailing() {
        val missing = File.createTempFile("read-later-bubble", ".txt").apply { deleteOnExit() }
        assertTrue(missing.delete())
        assertEquals(
            ReadLaterBubblePlacement.Default,
            FileReadLaterBubblePlacementStore(missing).read(),
        )

        val corrupt = File.createTempFile("read-later-bubble", ".txt").apply { deleteOnExit() }
        corrupt.writeText("not-a-placement")
        assertEquals(
            ReadLaterBubblePlacement.Default,
            FileReadLaterBubblePlacementStore(corrupt).read(),
        )
    }
}
