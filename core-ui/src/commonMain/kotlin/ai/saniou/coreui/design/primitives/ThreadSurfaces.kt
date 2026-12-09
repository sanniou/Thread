package ai.saniou.coreui.design.primitives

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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.gestures.detectTapGestures

/**
 * A token surface: one of the four levels, 1dp hairline, the `lg` radius.
 * Panels are not cards; siblings are separated by [ThreadHairline], not by stacking
 * shadows.
 */
@Composable
fun ThreadSurface(
    modifier: Modifier = Modifier,
    level: ThreadSurfaceLevel = ThreadSurfaceLevel.Base,
    shapeRadius: androidx.compose.ui.unit.Dp = ThreadTheme.radius.lg,
    showHairline: Boolean = true,
    contentPadding: androidx.compose.ui.unit.Dp = ThreadTheme.spacing.s16,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadTheme.colors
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
enum class ThreadSheetSide { Right, Bottom }

/**
 * Sheet overlay (contract §4): 560 wide, right-slide on desktop or bottom-slide
 * on narrow windows, `sheetMs` in / `standardMs` out, scrim + Esc dismiss.
 *
 * Place it as the last child of a full-size `Box`; it paints its own scrim and
 * never nests inside another sheet.
 */
@Composable
fun ThreadSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    side: ThreadSheetSide = ThreadSheetSide.Right,
    subtitle: String? = null,
    dismissContentDescription: String = "Dismiss sheet",
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val motion = ThreadTheme.motion
    val focusRequester = remember { FocusRequester() }
    val shape = when (side) {
        ThreadSheetSide.Right -> RoundedCornerShape(
            topStart = radii.lg,
            bottomStart = radii.lg,
        )
        ThreadSheetSide.Bottom -> RoundedCornerShape(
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
            ) { if (side == ThreadSheetSide.Right) it else 0 } +
                slideInVertically(
                    animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeOutCubic),
                ) { if (side == ThreadSheetSide.Bottom) it else 0 } +
                fadeIn(tween(motion.fadeMs(motion.quickMs))),
            exit = slideOutHorizontally(
                animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeInCubic),
            ) { if (side == ThreadSheetSide.Right) it else 0 } +
                slideOutVertically(
                    animationSpec = tween(motion.durationMs(motion.sheetMs), easing = motion.easeInCubic),
                ) { if (side == ThreadSheetSide.Bottom) it else 0 } +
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
                            if (side == ThreadSheetSide.Right) Alignment.CenterEnd else Alignment.BottomCenter,
                        )
                        .then(
                            if (side == ThreadSheetSide.Right) {
                                Modifier.fillMaxHeight()
                                    .widthIn(max = ThreadLayout.sheetMaxWidth)
                                    .fillMaxWidth()
                            } else {
                                Modifier.fillMaxWidth()
                                    .fillMaxHeight(ThreadLayout.bottomSheetHeightFraction)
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
                            elevation = ThreadLayout.overlayShadow,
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
                        ThreadIconButton(
                            contentDescription = dismissContentDescription,
                            onClick = onDismiss,
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Medium,
                        ) {
                            BasicText(
                                text = "×",
                                style = typography.heading.copy(color = colors.ink),
                            )
                        }
                    }
                    ThreadHairline()
                    content()
                }
            }
        }
    }
}

/**
 * Centered dialog (contract §4): 480 wide at most by default; a wide directory may ask
 * for 560. Same dismissal rules as a sheet, no nested dialog.
 */
@Composable
fun ThreadDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    dismissContentDescription: String = "Dismiss dialog",
    contentMaxWidth: Dp = ThreadLayout.dialogMaxWidth,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val motion = ThreadTheme.motion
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
                        .widthIn(max = contentMaxWidth)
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
                            elevation = ThreadLayout.overlayShadow,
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
                        ThreadIconButton(
                            contentDescription = dismissContentDescription,
                            onClick = onDismiss,
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Medium,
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
fun ThreadPaneHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    actions: (@Composable RowScope.() -> Unit)? = null,
    showHairline: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadLayout.toolbarHeight)
                .padding(horizontal = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (onBack != null) {
                ThreadIconButton(
                    contentDescription = backContentDescription,
                    onClick = onBack,
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Medium,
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
        if (showHairline) ThreadHairline()
    }
}
