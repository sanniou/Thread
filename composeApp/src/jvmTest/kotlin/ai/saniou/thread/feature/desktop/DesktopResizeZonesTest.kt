package ai.saniou.thread.feature.desktop

import ai.saniou.thread.ui.DesktopResizeTestTags
import ai.saniou.thread.ui.DesktopResizeZones
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The undecorated window has no native border, so the resize affordance *is* these
 * eight zones. A headless Compose scene can pin their existence, size and drag math;
 * the cursor itself is an AWT `Cursor` that a scene without a window cannot observe
 * (see [DesktopWindowResizeTest] and the E6 report for that untested surface).
 */
@OptIn(ExperimentalTestApi::class)
class DesktopResizeZonesTest {

    private class FakeTarget(private var current: DesktopWindowBounds) : DesktopResizeTarget {
        override fun bounds(): DesktopWindowBounds = current

        override fun setBounds(bounds: DesktopWindowBounds) {
            current = bounds
        }
    }

    private fun DesktopResizeEdge.zoneTag(): String = DesktopResizeTestTags.zone(this)

    @Test
    fun allEightZonesExistAndAreThinBandsOnTheWindowEdges() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val target = FakeTarget(DesktopWindowBounds(0, 0, 1280, 800))
            setContent {
                Box(modifier = Modifier.fillMaxSize()) {
                    DesktopResizeZones(
                        resizer = DesktopWindowResizer(target),
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(DesktopResizeTestTags.Layer).assertExists()
            DesktopResizeEdge.entries.forEach { edge ->
                onNodeWithTag(edge.zoneTag()).assertExists()
            }

            // Sides are 6dp bands, corners are 12dp squares: exactly ThreadLayout's values.
            onNodeWithTag(DesktopResizeEdge.East.zoneTag()).assertWidthIsEqualTo(6.dp)
            onNodeWithTag(DesktopResizeEdge.North.zoneTag()).assertHeightIsEqualTo(6.dp)
            onNodeWithTag(DesktopResizeEdge.SouthWest.zoneTag()).assertWidthIsEqualTo(12.dp)
            onNodeWithTag(DesktopResizeEdge.SouthEast.zoneTag()).assertHeightIsEqualTo(12.dp)

            val east = onNodeWithTag(DesktopResizeEdge.East.zoneTag()).getBoundsInRoot()
            assertEquals(1280f, east.right.value, 1f)
            val north = onNodeWithTag(DesktopResizeEdge.North.zoneTag()).getBoundsInRoot()
            assertEquals(0f, north.top.value, 1f)
        }

    @Test
    fun draggingTheEastZoneResizesTheTargetInsteadOfTheContent() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val target = FakeTarget(DesktopWindowBounds(0, 0, 1280, 800))
            setContent {
                Box(modifier = Modifier.fillMaxSize()) {
                    DesktopResizeZones(
                        resizer = DesktopWindowResizer(
                            target = target,
                            screens = { listOf(DesktopScreenArea(0, 0, 1920, 1080)) },
                        ),
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(DesktopResizeEdge.East.zoneTag()).performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(120f, 0f))
                moveBy(Offset(120f, 0f))
                release()
            }
            waitForIdle()

            assertEquals(0, target.bounds().x)
            assertTrue(target.bounds().width > 1280, "east drag must widen, got ${target.bounds().width}")
        }

    @Test
    fun draggingTheNorthWestCornerMovesBothTheLeftAndTopEdges() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val target = FakeTarget(DesktopWindowBounds(200, 100, 1000, 700))
            setContent {
                Box(modifier = Modifier.fillMaxSize()) {
                    DesktopResizeZones(
                        resizer = DesktopWindowResizer(
                            target = target,
                            screens = { listOf(DesktopScreenArea(0, 0, 1920, 1080)) },
                        ),
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(DesktopResizeEdge.NorthWest.zoneTag()).performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(-80f, -50f))
                moveBy(Offset(-80f, -50f))
                release()
            }
            waitForIdle()

            assertTrue(target.bounds().x < 200, "west drag must move the left edge, got ${target.bounds().x}")
            assertTrue(target.bounds().y < 100, "north drag must move the top edge, got ${target.bounds().y}")
            // The opposite (right/bottom) edge stays anchored.
            assertEquals(1200, target.bounds().right)
            assertEquals(800, target.bounds().bottom)
        }
}
