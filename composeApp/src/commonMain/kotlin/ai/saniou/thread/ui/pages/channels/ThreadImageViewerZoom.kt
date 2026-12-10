package ai.saniou.thread.ui.pages.channels

/**
 * Pure zoom/dismiss decisions of the fullscreen viewer.
 *
 * Kept out of the composable so a test can prove the boundaries (never below fit, never
 * past the cap, double-tap cycles between fit and 2×) without a UI frame.
 */

/** Cap of the pinch/double-tap zoom; beyond this a phone photo is all pixels. */
const val VIEWER_MAX_ZOOM: Float = 4f

/** Fit scale is exactly 1: the image starts fully visible. */
const val VIEWER_FIT_ZOOM: Float = 1f

/** Double-tap leaves fit at this scale. */
const val VIEWER_DOUBLE_TAP_ZOOM: Float = 2f

fun clampViewerZoom(value: Float): Float = value.coerceIn(VIEWER_FIT_ZOOM, VIEWER_MAX_ZOOM)

/** 1 → 2×, anything above fit → back to fit. */
fun nextViewerZoom(current: Float): Float =
    if (current > VIEWER_FIT_ZOOM + 0.01f) VIEWER_FIT_ZOOM else VIEWER_DOUBLE_TAP_ZOOM

/**
 * A drag dismisses only when the finger travelled past [threshold] and the image is at fit.
 * A zoomed image pans instead; dismissing it would fight the pan gesture.
 */
fun shouldDismissViewer(scale: Float, dragPx: Float, threshold: Float): Boolean =
    scale <= VIEWER_FIT_ZOOM + 0.01f && kotlin.math.abs(dragPx) >= threshold

/** Opacity while dragging: 1 at rest, 0 at [threshold], never negative. */
fun viewerDragAlpha(dragPx: Float, threshold: Float): Float {
    if (threshold <= 0f) return 1f
    return (1f - kotlin.math.abs(dragPx) / threshold).coerceIn(0f, 1f)
}

/** Test tag of the viewer's share key, beside the existing save tag. */
const val ThreadImageViewerShareTag: String = "thread-image-viewer-share"
