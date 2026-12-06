package ai.saniou.coreui.v2.patterns

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.threadElevationV2
import ai.saniou.coreui.v2.theme.ThreadElevationLevelV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(sheetFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .background(colors.scrim)
            .pointerInput(Unit) {
                detectTapGestures { onDismiss() }
            }
            .semantics { contentDescription = dismissContentDescription },
        contentAlignment = if (window.isPhone) Alignment.BottomCenter else Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .then(if (sheetWidth != null) Modifier.width(sheetWidth) else Modifier.fillMaxWidth())
                .heightIn(max = maxHeight)
                .pointerInput(Unit) {
                    // Consume taps so they do not reach the dismiss scrim.
                    detectTapGestures { }
                }
                .threadElevationV2(ThreadElevationLevelV2.E2, shape)
                .clip(shape)
                .background(colors.surfaceRaised),
        ) {
            if (window.isPhone) {
                Box(
                    modifier = Modifier
                        .padding(top = spacing.s3)
                        .size(width = 32.dp, height = 4.dp)
                        .background(colors.lineStrong, RoundedCornerShape(999.dp))
                        .align(Alignment.CenterHorizontally),
                )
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
