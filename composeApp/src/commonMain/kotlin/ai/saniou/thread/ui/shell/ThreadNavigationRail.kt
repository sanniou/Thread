package ai.saniou.thread.ui.shell

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The board's five primary rail destinations; Chat/Settings live behind the account avatar. */
internal val ThreadPrimaryDestinations: List<ThreadDestination> = listOf(
    ThreadDestination.Home,
    ThreadDestination.Channels,
    ThreadDestination.Feed,
    ThreadDestination.Library,
    ThreadDestination.Inbox,
)

/**
 * Destination rail of the m28171 board: 72dp wide, one full-width item per destination.
 * The selected plate spans the rail and carries a 3dp `accent` edge bar. Settings and Chat
 * are not primary items; both stay reachable from the account avatar at the bottom.
 */
@Composable
internal fun DestinationRail(
    destination: ThreadDestination,
    onDestinationChange: (ThreadDestination) -> Unit,
    unreadBadges: Map<ThreadDestination, Int>,
    accountName: String,
    destinations: List<ThreadDestination> = ThreadPrimaryDestinations,
) {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .width(ThreadLayout.railWidth)
            .fillMaxHeight()
            .background(ThreadTheme.colors.surface)
            .testTag(ThreadShellTestTags.Rail)
            .padding(vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        destinations.forEach { item ->
            RailItem(
                destination = item,
                selected = item == destination,
                unread = unreadBadges[item] ?: 0,
                onClick = { onDestinationChange(item) },
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        AccountMenu(onDestinationChange = onDestinationChange) { open ->
            AccountButton(accountName = accountName, onClick = open)
        }
    }
}

/** The bottom account avatar; its popup is the only rail entry to Settings and Chat. */
@Composable
private fun AccountButton(accountName: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ThreadLayout.railItem)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(ThreadShellTestTags.AccountButton),
        contentAlignment = Alignment.Center,
    ) {
        ThreadAvatar(
            name = accountName,
            size = ThreadLayout.rowAvatar,
            contentDescription = "账号与设置",
        )
    }
}

/** Popup shared by the rail avatar and the compact bottom-bar avatar. */
@Composable
private fun AccountMenu(
    onDestinationChange: (ThreadDestination) -> Unit,
    modifier: Modifier = Modifier,
    anchor: @Composable (open: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ThreadPopoverMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        items = listOf(
            ThreadPopoverEntry.Item(
                label = ThreadDestination.Chat.label,
                onClick = { onDestinationChange(ThreadDestination.Chat) },
            ),
            ThreadPopoverEntry.Item(
                label = ThreadDestination.Settings.label,
                onClick = { onDestinationChange(ThreadDestination.Settings) },
            ),
        ),
        modifier = modifier,
        anchor = { anchor { expanded = true } },
    )
}

@Composable
private fun RailItem(
    destination: ThreadDestination,
    selected: Boolean,
    unread: Int,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val motion = ThreadTheme.motion
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-rail-item-background",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ThreadLayout.railItem)
            .clip(RoundedCornerShape(radii.md))
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { if (selected) this.selected = true }
            .testTag(ThreadShellTestTags.railItem(destination)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(ThreadLayout.railAccentBar)
                    .background(colors.accent),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Box(
                modifier = Modifier.size(ThreadLayout.railIcon),
                contentAlignment = Alignment.Center,
            ) {
                ThreadIcon(
                    name = destination.icon,
                    size = ThreadLayout.railIcon,
                    tint = if (selected) colors.accent else colors.inkSecondary,
                )
            }
            BasicText(
                text = destination.label,
                style = typography.railLabel.copy(
                    color = if (selected) colors.accent else colors.inkMuted,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (unread > 0) {
            RailBadge(
                count = unread,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-6).dp, y = 4.dp),
            )
        }
    }
}

@Composable
internal fun DestinationBottomBar(
    destination: ThreadDestination,
    onDestinationChange: (ThreadDestination) -> Unit,
    unreadBadges: Map<ThreadDestination, Int>,
    accountName: String,
    destinations: List<ThreadDestination> = ThreadPrimaryDestinations,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .testTag(ThreadShellTestTags.BottomBar)
            // Pinned to the token the workspace toast clears, so the two cannot drift.
            .heightIn(min = ThreadLayout.bottomBarHeight)
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        destinations.forEach { item ->
            val selected = item == destination
            val unread = unreadBadges[item] ?: 0
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    ThreadIconButton(
                        contentDescription = item.label,
                        onClick = { onDestinationChange(item) },
                        variant = ThreadIconButtonVariant.Plain,
                        size = ThreadIconButtonSize.Small,
                    ) {
                        ThreadIcon(
                            name = item.icon,
                            tint = if (selected) colors.accent else colors.inkSecondary,
                        )
                    }
                    if (unread > 0) {
                        RailBadge(
                            count = unread,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                    }
                }
                BasicText(
                    text = item.label,
                    style = typography.label.copy(
                        color = if (selected) colors.accent else colors.inkMuted,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            AccountMenu(onDestinationChange = onDestinationChange) { open ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = open,
                        )
                        .testTag(ThreadShellTestTags.AccountButton),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ThreadAvatar(
                        name = accountName,
                        size = ThreadLayout.rowAvatar,
                        contentDescription = "账号与设置",
                    )
                    BasicText(
                        text = "我的",
                        style = typography.label.copy(color = colors.inkMuted),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Unread count badge: accent fill, onAccent label, tabular figures (contract §2). */
@Composable
private fun RailBadge(count: Int, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(colors.accent)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        BasicText(
            text = if (count > 99) "99+" else count.toString(),
            style = ThreadTheme.typography.label.copy(
                color = colors.onAccent,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}
