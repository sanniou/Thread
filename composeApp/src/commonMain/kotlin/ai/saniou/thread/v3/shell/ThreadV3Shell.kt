package ai.saniou.thread.v3.shell

import ai.saniou.coreui.v3.primitives.V3IconName
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3Icon
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.v3Hovered
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The seven destinations of contract §1, in rail order. */
enum class ThreadV3Destination(val label: String, val icon: V3IconName) {
    Home(label = "首页", icon = V3IconName.Home),
    Channels(label = "板块", icon = V3IconName.Channels),
    Feed(label = "信息流", icon = V3IconName.Feed),
    Library(label = "书架", icon = V3IconName.Library),
    Inbox(label = "消息", icon = V3IconName.Inbox),
    Chat(label = "聊天", icon = V3IconName.Chat),
    Settings(label = "设置", icon = V3IconName.Settings),
}

/** How many columns the Channels workspace may use at the current window width. */
enum class ThreadV3PaneCount { One, Two, Three }

/**
 * Window classes of contract §1, resolved once by the shell.
 *
 * Pages receive this instead of measuring the window again, so the bottom navigation and
 * the Channels pane count can never disagree. The rail is 72dp at every width (m28171
 * board), so it carries no per-class geometry.
 */
enum class ThreadV3ShellClass(val bottomNavigation: Boolean, val panes: ThreadV3PaneCount) {
    Compact(bottomNavigation = true, panes = ThreadV3PaneCount.One),
    Medium(bottomNavigation = false, panes = ThreadV3PaneCount.Two),
    Regular(bottomNavigation = false, panes = ThreadV3PaneCount.Three),
    Wide(bottomNavigation = false, panes = ThreadV3PaneCount.Three),
}

/** Contract §1 breakpoints, measured on the window width. */
fun classifyThreadV3Shell(width: Dp): ThreadV3ShellClass = when {
    width < ThreadV3Layout.breakpointTwoPane -> ThreadV3ShellClass.Compact
    width < ThreadV3Layout.breakpointThreePane -> ThreadV3ShellClass.Medium
    width < ThreadV3Layout.breakpointWideRail -> ThreadV3ShellClass.Regular
    else -> ThreadV3ShellClass.Wide
}

/**
 * The Thread 3.0 window frame.
 *
 * A 44dp title bar (drag area + the window-control slot the desktop host fills), then the
 * m28171 workspace: one 14dp rounded `surfaceRaised` window floating 12dp inside the
 * `surfaceSunken` canvas with a single soft shadow. Inside the window the 72dp destination
 * rail and the page's columns are continuous, divided by 1dp hairlines — never separate
 * pane cards.
 *
 * [titleBarModifier] is applied to the title bar row: the desktop entry passes a drag
 * handler there, a test passes nothing. [windowControls] is the reserved slot for the
 * standard desktop controls; when the platform draws its own decorations the host passes
 * null and the space stays empty instead of duplicating buttons.
 */
@Composable
fun ThreadV3Shell(
    destination: ThreadV3Destination,
    onDestinationChange: (ThreadV3Destination) -> Unit,
    modifier: Modifier = Modifier,
    unreadBadges: Map<ThreadV3Destination, Int> = emptyMap(),
    appName: String = "Thread",
    titleBarModifier: Modifier = Modifier,
    windowControls: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable (ThreadV3ShellClass) -> Unit,
) {
    val colors = ThreadV3Theme.colors
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceSunken)
            .testTag(ThreadV3ShellTestTags.Shell),
    ) {
        val shellClass = classifyThreadV3Shell(maxWidth)
        val windowShape = RoundedCornerShape(ThreadV3Layout.paneRadius)
        Column(modifier = Modifier.fillMaxSize()) {
            TitleBar(
                appName = appName,
                modifier = titleBarModifier,
                windowControls = windowControls,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(colors.surfaceSunken)
                    .padding(ThreadV3Layout.canvasInset),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(
                            elevation = ThreadV3Layout.windowShadow,
                            shape = windowShape,
                            ambientColor = colors.shadow,
                            spotColor = colors.shadow,
                        )
                        .clip(windowShape)
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.hairline, windowShape)
                        .testTag(ThreadV3ShellTestTags.Window),
                ) {
                    Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        if (!shellClass.bottomNavigation) {
                            DestinationRail(
                                destination = destination,
                                onDestinationChange = onDestinationChange,
                                unreadBadges = unreadBadges,
                            )
                            VerticalHairline()
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) { content(shellClass) }
                    }
                    if (shellClass.bottomNavigation) {
                        HorizontalHairline()
                        DestinationBottomBar(
                            destination = destination,
                            onDestinationChange = onDestinationChange,
                            unreadBadges = unreadBadges,
                        )
                    }
                }
            }
        }
    }
}

