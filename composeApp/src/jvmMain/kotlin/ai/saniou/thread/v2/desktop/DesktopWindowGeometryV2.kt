package ai.saniou.thread.v2.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** One monitor's full bounds in window units (dp), converted from `GraphicsDevice.defaultConfiguration.bounds`. */
data class DesktopScreenAreaV2(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0 && height > 0) { "Screen area must be positive: ${width}x$height" }
    }

    val right: Int get() = x + width
    val bottom: Int get() = y + height
    val centerX: Int get() = x + width / 2
    val centerY: Int get() = y + height / 2
}

/**
 * A restorable window placement in window units (dp). [x]/[y] are null when the
 * window should be centered by the platform (no stored position, or no monitor
 * to clamp into).
 */
data class DesktopWindowPlacementV2(
    val x: Int?,
    val y: Int?,
    val width: Int,
    val height: Int,
    val maximized: Boolean = false,
)

/**
 * Persistence + clamping for the v2 desktop window.
 *
 * The codec and [clamp] are pure (no AWT, no I/O) so the interesting cases — a
 * disconnected monitor, a window dragged to negative coordinates on a left-hand
 * display, a corrupt file, a maximized window — are unit-testable without a
 * display server. The AWT adapter lives in `DesktopScreenAreasV2.kt`.
 */
object DesktopWindowGeometryV2 {
    const val Version: Int = 1

    /** Fallback size, matching the previous hardcoded `1280x820` centered default. */
    const val DefaultWidth: Int = 1280
    const val DefaultHeight: Int = 820

    /** Below this the shell has no usable layout; a smaller saved size is grown. */
    const val MinWidth: Int = 720
    const val MinHeight: Int = 480

    /** How much of the window must remain on a monitor to count as reachable. */
    const val MinVisibleWidth: Int = 160
    const val MinVisibleHeight: Int = 96

    private const val KeyVersion = "version"
    private const val KeyX = "x"
    private const val KeyY = "y"
    private const val KeyWidth = "width"
    private const val KeyHeight = "height"
    private const val KeyMaximized = "maximized"

    val Default: DesktopWindowPlacementV2 = DesktopWindowPlacementV2(
        x = null,
        y = null,
        width = DefaultWidth,
        height = DefaultHeight,
    )

    fun encode(placement: DesktopWindowPlacementV2): String = buildJsonObject {
        put(KeyVersion, Version)
        put(KeyX, placement.x?.let { JsonPrimitive(it) } ?: JsonNull)
        put(KeyY, placement.y?.let { JsonPrimitive(it) } ?: JsonNull)
        put(KeyWidth, placement.width)
        put(KeyHeight, placement.height)
        put(KeyMaximized, placement.maximized)
    }.toString()

    /** Returns null for an absent, corrupt or unknown-version document. */
    fun decode(raw: String?): DesktopWindowPlacementV2? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        if (root[KeyVersion]?.intValue() != Version) return null
        val width = root[KeyWidth]?.intValue() ?: return null
        val height = root[KeyHeight]?.intValue() ?: return null
        if (width <= 0 || height <= 0) return null
        val x = root[KeyX]?.intValue()
        val y = root[KeyY]?.intValue()
        return DesktopWindowPlacementV2(
            x = x,
            y = y,
            width = width,
            height = height,
            maximized = root[KeyMaximized]?.boolValue() ?: false,
        )
    }

    /**
     * Fits [placement] onto [screens] (both in dp; at least one monitor in
     * practice).
     *
     * - Size is clamped to [MinWidth]/[MinHeight] and to the largest monitor, so a
     *   window saved on a 4K display still fits a laptop panel.
     * - A placement with no monitor overlap (unplugged display, monitor
     *   arrangement change) is re-centered on the nearest monitor instead of
     *   opening offscreen. Negative coordinates are preserved when a monitor
     *   actually covers them.
     * - [DesktopWindowPlacementV2.maximized] always survives.
     */
    fun clamp(
        placement: DesktopWindowPlacementV2,
        screens: List<DesktopScreenAreaV2>,
    ): DesktopWindowPlacementV2 {
        if (screens.isEmpty()) {
            return placement.copy(
                x = null,
                y = null,
                width = placement.width.coerceAtLeast(MinWidth),
                height = placement.height.coerceAtLeast(MinHeight),
            )
        }
        val widest = screens.maxOf { it.width }
        val tallest = screens.maxOf { it.height }
        val width = placement.width.coerceIn(MinWidth, maxOf(MinWidth, widest))
        val height = placement.height.coerceIn(MinHeight, maxOf(MinHeight, tallest))
        val x = placement.x
        val y = placement.y
        if (x == null || y == null) {
            return placement.copy(x = null, y = null, width = width, height = height)
        }
        val target = screenFor(screens, x, y, width, height)
        val fittedWidth = width.coerceAtMost(target.width).coerceAtLeast(minOf(MinWidth, target.width))
        val fittedHeight = height.coerceAtMost(target.height).coerceAtLeast(minOf(MinHeight, target.height))
        val overlapWidth = overlap(target.x, target.width, x, width)
        val overlapHeight = overlap(target.y, target.height, y, height)
        val reachable = overlapWidth >= minOf(MinVisibleWidth, fittedWidth) &&
            overlapHeight >= minOf(MinVisibleHeight, fittedHeight)
        if (reachable) {
            // Keep the saved position but pin it inside the monitor: a window whose
            // saved size was larger than this display must not hang off the edge.
            return placement.copy(
                x = clampStart(target.x, target.width, fittedWidth, x),
                y = clampStart(target.y, target.height, fittedHeight, y),
                width = fittedWidth,
                height = fittedHeight,
            )
        }
        return placement.copy(
            x = centeredIn(target.x, target.width, fittedWidth),
            y = centeredIn(target.y, target.height, fittedHeight),
            width = fittedWidth,
            height = fittedHeight,
        )
    }

    /** The monitor with the largest overlap, else the one whose center is nearest. */
    private fun screenFor(
        screens: List<DesktopScreenAreaV2>,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
    ): DesktopScreenAreaV2 {
        val overlapping = screens.maxByOrNull {
            overlap(it.x, it.width, x, width).toLong() * overlap(it.y, it.height, y, height)
        }
        if (overlapping != null && overlap(overlapping.x, overlapping.width, x, width) > 0 &&
            overlap(overlapping.y, overlapping.height, y, height) > 0
        ) {
            return overlapping
        }
        val centerX = x + width / 2
        val centerY = y + height / 2
        return screens.minByOrNull {
            val dx = (it.centerX - centerX).toLong()
            val dy = (it.centerY - centerY).toLong()
            dx * dx + dy * dy
        } ?: screens.first()
    }

    private fun overlap(start: Int, extent: Int, windowStart: Int, windowExtent: Int): Int {
        val left = maxOf(start, windowStart)
        val right = minOf(start + extent, windowStart + windowExtent)
        return (right - left).coerceAtLeast(0)
    }

    private fun centeredIn(start: Int, extent: Int, size: Int): Int =
        start + (extent - size).coerceAtLeast(0) / 2

    private fun clampStart(start: Int, extent: Int, size: Int, value: Int): Int {
        val last = start + (extent - size).coerceAtLeast(0)
        return value.coerceIn(start, last)
    }

    private fun kotlinx.serialization.json.JsonElement?.intValue(): Int? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.intOrNull

    private fun kotlinx.serialization.json.JsonElement?.boolValue(): Boolean? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return when (primitive.content) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }
}
