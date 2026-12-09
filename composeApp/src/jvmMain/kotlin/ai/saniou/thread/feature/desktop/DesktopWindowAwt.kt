package ai.saniou.thread.feature.desktop

import java.awt.Frame
import java.awt.Window
import kotlin.math.roundToInt

/**
 * The AWT half of window resizing: reads/writes the live frame and converts the
 * device-pixel bounds to the dp document the store persists.
 *
 * Kept out of `DesktopWindowResize.kt` so the clamp math stays display-free and the
 * conversion (the part that can silently double or halve a HiDPI window) is still a
 * pure function that unit tests can pin.
 */
class AwtResizeTarget(private val window: Window) : DesktopResizeTarget {

    override fun bounds(): DesktopWindowBounds {
        val bounds = window.bounds
        return DesktopWindowBounds(
            x = bounds.x,
            y = bounds.y,
            width = bounds.width.coerceAtLeast(1),
            height = bounds.height.coerceAtLeast(1),
        )
    }

    override fun setBounds(bounds: DesktopWindowBounds) {
        // A maximized frame ignores setBounds; restoring first keeps the drag honest
        // instead of leaving the pointer attached to an unchanged window.
        (window as? Frame)?.let { frame ->
            if (frame.extendedState and Frame.MAXIMIZED_BOTH != 0) {
                frame.extendedState = frame.extendedState and Frame.MAXIMIZED_BOTH.inv()
            }
        }
        window.setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
    }
}

/** Device-pixel window bounds → the dp document (see [DesktopWindowGeometry]). */
fun windowPlacementOf(
    bounds: DesktopWindowBounds,
    density: Float,
    maximized: Boolean,
): DesktopWindowPlacement {
    val safeDensity = if (density > 0f) density else 1f
    return DesktopWindowPlacement(
        x = (bounds.x / safeDensity).roundToInt(),
        y = (bounds.y / safeDensity).roundToInt(),
        width = (bounds.width / safeDensity).roundToInt(),
        height = (bounds.height / safeDensity).roundToInt(),
        maximized = maximized,
    )
}

/**
 * What the store should keep after a gesture or a close.
 *
 * A maximized frame reports the screen's own size; persisting that as the floating
 * size would reopen an unmaximize at full-screen. When we are maximized we keep the
 * previous floating rectangle and only flip the flag.
 */
fun windowPlacementForStore(
    current: DesktopWindowPlacement,
    previous: DesktopWindowPlacement?,
): DesktopWindowPlacement =
    if (current.maximized && previous != null) previous.copy(maximized = true) else current

/** The frame's live placement, ready to persist. */
fun Window.threadWindowPlacement(density: Float): DesktopWindowPlacement = windowPlacementOf(
    bounds = AwtResizeTarget(this).bounds(),
    density = density,
    maximized = (this as? Frame)?.let { it.extendedState and Frame.MAXIMIZED_BOTH != 0 } ?: false,
)
