package ai.saniou.coreui.v3.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/**
 * Page-level toolbar, 56dp tall (contract §4).
 *
 * Left: optional back action + title; right: at most three actions. When the page
 * scrolls, the caller flips [collapsed] and the title steps down from `title` to
 * `heading` without re-measuring the 56dp bar. The bottom edge is a 1dp hairline,
 * never a shadow.
 */
@Composable
fun V3Toolbar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    collapsed: Boolean = false,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ThreadV3Layout.toolbarHeight)
            .drawBehind {
                val stroke = 1.dp.toPx()
                val y = size.height - stroke / 2f
                drawLine(colors.hairline, Offset(0f, y), Offset(size.width, y), stroke)
            }
            // Padding goes after the hairline so the rule still spans the pane edge.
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
                style = (if (collapsed) typography.heading else typography.title)
                    .copy(color = colors.ink),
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
}

/** 1dp hairline separator used under a toolbar or between panes. */
@Composable
fun V3Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ThreadV3Theme.colors.hairline),
    )
}

/**
 * Keyboard keycap of the board (`⌘K`, `Esc`).
 *
 * It is a *label*, never a control: it names the chord the field already listens for. Drawn
 * with `surfaceSunken` on `hairline` so it reads as a physical key rather than a chip.
 */
@Composable
fun V3Keycap(text: String, modifier: Modifier = Modifier) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val radii = ThreadV3Theme.radius
    val spacing = ThreadV3Theme.spacing
    BasicText(
        text = text,
        style = typography.label.copy(color = colors.inkMuted),
        modifier = modifier
            .clip(RoundedCornerShape(radii.sm))
            .background(colors.surfaceSunken)
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.sm))
            .padding(horizontal = spacing.s6, vertical = spacing.s2),
        maxLines = 1,
    )
}
