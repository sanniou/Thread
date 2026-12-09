package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadElevationLevel
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val TOC_PANEL_TAG = "thread-toc-panel"
internal const val TOC_FAB_TAG = "thread-toc-fab"

/** DiscoTOC's breakpoint: the panel only sits beside the text on a wide window. */
internal const val TOC_PANEL_MIN_WIDTH_DP = 1336

/**
 * The table-of-contents panel (DiscoTOC theme component).
 *
 * Only the first post's headings reach this panel; the rail is a reading aid, not a per-floor
 * index. A tap asks the page to jump to the heading's post and mark the heading, which is the
 * honest limit of a body rendered as one text run.
 */
@Composable
internal fun ThreadTocPanel(
    headings: List<ThreadHeading>,
    activeHeading: ThreadHeading?,
    onSelect: (ThreadHeading) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    ThreadSurface(
        modifier = modifier.width(232.dp).testTag(TOC_PANEL_TAG),
        elevation = ThreadElevationLevel.E1,
    ) {
        Column(
            modifier = Modifier.padding(spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = "目录",
                    style = typography.label,
                    color = colors.ink,
                )
                ThreadTag(text = "${headings.size} 节")
                Box(Modifier.weight(1f))
                ThreadIconButton(
                    onClick = onClose,
                    size = ThreadIconButtonSize.Compact,
                    contentDescription = "收起目录",
                    icon = {
                        Text(
                            text = "×",
                            style = typography.label,
                            color = colors.inkSecondary,
                        )
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                headings.forEach { heading ->
                    TocRow(
                        heading = heading,
                        active = heading == activeHeading,
                        onSelect = { onSelect(heading) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TocRow(
    heading: ThreadHeading,
    active: Boolean,
    onSelect: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Text(
        text = heading.text,
        style = if (heading.level <= 2) typography.meta else typography.micro,
        color = if (active) colors.accent else colors.inkSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ThreadTheme.radii.smShape)
            .background(if (active) colors.accentSoft else colors.canvas)
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(
                start = spacing.s2 + ((heading.level - 1).coerceIn(0, 4) * 10).dp,
                end = spacing.s2,
                top = spacing.s1,
                bottom = spacing.s1,
            ),
    )
}

/** The TOC entry point when the window is too narrow for the side panel. */
@Composable
internal fun ThreadTocFab(
    headings: List<ThreadHeading>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadIconButton(
        onClick = onOpen,
        size = ThreadIconButtonSize.Regular,
        contentDescription = "目录，共 ${headings.size} 节",
        modifier = modifier.testTag(TOC_FAB_TAG),
        icon = { ThreadTocFabGlyph(headings.size) },
    )
}

@Composable
private fun ThreadTocFabGlyph(count: Int) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(
            imageVector = Icons.Default.List,
            contentDescription = null,
            tint = colors.ink,
        )
        if (count > 0) {
            Text(
                text = count.toString(),
                style = typography.micro,
                color = colors.inkSecondary,
            )
        }
    }
}
