package ai.saniou.thread.feature.desktop

import java.awt.GraphicsEnvironment
import kotlin.math.roundToInt

/**
 * Every monitor's bounds, converted from AWT device pixels to window units (dp).
 *
 * Nothing here is hardcoded: the list is empty only when the JVM cannot report a
 * display (headless CI), and [DesktopWindowGeometry.clamp] then falls back to a
 * centered/default-size window instead of inventing a screen size.
 *
 * [density] is the Compose density (`LocalDensity.current.density`), the same
 * factor Compose uses to turn the dp window state into device pixels.
 */
fun desktopScreenAreas(density: Float = 1f): List<DesktopScreenArea> {
    val safeDensity = if (density > 0f) density else 1f
    return runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment()
            .screenDevices
            .orEmpty()
            .mapNotNull { it.defaultConfiguration?.bounds }
            .filter { it.width > 0 && it.height > 0 }
            .map {
                DesktopScreenArea(
                    x = (it.x / safeDensity).roundToInt(),
                    y = (it.y / safeDensity).roundToInt(),
                    width = (it.width / safeDensity).roundToInt(),
                    height = (it.height / safeDensity).roundToInt(),
                )
            }
    }.getOrDefault(emptyList())
}


/** Monitor bounds in AWT device pixels — the unit `java.awt.Window.bounds` reports. */
fun desktopScreenAreaPixels(): List<DesktopScreenArea> = desktopScreenAreas(density = 1f)

/**
 * The AWT default screen's UI scale, used as the dp factor for window geometry.
 *
 * The application composition runs before a `Window` exists, so `LocalDensity`
 * there is still the 1.0 default. AWT already reports the platform transform;
 * using it keeps a 2x display from persisting device pixels as dp and opening
 * the next launch at double size.
 */
fun desktopWindowDensity(): Float = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment()
        .defaultScreenDevice
        .defaultConfiguration
        .defaultTransform
        .scaleX
        .toFloat()
}.getOrDefault(1f).takeIf { it > 0f } ?: 1f
