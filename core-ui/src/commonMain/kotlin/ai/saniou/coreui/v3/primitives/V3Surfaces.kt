package ai.saniou.coreui.v3.primitives

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3SurfaceLevel
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import androidx.compose.foundation.gestures.detectTapGestures

/**
 * A token surface: one of the four levels, 1dp hairline, the `lg` radius.
 * Panels are not cards; siblings are separated by [V3Hairline], not by stacking
 * shadows.
 */
@Composable
fun V3Surface(
    modifier: Modifier = Modifier,
    level: ThreadV3SurfaceLevel = ThreadV3SurfaceLevel.Base,
    shapeRadius: androidx.compose.ui.unit.Dp = ThreadV3Theme.radius.lg,
    showHairline: Boolean = true,
    contentPadding: androidx.compose.ui.unit.Dp = ThreadV3Theme.spacing.s16,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val shape = RoundedCornerShape(shapeRadius)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.surface(level))
            .then(if (showHairline) Modifier.border(1.dp, colors.hairline, shape) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** Which edge the desktop sheet enters from; narrow windows would use [Bottom]. */
enum class V3SheetSide { Right, Bottom }

/**
 * Sheet overlay (contract §4): 560 wide, right-slide on desktop or bottom-slide
 * on narrow windows, `sheetMs` in / `standardMs` out, scrim + Esc dismiss.
 *
 * Place it as the last child of a full-size `Box`; it paints its own scrim and
 * never nests inside another sheet.
 */
@Composable
fun V3Sheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    side: V3SheetSide = V3SheetSide.Right,
    subtitle: String? = null,
    dismissContentDescription: String = "Dismiss sheet",
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val radii = ThreadV3Theme.radius
    val motion = ThreadV3Theme.motion
    val focusRequester = remember { FocusRequester() }
    val shape = when (side) {
        V3SheetSide.Right -> RoundedCornerShape(
            topStart = radii.lg,
            bottomStart = radii.lg,
        )
        V3SheetSide.Bottom -> RoundedCornerShape(
            topStart = radii.lg,
            topEnd = radii.lg,
        )
    }
    LaunchedEffect(visible) {
        if (visible) runCatching { focusRequester.requestFocus() }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeOutCubic),
            ) { if (side == V3SheetSide.Right) it else 0 } +
                slideInVertically(
                    animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeOutCubic),
                ) { if (side == V3SheetSide.Bottom) it else 0 } +
                fadeIn(tween(motion.fadeMs(motion.quickMs))),
            exit = slideOutHorizontally(
                animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeInCubic),
            ) { if (side == V3SheetSide.Right) it else 0 } +
                slideOutVertically(
                    animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeInCubic),
                ) { if (side == V3SheetSide.Bottom) it else 0 } +
                fadeOut(tween(motion.fadeMs(motion.feedbackMs))),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.scrim)
                        .pointerInput(Unit) {
                            detectTapGestures { onDismiss() }
                        },
                )
                Column(
                    modifier = Modifier
                        .align(
                            if (side == V3SheetSide.Right) Alignment.CenterEnd else Alignment.BottomCenter,
                        )
                        .then(
                            if (side == V3SheetSide.Right) {
                                Modifier.fillMaxHeight()
                                    .widthIn(max = ThreadV3Layout.sheetMaxWidth)
                                    .fillMaxWidth()
                            } else {
                                Modifier.fillMaxWidth()
                                    .fillMaxHeight(ThreadV3Layout.bottomSheetHeightFraction)
                            },
                        )
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                onDismiss()
                                true
                            } else {
                                false
                            }
                        }
                        .shadow(
                            elevation = ThreadV3Layout.overlayShadow,
                            shape = shape,
                            ambientColor = colors.shadow,
                            spotColor = colors.shadow,
                        )
                        .clip(shape)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.hairline, shape)
                        .padding(spacing.s24),
                    verticalArrangement = Arrangement.spacedBy(spacing.s16),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = title,
                                style = typography.title.copy(color = colors.ink),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle != null) {
                                BasicText(
                                    text = subtitle,
                                    style = typography.meta.copy(color = colors.inkMuted),
                                )
                            }
                        }
                        V3IconButton(
                            contentDescription = dismissContentDescription,
                            onClick = onDismiss,
                            variant = V3IconButtonVariant.Plain,
                            size = V3IconButtonSize.Medium,
                        ) {
                            BasicText(
                                text = "×",
                                style = typography.heading.copy(color = colors.ink),
                            )
                        }
                    }
                    V3Hairline()
                    content()
                }
            }
        }
    }
}

/**
 * Centered dialog (contract §4): 480 wide at most, same dismissal rules as a
 * sheet, no nested dialog.
 */
@Composable
fun V3Dialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    dismissContentDescription: String = "Dismiss dialog",
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val radii = ThreadV3Theme.radius
    val motion = ThreadV3Theme.motion
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) runCatching { focusRequester.requestFocus() }
    }
    val shape: Shape = RoundedCornerShape(radii.lg)

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(motion.fadeMs(motion.quickMs))),
            exit = fadeOut(tween(motion.fadeMs(motion.feedbackMs))),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.scrim)
                        .pointerInput(Unit) {
                            detectTapGestures { onDismiss() }
                        },
                )
                Column(
                    modifier = Modifier
                        .padding(spacing.s24)
                        .widthIn(max = ThreadV3Layout.dialogMaxWidth)
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                onDismiss()
                                true
                            } else {
                                false
                            }
                        }
                        .shadow(
                            elevation = ThreadV3Layout.overlayShadow,
                            shape = shape,
                            ambientColor = colors.shadow,
                            spotColor = colors.shadow,
                        )
                        .clip(shape)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.hairline, shape)
                        .padding(spacing.s24),
                    verticalArrangement = Arrangement.spacedBy(spacing.s16),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
                    ) {
                        BasicText(
                            text = title,
                            modifier = Modifier.weight(1f),
                            style = typography.title.copy(color = colors.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        V3IconButton(
                            contentDescription = dismissContentDescription,
                            onClick = onDismiss,
                            variant = V3IconButtonVariant.Plain,
                            size = V3IconButtonSize.Medium,
                        ) {
                            BasicText(
                                text = "×",
                                style = typography.heading.copy(color = colors.ink),
                            )
                        }
                    }
                    content()
                    if (actions != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(
                                spacing.s8,
                                Alignment.End,
                            ),
                            content = actions,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pane header: a 56dp band shared by the three workspace columns so their titles sit on
 * the same line (contract §1). The title is `heading` — a pane is chrome, not a page; the
 * reader's own topic title keeps the `title` step below it.
 *
 * [showHairline] is opt-in: the reader uses it to separate its fixed chrome from the
 * scrolling floors, the list panes rely on the gap instead of a rule.
 */
@Composable
fun V3PaneHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    actions: (@Composable RowScope.() -> Unit)? = null,
    showHairline: Boolean = false,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadV3Layout.toolbarHeight)
                .padding(horizontal = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (onBack != null) {
                V3IconButton(
                    contentDescription = backContentDescription,
                    onClick = onBack,
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Medium,
                ) {
                    BasicText(
                        text = "←",
                        style = typography.heading.copy(color = colors.ink),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                BasicText(
                    text = title,
                    style = typography.heading.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    BasicText(
                        text = subtitle,
                        style = typography.meta.copy(color = colors.inkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (actions != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                    content = actions,
                )
            }
        }
        if (showHairline) V3Hairline()
    }
}
