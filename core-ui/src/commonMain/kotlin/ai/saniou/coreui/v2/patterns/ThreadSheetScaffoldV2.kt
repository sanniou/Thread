package ai.saniou.coreui.v2.patterns

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.threadElevationV2
import ai.saniou.coreui.v2.theme.ThreadElevationLevelV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Test tag on the phone sheet's 32x4 drag handle (the grab strip around it).
 *
 * The strip is deliberately taller than the visible pill: 4dp of line is not a
 * target, and only this strip claims vertical drags, so a drag that starts on the
 * sheet's scrollable content still scrolls instead of moving the sheet.
 */
const val ThreadSheetHandleTestTagV2: String = "thread-sheet-handle"

/** Test tag on the sheet surface (the sheet itself, not the scrim). */
const val ThreadSheetSurfaceTestTagV2: String = "thread-sheet-surface"

/** Distance that commits a drag-down dismiss above the fraction threshold. */
private val ThreadSheetDismissDistanceV2 = 96.dp

/** The sheet must be dragged at least this much of its own height to dismiss. */
private const val ThreadSheetDismissHeightFractionV2 = 0.25f

/** A downward fling faster than this dismisses even below the distance threshold. */
private val ThreadSheetDismissVelocityV2 = 800.dp

/**
 * C42 SheetScaffold: one decision rule for every overlay sub-task.
 *
 * - phone: bottom sheet, max 92vh, 16dp top radius, 32x4 handle
 * - tablet: centered dialog 560 wide
 * - desktop/studio: centered dialog 640 wide
 *
 * The scrim dismisses; taps inside the sheet are consumed. Esc is handled here, in a
 * preview pass over the sheet's own subtree: without it, Escape reached the shell and
 * popped the page *behind* the dialog while the dialog stayed open — the reader lost
 * their place and the sheet they were looking at. A preview handler on the sheet still
 * sees the key while one of its text fields holds focus, so "type, then Esc" closes the
 * dialog rather than doing nothing.
 *
 * On phone the handle is a real drag: the sheet follows the pointer downward, a
 * release past [ThreadSheetDismissDistanceV2] *or* [ThreadSheetDismissHeightFractionV2]
 * of the sheet height, or a downward fling past [ThreadSheetDismissVelocityV2],
 * runs the same [onDismiss] as the scrim and Escape; anything else springs back.
 * Upward drags never move the sheet, and only the handle claims vertical drags, so a
 * drag that begins on scrollable content scrolls that content. [dismissible] = false
 * disables all three exits (scrim, Escape, drag) for sheets that must be answered
 * first.
 */
