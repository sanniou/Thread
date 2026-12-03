package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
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
 * One image in a [ThreadImageViewerV2] session.
 *
 * [width] and [height] are the *intrinsic* pixel size of [url]. Supplying them
 * lets the zoom engine compute correct fit/pan bounds; leaving them null falls
 * back to the viewer viewport, which still zooms but cannot know the letterbox.
 */
@Immutable
data class ThreadMediaItemV2(
    val url: String,
    val thumbnailUrl: String? = null,
    val description: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

/** Test tag on the viewer overlay. */
const val ThreadImageViewerTestTagV2: String = "thread-image-viewer"

/** Test tag on the pager inside the viewer. */
const val ThreadImageViewerPagerTestTagV2: String = "thread-image-viewer-pager"

/** Test tag on the `n / total` counter. */
const val ThreadImageViewerCounterTestTagV2: String = "thread-image-viewer-counter"

/** Test tag on the current image page (zoom state description lives here). */
const val ThreadImageViewerPageTestTagV2: String = "thread-image-viewer-page"

/**
 * Full-screen Thread 2.0 image viewer.
 *
 * The viewer is an **overlay**, not a platform `Dialog`: it fills the current
 * composition and must be placed above the page content (usually as the last
 * child of the screen-level `Box`). This keeps it identical on Android, iOS and
 * desktop and makes it directly testable with `captureToImage`.
 *
 * Behaviour:
 * - `HorizontalPager` with `n / total` counter and a 44dp close action.
 * - Pinch, pan and double-tap are provided by `zoomimage`; double-tap switches
 *   between fit and the medium scale **around the tapped point**.
 * - One-finger drag belongs to the pager at 1x. As soon as the page is zoomed
 *   the pager is locked and drag pans the image instead.
 * - At 1x a downward drag moves the page, and releasing past 18% of the height
 *   dismisses the viewer; otherwise it snaps back.
 * - Left/Right change the page, Escape dismisses (hardware keyboard).
 * - When a thumbnail is supplied, the page can toggle thumbnail/original.
 *
 * All colours, spacing and radii come from [ThreadThemeV2]; no MaterialTheme
 * values are read here.
 */
@Composable
fun ThreadImageViewerV2(
    items: List<ThreadMediaItemV2>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val startIndex = remember(items.size, initialIndex) {
        if (items.isEmpty()) 0 else initialIndex.coerceIn(0, items.lastIndex)
    }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { items.size })
    var zoomed by remember { mutableStateOf(false) }

    // The scrim token is translucent in Paper/Graphite. Push its alpha up so
    // text over a bright image stays legible while keeping the token's hue.
    val scrim = colors.scrim.copy(alpha = maxOf(colors.scrim.alpha, 0.88f))

    LaunchedEffect(pagerState.currentPage) {
        // A new page always starts fit-to-screen, even if the old page stayed
        // zoomed when the pager was unlocked by a programmatic index change.
        zoomed = false
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scrim)
            .testTag(ThreadImageViewerTestTagV2)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismiss()
                        true
                    }

                    Key.DirectionLeft -> {
                        if (items.isNotEmpty() && pagerState.currentPage > 0) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }
                        true
                    }

                    Key.DirectionRight -> {
                        if (items.isNotEmpty() && pagerState.currentPage < items.lastIndex) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                        true
                    }

                    else -> false
                }
            }
            .focusable(),
    ) {
        if (items.isNotEmpty()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().testTag(ThreadImageViewerPagerTestTagV2),
                userScrollEnabled = !zoomed,
            ) { page ->
                ThreadImageViewerPageV2(
                    item = items[page],
                    page = page,
                    total = items.size,
                    onZoomChanged = { pageZoomed ->
                        if (pagerState.currentPage == page) zoomed = pageZoomed
                    },
                    onDismiss = onDismiss,
                )
            }
        }

        // Counter sits top-centre; close top-end. Both stay outside the pager
        // so a drag-dismiss animation never hides the escape affordance.
        Text(
            text = if (items.isEmpty()) "0 / 0" else "${pagerState.currentPage + 1} / ${items.size}",
            style = typography.meta,
            color = colors.onAccent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = spacing.s4)
                .clip(RoundedCornerShape(radii.full))
                .background(scrim)
                .padding(horizontal = spacing.s4, vertical = spacing.s2)
                .testTag(ThreadImageViewerCounterTestTagV2),
        )

        ThreadIconButton(
            contentDescription = "Close",
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(spacing.s3),
            emphasis = ThreadIconButtonEmphasisV2.Solid,
            size = ThreadIconButtonSizeV2.Large,
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                tint = colors.onAccent,
            )
        }
    }
}

@Composable
private fun ThreadImageViewerPageV2(
    item: ThreadMediaItemV2,
    page: Int,
    total: Int,
    onZoomChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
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
    var showOriginal by remember(item.url) { mutableStateOf(true) }
    var dragY by remember(item.url) { mutableFloatStateOf(0f) }
    var pageHeight by remember { mutableFloatStateOf(0f) }
    val hasThumbnail = !item.thumbnailUrl.isNullOrBlank() && item.thumbnailUrl != item.url
    val description = item.description ?: "Image ${page + 1} of $total"
    val currentUrl = if (showOriginal || item.thumbnailUrl.isNullOrBlank()) item.url else item.thumbnailUrl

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
                    .zoomable(zoomableState, userSetupContentSize = knownSize)
                    .testTag(ThreadImageViewerPageTestTagV2)
                    .semantics {
                        stateDescription = if (zoomed) "Zoomed in" else "Fit to screen"
                    },
            ) {
                ThreadImageV2(
                    url = currentUrl,
                    contentDescription = description,
                    modifier = Modifier.fillMaxSize().zooming(zoomableState),
                    contentScale = ContentScale.Fit,
                )

                if (hasThumbnail) {
                    ThreadButton(
                        onClick = { showOriginal = !showOriginal },
                        text = if (showOriginal) "Original" else "Thumbnail",
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = spacing.s7),
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Compact,
                        contentDescription = if (showOriginal) {
                            "Showing original image, switch to thumbnail"
                        } else {
                            "Showing thumbnail, switch to original image"
                        },
                    )
                }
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

/**
 * Thumbnail that opens a [ThreadImageViewerV2].
 *
 * The image itself is decorative (`contentDescription = null`); the clickable
 * container carries the single description and button role, so accessibility
 * sees one actionable node instead of an image nested inside a click target.
 */
@Composable
fun ThreadImageThumbV2(
    item: ThreadMediaItemV2,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = ThreadThemeV2.colors
    val radii = ThreadThemeV2.radii
    val description = contentDescription ?: item.description ?: "Open image"
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .sizeIn(
                minWidth = ThreadMinTouchTargetV2,
                minHeight = ThreadMinTouchTargetV2,
            )
            .clip(RoundedCornerShape(radii.sm))
            .background(colors.surfaceSunken)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Open image",
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = description },
    ) {
        ThreadImageV2(
            url = item.thumbnailUrl ?: item.url,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}
