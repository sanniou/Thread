package ai.saniou.thread.v2.readlater

import androidx.compose.runtime.Immutable

/**
 * Where the reader left the floating 稍后读 bubble, in dp relative to its default
 * bottom-end anchor.
 *
 * Negative x moves the bubble left, negative y moves it up. The horizontal axis is
 * snapped to the nearest window edge when a drag ends (a floating bubble parked in
 * the middle of a reading column covers text), the vertical axis keeps whatever
 * offset the reader chose, clamped so the bubble stays inside the window.
 */
@Immutable
data class ReadLaterBubblePlacementV2(
    val xTravel: Float = 0f,
    val yTravel: Float = 0f,
) {
    val isAtLeftEdge: Boolean get() = xTravel < -0.5f

    companion object {
        val Default: ReadLaterBubblePlacementV2 = ReadLaterBubblePlacementV2()
    }
}

/**
 * Durable home of [ReadLaterBubblePlacementV2].
 *
 * The bubble is a shared primitive: it must not know whether the host persists in a
 * file, `SharedPreferences`, `NSUserDefaults` or not at all. [read] is called once per
 * composition and [write] once per finished drag, so a drag across hundreds of frames
 * costs one write.
 */
interface ReadLaterBubblePlacementStoreV2 {
    fun read(): ReadLaterBubblePlacementV2

    fun write(placement: ReadLaterBubblePlacementV2)
}

/** Fallback for hosts without durable storage: placement survives the composition only. */
class InMemoryReadLaterBubblePlacementStoreV2(
    initial: ReadLaterBubblePlacementV2 = ReadLaterBubblePlacementV2.Default,
) : ReadLaterBubblePlacementStoreV2 {
    private var placement: ReadLaterBubblePlacementV2 = initial

    override fun read(): ReadLaterBubblePlacementV2 = placement

    override fun write(placement: ReadLaterBubblePlacementV2) {
        this.placement = placement
    }
}

/** The platform's durable store (file on desktop, preferences on Android/iOS). */
expect fun defaultReadLaterBubblePlacementStoreV2(): ReadLaterBubblePlacementStoreV2

/**
 * Limits of one drag, all in dp.
 *
 * [margin] is the bubble's own end padding, [bottomMargin] its bottom padding: both are
 * part of the default anchor, so the left-edge target and the top limit subtract them.
 */
@Immutable
data class ReadLaterBubbleBoundsV2(
    val windowWidth: Float,
    val windowHeight: Float,
    val bubbleWidth: Float,
    val bubbleHeight: Float,
    val margin: Float,
    val bottomMargin: Float,
) {
    /** Farthest the bubble can travel left: its left edge then sits at [margin]. */
    val leftTravelLimit: Float
        get() = (-(windowWidth - bubbleWidth - 2f * margin)).coerceAtMost(0f)

    /** Farthest the bubble can travel up: its top edge then sits at [margin]. */
    val topTravelLimit: Float
        get() = (-(windowHeight - bubbleHeight - margin - bottomMargin)).coerceAtMost(0f)
}

/** Keeps a live drag inside the window without changing its horizontal edge. */
internal fun clampReadLaterBubbleDragV2(
    xTravel: Float,
    yTravel: Float,
    bounds: ReadLaterBubbleBoundsV2,
): ReadLaterBubblePlacementV2 = ReadLaterBubblePlacementV2(
    xTravel = xTravel.coerceIn(bounds.leftTravelLimit, 0f),
    yTravel = yTravel.coerceIn(bounds.topTravelLimit, 0f),
)

/**
 * Settles a released drag: clamp to the window, then snap horizontally to the nearest
 * edge. The edge is chosen by the bubble's own centre, so a bubble dropped past the
 * middle of the window lands on the left edge and one dropped before it returns to the
 * right edge. Vertical position is kept — a reader who parked the bubble above the
 * bottom bar wants it there.
 */
internal fun settleReadLaterBubbleDragV2(
    xTravel: Float,
    yTravel: Float,
    bounds: ReadLaterBubbleBoundsV2,
): ReadLaterBubblePlacementV2 {
    val clamped = clampReadLaterBubbleDragV2(xTravel, yTravel, bounds)
    val centreX = bounds.windowWidth - bounds.margin -
        bounds.bubbleWidth / 2f + clamped.xTravel
    val snappedX = if (centreX < bounds.windowWidth / 2f) bounds.leftTravelLimit else 0f
    return clamped.copy(xTravel = snappedX)
}
