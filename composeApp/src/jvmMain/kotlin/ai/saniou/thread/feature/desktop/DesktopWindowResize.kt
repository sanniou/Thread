package ai.saniou.thread.feature.desktop

import kotlin.math.roundToInt

/**
 * One grab edge of the undecorated window.
 *
 * [horizontal]/[vertical] are the axes the edge edits: -1 moves the leading side,
 * +1 the trailing one, 0 leaves that axis alone. Kept AWT-free so the drag math is
 * unit-testable without a display server.
 */
enum class DesktopResizeEdge(
    val horizontal: Int,
    val vertical: Int,
) {
    North(0, -1),
    South(0, 1),
    East(1, 0),
    West(-1, 0),
    NorthEast(1, -1),
    NorthWest(-1, -1),
    SouthEast(1, 1),
    SouthWest(-1, 1),
}

/** A positive window rectangle the resize gesture edits; same units as its caller. */
data class DesktopWindowBounds(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0 && height > 0) { "Window must be positive: ${width}x$height" }
    }

    val right: Int get() = x + width
    val bottom: Int get() = y + height
}

/**
 * Pure resize math for the eight grab edges.
 *
 * The dragged edge follows the pointer, the opposite edge stays anchored, the
 * minimum size wins over the monitor (a tiny display must not make the window
 * unusable), and the whole rectangle is kept inside the union of the reported
 * screens so a drag can never push the window off every monitor.
 *
 * @param screens monitor rectangles in the same units as [start]; empty keeps only
 *   the minimum-size rule (headless/no display).
 */
object DesktopWindowResize {

    /** Below this the 3-pane shell has no usable layout. */
    const val MinWidth: Int = DesktopWindowGeometry.MinWidth
    const val MinHeight: Int = DesktopWindowGeometry.MinHeight

    fun resize(
        start: DesktopWindowBounds,
        edge: DesktopResizeEdge,
        deltaX: Int,
        deltaY: Int,
        screens: List<DesktopScreenArea> = emptyList(),
        minWidth: Int = MinWidth,
        minHeight: Int = MinHeight,
    ): DesktopWindowBounds {
        val union = unionOf(screens)
        var left = start.x
        var top = start.y
        var right = start.right
        var bottom = start.bottom

        // Minimum size first: the moving edge stops at the anchored edge ± the floor.
        if (edge.horizontal < 0) {
            left = minOf(left + deltaX, right - minWidth)
            if (union != null) left = maxOf(left, union.x)
            left = minOf(left, right - minWidth)
        } else if (edge.horizontal > 0) {
            right = maxOf(right + deltaX, left + minWidth)
            if (union != null) right = minOf(right, union.right)
            right = maxOf(right, left + minWidth)
        }
        if (edge.vertical < 0) {
            top = minOf(top + deltaY, bottom - minHeight)
            if (union != null) top = maxOf(top, union.y)
            top = minOf(top, bottom - minHeight)
        } else if (edge.vertical > 0) {
            bottom = maxOf(bottom + deltaY, top + minHeight)
            if (union != null) bottom = minOf(bottom, union.bottom)
            bottom = maxOf(bottom, top + minHeight)
        }

        return DesktopWindowBounds(
            x = left,
            y = top,
            width = right - left,
            height = bottom - top,
        )
    }

    private fun unionOf(screens: List<DesktopScreenArea>): DesktopScreenArea? {
        if (screens.isEmpty()) return null
        val x = screens.minOf { it.x }
        val y = screens.minOf { it.y }
        val right = screens.maxOf { it.right }
        val bottom = screens.maxOf { it.bottom }
        if (right <= x || bottom <= y) return null
        return DesktopScreenArea(x = x, y = y, width = right - x, height = bottom - y)
    }
}

/** The live rectangle a drag gesture edits; the AWT adapter lives in `DesktopWindowAwt`. */
interface DesktopResizeTarget {
    fun bounds(): DesktopWindowBounds

    fun setBounds(bounds: DesktopWindowBounds)
}

/**
 * Turns pointer drags into [DesktopResizeTarget] updates.
 *
 * The gesture origin is captured once at drag start and every sample is applied as
 * an absolute delta from that origin, so clamping at a limit cannot accumulate drift
 * when the pointer reverses. [onFinished] is told the settled rectangle exactly once
 * per gesture — that is where geometry is persisted, not on every sample.
 */
class DesktopWindowResizer(
    private val target: DesktopResizeTarget,
    private val screens: () -> List<DesktopScreenArea> = { emptyList() },
    private val minWidth: Int = DesktopWindowResize.MinWidth,
    private val minHeight: Int = DesktopWindowResize.MinHeight,
    private val onFinished: (DesktopWindowBounds) -> Unit = {},
) {
    private var origin: DesktopWindowBounds? = null
    private var activeScreens: List<DesktopScreenArea> = emptyList()
    private var totalX = 0f
    private var totalY = 0f

    fun start(edge: DesktopResizeEdge) {
        origin = target.bounds()
        // Snapshot the monitors once per gesture: enumerating displays on every
        // pointer sample is both expensive and free to disagree mid-drag.
        activeScreens = screens()
        totalX = 0f
        totalY = 0f
    }

    fun drag(edge: DesktopResizeEdge, deltaX: Float, deltaY: Float) {
        val start = origin ?: return
        totalX += deltaX
        totalY += deltaY
        target.setBounds(
            DesktopWindowResize.resize(
                start = start,
                edge = edge,
                deltaX = totalX.roundToInt(),
                deltaY = totalY.roundToInt(),
                screens = activeScreens,
                minWidth = minWidth,
                minHeight = minHeight,
            ),
        )
    }

    fun end() {
        if (origin == null) return
        origin = null
        onFinished(target.bounds())
    }
}