@Composable
fun ThreadSheetScaffold(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    dismissContentDescription: String = "Dismiss",
    actions: (@Composable RowScope.() -> Unit)? = null,
    scrollable: Boolean = true,
    dismissible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val window = ThreadThemeV2.window
    val shape = if (window.isPhone) {
        RoundedCornerShape(topStart = ThreadThemeV2.radii.lg, topEnd = ThreadThemeV2.radii.lg)
    } else {
        RoundedCornerShape(ThreadThemeV2.radii.lg)
    }
    // The sheet owns Escape for as long as it is on screen. Focus lands here on entry so
    // the chord reaches the handler even before the reader clicks anything.
    val sheetFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { sheetFocus.requestFocus() } }
    val sheetWidth = if (window.isPhone) null else window.panes.dialogWidth
    val maxHeight = if (window.isPhone) {
        window.height * window.panes.sheetMaxHeightFraction
    } else {
        window.height * 0.8f
    }
    val density = LocalDensity.current
    val dismissDistancePx = with(density) { ThreadSheetDismissDistanceV2.toPx() }
    val dismissVelocityPx = with(density) { ThreadSheetDismissVelocityV2.toPx() }
    val scope = rememberCoroutineScope()
    // Pixels the sheet has followed the pointer. Never negative: an upward drag is
    // not a gesture this sheet knows.
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var sheetHeight by remember { mutableFloatStateOf(0f) }
    // One close per sheet: the drag can finish on the same frame as a scrim tap or an
    // Escape, and a caller must never see two onDismiss calls for one sheet.
    var closed by remember { mutableStateOf(false) }
    val closeOnce: () -> Unit = {
        if (!closed) {
            closed = true
            onDismiss()
        }
    }
    val dismissThreshold = maxOf(dismissDistancePx, sheetHeight * ThreadSheetDismissHeightFractionV2)

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(sheetFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    if (dismissible) closeOnce()
                    true
                } else {
                    false
                }
            }
            .background(colors.scrim)
            .pointerInput(dismissible) {
                detectTapGestures { if (dismissible) closeOnce() }
            }
            .semantics { contentDescription = dismissContentDescription },
        contentAlignment = if (window.isPhone) Alignment.BottomCenter else Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .then(if (sheetWidth != null) Modifier.width(sheetWidth) else Modifier.fillMaxWidth())
                .heightIn(max = maxHeight)
                .onSizeChanged { sheetHeight = it.height.toFloat() }
                .offset { IntOffset(0, dragOffset.roundToInt()) }
                .testTag(ThreadSheetSurfaceTestTagV2)
                .pointerInput(Unit) {
                    // Consume taps so they do not reach the dismiss scrim.
                    detectTapGestures { }
                }
                .threadElevationV2(ThreadElevationLevelV2.E2, shape)
                .clip(shape)
                .background(colors.surfaceRaised),
        ) {
            if (window.isPhone) {
                // The grab strip is 24dp tall and as wide as the sheet: the 32x4 pill
                // alone is a 4dp target. Only this strip claims vertical drags, so a
                // drag that starts inside the content still scrolls the content.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .testTag(ThreadSheetHandleTestTagV2)
                        .then(
                            if (dismissible) {
                                Modifier.pointerInput(dismissThreshold, dismissVelocityPx) {
                                    detectSheetDismissDrag(
                                        onDrag = { distance ->
                                            dragOffset = distance.coerceAtLeast(0f)
                                        },
                                        onDragEnd = { velocity ->
                                            val dismiss = dragOffset >= dismissThreshold ||
                                                velocity >= dismissVelocityPx
                                            scope.launch {
                                                if (dismiss) {
                                                    // Continue downward from wherever the
                                                    // drag stopped; a drag longer than the
                                                    // sheet must not snap back up first.
                                                    animate(
                                                        dragOffset,
                                                        maxOf(sheetHeight, dragOffset),
                                                    ) { value, _ -> dragOffset = value }
                                                    closeOnce()
                                                } else {
                                                    animate(dragOffset, 0f) { value, _ ->
                                                        dragOffset = value
                                                    }
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            // A cancelled drag is not a dismiss: the sheet
                                            // returns to rest instead of hanging mid-air.
                                            scope.launch {
                                                animate(dragOffset, 0f) { value, _ ->
                                                    dragOffset = value
                                                }
                                            }
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 32.dp, height = 4.dp)
                            .background(colors.lineStrong, RoundedCornerShape(999.dp)),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ThreadMinTouchTargetV2 + 16.dp)
                    .padding(
                        start = spacing.s6,
                        end = spacing.s5,
                        top = spacing.s5,
                        bottom = spacing.s3,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = typography.sectionTitle,
                        color = colors.ink,
                        maxLines = 1,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = typography.meta,
                            color = colors.inkMuted,
                            maxLines = 2,
                        )
                    }
                }
                if (actions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                        content = actions,
                    )
                }
            }
            ThreadDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (scrollable) {
                            Modifier
                                .verticalScroll(rememberScrollState())
                                .weight(1f, fill = false)
                        } else {
                            Modifier
                        },
                    )                    .padding(
                        start = spacing.s6,
                        end = spacing.s6,
                        top = spacing.s4,
                        bottom = spacing.s6,
                    ),
                content = content,
            )
        }
    }
}

/** A convenience dismiss target with a 44dp hit area for sheet headers. */
@Composable
fun ThreadSheetCloseButton(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Close",
) {
    Box(
        modifier = modifier
            .size(ThreadMinTouchTargetV2)
            .clickable(role = Role.Button, onClick = onDismiss)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "×",
            style = ThreadThemeV2.typography.sectionTitle,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}

/**
 * Vertical drag detector for the sheet handle.
 *
 * It claims only downward-capable vertical movement: horizontal movement past slop is
 * handed back to the content (so a scroll gesture that starts on the handle still
 * scrolls nothing but never drags the sheet sideways), and a drag that turns into a
 * two-finger gesture is cancelled. Every claimed change is consumed, which is also what
 * cancels the tap handler on the sheet surface.
 *
 * The velocity comes from a [VelocityTracker] because `Modifier.draggable` reports no
 * velocity and no cancellation; a dismiss needs both.
 */
private suspend fun PointerInputScope.detectSheetDismissDrag(
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDragCancel: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var dragging = false
        var cancelled = false
        var total = 0f
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                cancelled = true
                break
            }
            if (!change.pressed) break
            if (event.changes.count { it.pressed } > 1) {
                cancelled = true
                break
            }
            tracker.addPosition(change.uptimeMillis, change.position)
            val fromDown = change.position - down.position
            if (!dragging) {
                if (abs(fromDown.y) > viewConfiguration.touchSlop &&
                    abs(fromDown.y) > abs(fromDown.x)
                ) {
                    dragging = true
                } else if (abs(fromDown.x) > viewConfiguration.touchSlop) {
                    // Horizontal: not a sheet drag, and not a tap either.
                    cancelled = true
                    break
                }
            }
            if (dragging) {
                total += change.positionChange().y
                change.consume()
                onDrag(total)
            }
        }
        if (dragging) {
            if (cancelled) onDragCancel() else onDragEnd(tracker.calculateVelocity().y)
        }
    }
}
