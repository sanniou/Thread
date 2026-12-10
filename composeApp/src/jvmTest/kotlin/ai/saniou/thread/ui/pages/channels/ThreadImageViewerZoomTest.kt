package ai.saniou.thread.ui.pages.channels

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Boundaries of the viewer gestures, kept pure so no frame is needed to prove them. */
class ThreadImageViewerZoomTest {

    @Test
    fun pinchNeverGoesBelowFitOrPastTheCap() {
        assertEquals(VIEWER_FIT_ZOOM, clampViewerZoom(0.2f))
        assertEquals(VIEWER_MAX_ZOOM, clampViewerZoom(12f))
        assertEquals(2.5f, clampViewerZoom(2.5f))
    }

    @Test
    fun doubleTapCyclesBetweenFitAndTwoTimes() {
        assertEquals(VIEWER_DOUBLE_TAP_ZOOM, nextViewerZoom(VIEWER_FIT_ZOOM))
        assertEquals(VIEWER_FIT_ZOOM, nextViewerZoom(1.4f))
        assertEquals(VIEWER_FIT_ZOOM, nextViewerZoom(VIEWER_DOUBLE_TAP_ZOOM))
    }

    @Test
    fun dragDismissesAtFitPastTheThresholdOnly() {
        assertTrue(shouldDismissViewer(VIEWER_FIT_ZOOM, dragPx = 130f, threshold = 120f))
        assertFalse(shouldDismissViewer(VIEWER_FIT_ZOOM, dragPx = 60f, threshold = 120f))
        assertFalse(shouldDismissViewer(2f, dragPx = 300f, threshold = 120f))
    }

    @Test
    fun dragAlphaFadesToZeroAtTheThresholdAndNeverNegative() {
        assertEquals(1f, viewerDragAlpha(0f, 120f))
        assertEquals(0.5f, viewerDragAlpha(60f, 120f))
        assertEquals(0f, viewerDragAlpha(300f, 120f))
        assertEquals(1f, viewerDragAlpha(40f, 0f))
    }
}
