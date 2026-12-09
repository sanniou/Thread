package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The phone navigation bar. Same destinations as the rail, laid out as equal-width
 * stops; placement is decided by [WorkbenchShell].
 */

@Composable
internal fun PhoneBottomBar(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    navOrder: List<String>,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val stops = WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(colors.canvas)
            .testTag("workbench-bottom-bar")
            .drawBehind {
                drawRect(
                    color = colors.lineStrong,
                    topLeft = Offset.Zero,
                    size = Size(size.width, 1.dp.toPx()),
                )
            },
    ) {
        stops.forEach { destination ->
            val selected = state.destination == destination
            val unread = chrome.unreadCounts[destination] ?: 0
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onAction(WorkbenchAction.SelectDestination(destination)) },
                    )
                    .semantics { contentDescription = strings.label(destination) }
                    .testTag("bottom-item-${destination.id}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = null,
                        tint = if (selected) colors.accent else colors.inkMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    if (unread > 0) {
                        ThreadBadge(
                            text = unread.toString(),
                            tone = ThreadBadgeTone.Accent,
                            modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                }
                Spacer(Modifier.height(spacing.s1))
                Text(
                    text = strings.label(destination),
                    style = typography.micro,
                    color = if (selected) colors.accent else colors.inkMuted,
                    maxLines = 1,
                )
            }
        }
    }
}
