package ai.saniou.coreui.components.primitives

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import com.github.panpf.zoomimage.compose.zoom.rememberZoomableState
import com.github.panpf.zoomimage.compose.zoom.zoomable
import com.github.panpf.zoomimage.compose.zoom.zooming
import com.github.panpf.zoomimage.zoom.GestureType
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * One pager page: the image inside its real aspect box, plus the drag-down
 * dismiss and the zoom hand-off rules.
 *
 * The page never decides fidelity: [url] is already resolved by the viewer-wide
 * original/thumbnail mode, so switching the mode repaints every page identically.
 */
@Composable
internal fun ThreadImageViewerPage(
    item: ThreadMediaItem,
    url: String,
    page: Int,
    total: Int,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val zoomableState = rememberZoomableState()
    val intrinsicWidth = item.width
    val intrinsicHeight = item.height
    val knownSize = intrinsicWidth != null && intrinsicWidth > 0 &&
        intrinsicHeight != null && intrinsicHeight > 0
    val zoomed by remember(zoomableState) {
        derivedStateOf {
            zoomableState.transform.scaleX > zoomableState.minScale * 1.01f
        }
    }
    var dragY by remember(item.url) { mutableFloatStateOf(0f) }
    var pageHeight by remember { mutableFloatStateOf(0f) }
    val description = item.description ?: "Image ${page + 1} of $total"

    LaunchedEffect(zoomed) { onZoomChanged(zoomed) }

    // At 1x the pager owns horizontal and the custom detector owns vertical.
    // Once zoomed, zoomimage owns one-finger drag for panning.
    SideEffect {
        zoomableState.setDisabledGestureTypes(
            if (zoomed) 0 else GestureType.ONE_FINGER_DRAG,
        )
    }
    SideEffect {
        if (intrinsicWidth != null && intrinsicHeight != null && knownSize) {
            zoomableState.setContentSize(IntSize(intrinsicWidth, intrinsicHeight))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { pageHeight = it.height.toFloat() }
            .pointerInput(zoomed, pageHeight) {
                if (zoomed || pageHeight <= 0f) return@pointerInput
                detectViewerDismissDrag(
                    onDrag = { dragY = it },
                    onDragEnd = { distance ->
                        val threshold = pageHeight * 0.18f
                        val from = dragY
                        if (distance > threshold) {
                            scope.launch {
                                animate(from, pageHeight) { value, _ -> dragY = value }
                                onDismiss()
                            }
                        } else {
                            scope.launch {
                                animate(from, 0f) { value, _ -> dragY = value }
                            }
                        }
                    },
                )
            },
    ) {
        // Keep the image (and its loading/error placeholder) inside its real
        // aspect box so the scrim stays visible as letterbox and the zoom
        // engine's container matches the content bounds.
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val aspect = if (knownSize) {
                intrinsicWidth.toFloat() / intrinsicHeight.toFloat()
            } else {
                null
            }
            val contentModifier = when {
                aspect == null -> Modifier.fillMaxSize()
                maxWidth / maxHeight > aspect -> Modifier.fillMaxHeight().aspectRatio(aspect)
                else -> Modifier.fillMaxWidth().aspectRatio(aspect)
            }

            Box(
                modifier = contentModifier
                    .graphicsLayer {
                        translationY = dragY
                        val progress =
                            if (pageHeight > 0f) (dragY / pageHeight).coerceIn(0f, 1f) else 0f
                        alpha = 1f - progress * 0.6f
                        scaleX = 1f - progress * 0.04f
                        scaleY = 1f - progress * 0.04f
                    }
                    .zoomable(zoomableState, userSetupContentSize = knownSize, onTap = { onTap() })
                    .testTag(ThreadImageViewerPageTestTag)
                    .semantics {
                        stateDescription = if (zoomed) "Zoomed in" else "Fit to screen"
                    },
            ) {
                ThreadImage(
                    url = url,
                    contentDescription = description,
                    modifier = Modifier.fillMaxSize().zooming(zoomableState),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

/**
 * Vertical drag detector that only claims a gesture after vertical slop.
 *
 * It deliberately starts with `requireUnconsumed = false` because `zoomimage`
 * attaches tap/pinch detection to the same layout node and may consume the
 * initial down. Horizontal movement is left untouched so the pager can swipe.
 */
private suspend fun PointerInputScope.detectViewerDismissDrag(
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var accumulated = 0f
        var vertical = false
        var cancelled = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (event.changes.count { it.pressed } > 1) {
                cancelled = true
                break
            }
            val delta = change.positionChange()
            if (!vertical) {
                if (abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) {
                    vertical = true
                } else if (abs(delta.x) > viewConfiguration.touchSlop) {
                    // Horizontal: hand the gesture to the pager untouched.
                    break
                }
            }
            if (vertical) {
                accumulated = (accumulated + delta.y).coerceAtLeast(0f)
                change.consume()
                onDrag(accumulated)
            }
        }
        if (vertical) {
            if (cancelled) onDragEnd(0f) else onDragEnd(accumulated)
        }
    }
}
