package ai.saniou.thread.ui

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.thread.feature.desktop.DesktopResizeEdge
import ai.saniou.thread.feature.desktop.DesktopWindowResizer
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import java.awt.Cursor

/** Hit-zone tags so a headless test can assert the eight regions exist. */
object DesktopResizeTestTags {
    fun zone(edge: DesktopResizeEdge): String = "thread-window-resize-${edge.name.lowercase()}"
    const val Layer: String = "thread-window-resize-layer"
}

/**
 * Eight invisible grab strips over the undecorated window content.
 *
 * The window has no native border to drag, so the outermost 6dp of every side (12dp
 * at the corners, where two strips meet) reports a `RESIZE_*` cursor and drives the
 * frame bounds through [resizer]. The zones sit above the shell because the window's
 * canvas inset is 12dp — no interactive control lives under them, and the titlebar
 * drag inside the card is untouched.
 *
 * Takes a [DesktopWindowResizer] rather than a `java.awt.Window` so the hit zones and
 * the drag math can be exercised by a headless Compose test with a fake target.
 */
@Composable
fun BoxScope.DesktopResizeZones(
    resizer: DesktopWindowResizer,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().testTag(DesktopResizeTestTags.Layer)) {
        DesktopResizeEdge.entries.forEach { edge ->
            ResizeZone(edge = edge, resizer = resizer)
        }
    }
}

@Composable
private fun BoxScope.ResizeZone(
    edge: DesktopResizeEdge,
    resizer: DesktopWindowResizer,
) {
    val thickness = ThreadLayout.windowResizeEdge
    val corner = ThreadLayout.windowResizeCorner
    // Corners are square (two strips meet there); a side is a 6dp band of the full span.
    val (alignment, sizeModifier) = when (edge) {
        DesktopResizeEdge.North -> Alignment.TopCenter to Modifier.fillMaxWidth().height(thickness)
        DesktopResizeEdge.South -> Alignment.BottomCenter to Modifier.fillMaxWidth().height(thickness)
        DesktopResizeEdge.West -> Alignment.CenterStart to Modifier.fillMaxHeight().width(thickness)
        DesktopResizeEdge.East -> Alignment.CenterEnd to Modifier.fillMaxHeight().width(thickness)
        DesktopResizeEdge.NorthWest -> Alignment.TopStart to Modifier.size(corner)
        DesktopResizeEdge.NorthEast -> Alignment.TopEnd to Modifier.size(corner)
        DesktopResizeEdge.SouthWest -> Alignment.BottomStart to Modifier.size(corner)
        DesktopResizeEdge.SouthEast -> Alignment.BottomEnd to Modifier.size(corner)
    }
    Box(
        modifier = Modifier
            .align(alignment)
            .then(sizeModifier)
            .testTag(DesktopResizeTestTags.zone(edge))
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(edge.cursorType)))
            .pointerInput(edge, resizer) {
                detectDragGestures(
                    onDragStart = { resizer.start(edge) },
                    onDragEnd = { resizer.end() },
                    onDragCancel = { resizer.end() },
                ) { change, dragAmount ->
                    change.consume()
                    resizer.drag(edge, dragAmount.x, dragAmount.y)
                }
            },
    )
}

/** AWT's predefined cursor for an edge; also the cross-platform resize cursor family. */
internal val DesktopResizeEdge.cursorType: Int
    get() = when (this) {
        DesktopResizeEdge.North -> Cursor.N_RESIZE_CURSOR
        DesktopResizeEdge.South -> Cursor.S_RESIZE_CURSOR
        DesktopResizeEdge.East -> Cursor.E_RESIZE_CURSOR
        DesktopResizeEdge.West -> Cursor.W_RESIZE_CURSOR
        DesktopResizeEdge.NorthEast -> Cursor.NE_RESIZE_CURSOR
        DesktopResizeEdge.NorthWest -> Cursor.NW_RESIZE_CURSOR
        DesktopResizeEdge.SouthEast -> Cursor.SE_RESIZE_CURSOR
        DesktopResizeEdge.SouthWest -> Cursor.SW_RESIZE_CURSOR
    }
