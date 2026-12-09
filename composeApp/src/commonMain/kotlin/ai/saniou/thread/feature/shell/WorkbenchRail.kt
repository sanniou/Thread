package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.threadFocusRing
import ai.saniou.coreui.components.primitives.threadKeyboardFocus
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The desktop navigation rail: source switcher, destination items and the settings
 * entry. [WorkbenchShell] decides whether the rail is shown, how wide it is and
 * whether labels are expanded; this file only renders it and reports
 * [WorkbenchAction]s.
 */

@Composable
internal fun WorkbenchRail(
    width: Dp,
    expanded: Boolean,
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    navOrder: List<String>,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(colors.canvas)
            .testTag("workbench-rail")
            .drawBehind {
                drawRect(
                    color = colors.lineStrong,
                    topLeft = Offset(size.width - 1.dp.toPx(), 0f),
                    size = Size(1.dp.toPx(), size.height),
                )
            }
            .padding(vertical = spacing.s3),
    ) {
        SourceSwitcherChip(
            chrome = chrome,
            strings = strings,
            expanded = expanded,
            onAction = onAction,
            modifier = Modifier.padding(horizontal = if (expanded) spacing.s3 else spacing.s3),
        )
        Spacer(Modifier.height(spacing.s3))
        WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder).forEach { destination ->
            RailItem(
                destination = destination,
                label = strings.label(destination),
                selected = state.destination == destination,
                expanded = expanded,
                unread = chrome.unreadCounts[destination] ?: 0,
                onClick = { onAction(WorkbenchAction.SelectDestination(destination)) },
            )
        }
        Spacer(Modifier.weight(1f))
        if (expanded) {
            ThreadDivider(inset = ai.saniou.coreui.components.primitives.ThreadDividerInset.Start16)
        }
        StatusPill(
            status = chrome.status,
            strings = strings,
            expanded = expanded,
            onRefresh = onRefresh,
            onAction = onAction,
        )
        SettingsRailItem(
            collapsed = !expanded,
            strings = strings,
            onClick = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
        )
        AccountMenu(
            account = chrome.account,
            strings = strings,
            expanded = expanded,
            onAccount = onAccount,
            onSettings = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
        )
    }
}

@Composable
private fun RailItem(
    destination: WorkbenchDestination,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    unread: Int,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radii
    val spacing = ThreadTheme.spacing
    var focused by remember { mutableStateOf(false) }
    val keyboardFocus = threadKeyboardFocus(focused)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = spacing.s3, vertical = 2.dp)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = true)
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .threadFocusRing(
                visible = keyboardFocus,
                cornerRadius = radii.sm,
                color = colors.focusRing,
            )
            .background(
                color = when {
                    selected -> colors.accentSoft
                    hovered -> colors.surfaceSunken
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(radii.sm),
            )
            .drawBehind {
                if (selected) {
                    val barHeight = 20.dp.toPx()
                    drawRect(
                        color = colors.accent,
                        topLeft = Offset(0f, (size.height - barHeight) / 2f),
                        size = Size(2.dp.toPx(), barHeight),
                    )
                }
            }
            .testTag("rail-item-${destination.id}")
            .semantics { contentDescription = label }
            .padding(horizontal = if (expanded) spacing.s3 else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 0.dp),
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = null,
            tint = if (selected) colors.onAccentSoft else colors.inkSecondary,
            modifier = Modifier.size(20.dp).then(if (expanded) Modifier else Modifier.weight(1f)),
        )
        if (expanded) {
            Text(
                text = label,
                style = typography.label,
                color = if (selected) colors.onAccentSoft else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (unread > 0) {
                ThreadBadge(text = unread.toString(), tone = ThreadBadgeTone.Accent)
            }
        } else if (unread > 0) {
            ThreadBadge(text = unread.toString(), tone = ThreadBadgeTone.Accent)
        }
    }
}

@Composable
private fun SettingsRailItem(
    collapsed: Boolean,
    strings: WorkbenchStrings,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radii
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = spacing.s3, vertical = 2.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("rail-settings")
            .semantics { contentDescription = strings.settings }
            .padding(horizontal = if (collapsed) 0.dp else spacing.s3, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = null,
            tint = colors.inkSecondary,
            modifier = Modifier.size(20.dp).then(if (collapsed) Modifier.weight(1f) else Modifier),
        )
        if (!collapsed) {
            Text(
                text = strings.settings,
                style = typography.label,
                color = colors.inkSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SourceSwitcherChip(
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    expanded: Boolean,
    onAction: (WorkbenchAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val items = buildList {
        chrome.sources.forEach { source ->
            add(
                ThreadPopoverEntry.Item(
                    label = source.name,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.SelectSource(source.id))
                    },
                ),
            )
        }
        if (chrome.sources.isNotEmpty()) add(ThreadPopoverEntry.Divider)
        add(
            ThreadPopoverEntry.Item(
                label = strings.addSource,
                icon = Icons.Outlined.Add,
                onClick = {
                    open = false
                    onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
                },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-source-switcher")
                .semantics { contentDescription = strings.sources + ": " + chrome.sourceName }
                .padding(horizontal = if (expanded) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThreadAvatar(
                name = chrome.sourceName,
                size = ThreadAvatarSize.Md,
                source = chrome.sourceKind,
            )
            if (expanded) {
                Text(
                    text = chrome.sourceName,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "⌄",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
    }
}