/** Test tags the pilot tests target; pixels are never asserted. */
object ThreadV3ShellTestTags {
    const val Shell: String = "v3-shell"
    const val TitleBar: String = "v3-title-bar"
    const val Window: String = "v3-window"
    const val Rail: String = "v3-rail"
    const val BottomBar: String = "v3-bottom-bar"

    fun railItem(destination: ThreadV3Destination): String = "v3-rail-item-${destination.name}"
}

/** 1dp hairline between the rail and the first column (contract §1). */
@Composable
internal fun VerticalHairline() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ThreadV3Theme.colors.hairline),
    )
}

/** 1dp hairline between stacked regions of the window. */
@Composable
internal fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ThreadV3Theme.colors.hairline),
    )
}

@Composable
private fun TitleBar(
    appName: String,
    modifier: Modifier,
    windowControls: (@Composable RowScope.() -> Unit)?,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ThreadV3Layout.titleBarHeight)
            .background(colors.surfaceSunken)
            .testTag(ThreadV3ShellTestTags.TitleBar)
            .padding(horizontal = spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = appName,
            style = typography.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            text = "3.0",
            style = typography.label.copy(color = colors.inkMuted),
        )
        Box(modifier = Modifier.weight(1f))
        if (windowControls != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                content = windowControls,
            )
        }
    }
}

/**
 * Destination rail of the m28171 board: 72dp wide, one 56×56 item per destination, a 22dp
 * glyph above a 10sp label. The selected item is a 56-wide 10dp `accentSoft` plate with an
 * `accent` glyph. Settings is pinned to the bottom; unread counts keep their badge.
 */
@Composable
private fun DestinationRail(
    destination: ThreadV3Destination,
    onDestinationChange: (ThreadV3Destination) -> Unit,
    unreadBadges: Map<ThreadV3Destination, Int>,
) {
    val spacing = ThreadV3Theme.spacing
    val main = ThreadV3Destination.entries.filter { it != ThreadV3Destination.Settings }
    Column(
        modifier = Modifier
            .width(ThreadV3Layout.railWidth)
            .fillMaxHeight()
            .background(ThreadV3Theme.colors.surface)
            .testTag(ThreadV3ShellTestTags.Rail)
            .padding(horizontal = spacing.s8, vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        main.forEach { item ->
            RailItem(
                destination = item,
                selected = item == destination,
                unread = unreadBadges[item] ?: 0,
                onClick = { onDestinationChange(item) },
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        RailItem(
            destination = ThreadV3Destination.Settings,
            selected = destination == ThreadV3Destination.Settings,
            unread = unreadBadges[ThreadV3Destination.Settings] ?: 0,
            onClick = { onDestinationChange(ThreadV3Destination.Settings) },
        )
    }
}

@Composable
private fun RailItem(
    destination: ThreadV3Destination,
    selected: Boolean,
    unread: Int,
    onClick: () -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val radii = ThreadV3Theme.radius
    val motion = ThreadV3Theme.motion
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.v3Hovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "v3-rail-item-background",
    )
    Box(
        modifier = Modifier
            .size(ThreadV3Layout.railItem)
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
            .testTag(ThreadV3ShellTestTags.railItem(destination)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Box(
                modifier = Modifier.size(ThreadV3Layout.railIcon),
                contentAlignment = Alignment.Center,
            ) {
                V3Icon(
                    name = destination.icon,
                    size = ThreadV3Layout.railIcon,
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
                    .offset(x = (-2).dp, y = 2.dp),
            )
        }
    }
}

@Composable
private fun DestinationBottomBar(
    destination: ThreadV3Destination,
    onDestinationChange: (ThreadV3Destination) -> Unit,
    unreadBadges: Map<ThreadV3Destination, Int>,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .testTag(ThreadV3ShellTestTags.BottomBar)
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThreadV3Destination.entries.forEach { item ->
            val selected = item == destination
            val unread = unreadBadges[item] ?: 0
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    V3IconButton(
                        contentDescription = item.label,
                        onClick = { onDestinationChange(item) },
                        variant = V3IconButtonVariant.Plain,
                        size = V3IconButtonSize.Small,
                    ) {
                        V3Icon(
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
    }
}

/** Unread count badge: accent fill, onAccent label, tabular figures (contract §2). */
@Composable
private fun RailBadge(count: Int, modifier: Modifier = Modifier) {
    val colors = ThreadV3Theme.colors
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(colors.accent)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        BasicText(
            text = if (count > 99) "99+" else count.toString(),
            style = ThreadV3Theme.typography.label.copy(
                color = colors.onAccent,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}
