package ai.saniou.thread.ui.shell

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadWindowTraffic
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Close / minimize / maximize hooks for the card's traffic lights. */
class ThreadWindowActions(
    val close: () -> Unit,
    val minimize: () -> Unit = {},
    val maximize: () -> Unit = {},
)

/**
 * Brand row of the window card: traffic lights at the card's top-left, then the name.
 *
 * It lives inside the rounded card, so the window has one rounded edge and one title row.
 * The drag modifier is applied here only: dragging a workspace row never moves the window.
 */
@Composable
internal fun WindowBrandRow(
    appName: String,
    modifier: Modifier,
    windowActions: ThreadWindowActions?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ThreadLayout.titleBarHeight)
            .background(colors.surfaceRaised)
            .testTag(ThreadShellTestTags.TitleBar)
            .padding(horizontal = spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        WindowDots(actions = windowActions)
        BasicText(
            text = appName,
            style = typography.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Three 12dp dots at the left of the card, in the board's order.
 *
 * Each dot sits inside a 24×44 hit strip: the visible mark stays 12dp, but the pointer
 * target covers the title bar's height instead of a 12dp square nobody can hit. The
 * accessible name names the real action, and a dot without a host callback is inert
 * (no clickable, no semantics) rather than a dead button.
 */
@Composable
private fun WindowDots(actions: ThreadWindowActions?) {
    Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4)) {
        listOf(
            Triple(ThreadWindowTraffic.close, "关闭窗口", actions?.close),
            Triple(ThreadWindowTraffic.minimize, "最小化窗口", actions?.minimize),
            Triple(ThreadWindowTraffic.maximize, "最大化窗口", actions?.maximize),
        ).forEach { (color, description, action) ->
            Box(
                modifier = Modifier
                    .height(ThreadLayout.titleBarHeight)
                    .width(24.dp)
                    .then(
                        if (action != null) {
                            Modifier
                                .clickable(role = Role.Button, onClick = action)
                                .semantics { contentDescription = description }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
    }
}
