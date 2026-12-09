package ai.saniou.thread.ui.shell

import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
enum class ThreadDestination(val label: String, val icon: ThreadIconName) {
    Home(label = "首页", icon = ThreadIconName.Home),
    Channels(label = "板块", icon = ThreadIconName.Channels),
    Feed(label = "信息流", icon = ThreadIconName.Feed),
    Library(label = "书架", icon = ThreadIconName.Library),
    Inbox(label = "消息", icon = ThreadIconName.Inbox),
    Chat(label = "聊天", icon = ThreadIconName.Chat),
    Settings(label = "设置", icon = ThreadIconName.Settings),
}

/** How many columns the Channels workspace may use at the current window width. */
enum class ThreadPaneCount { One, Two, Three }

/**
 * Window classes of contract §1, resolved once by the shell.
 *
 * Pages receive this instead of measuring the window again, so the bottom navigation and
 * the Channels pane count can never disagree. The rail is 72dp at every width (m28171
 * board), so it carries no per-class geometry.
 */
enum class ThreadShellClass(val bottomNavigation: Boolean, val panes: ThreadPaneCount) {
    Compact(bottomNavigation = true, panes = ThreadPaneCount.One),
    Medium(bottomNavigation = false, panes = ThreadPaneCount.Two),
    Regular(bottomNavigation = false, panes = ThreadPaneCount.Three),
    Wide(bottomNavigation = false, panes = ThreadPaneCount.Three),
}

/** Contract §1 breakpoints, measured on the window width. */
fun classifyThreadShell(width: Dp): ThreadShellClass = when {
    width < ThreadLayout.breakpointTwoPane -> ThreadShellClass.Compact
    width < ThreadLayout.breakpointThreePane -> ThreadShellClass.Medium
    width < ThreadLayout.breakpointWideRail -> ThreadShellClass.Regular
    else -> ThreadShellClass.Wide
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
fun ThreadShell(
    destination: ThreadDestination,
    onDestinationChange: (ThreadDestination) -> Unit,
    modifier: Modifier = Modifier,
    unreadBadges: Map<ThreadDestination, Int> = emptyMap(),
    appName: String = "Thread",
    titleBarModifier: Modifier = Modifier,
    windowActions: ThreadWindowActions? = null,
    windowControls: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable (ThreadShellClass) -> Unit,
) {
    val colors = ThreadTheme.colors
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceSunken)
            .testTag(ThreadShellTestTags.Shell),
    ) {
        val shellClass = classifyThreadShell(maxWidth)
        val windowShape = RoundedCornerShape(ThreadLayout.paneRadius)
        Column(modifier = Modifier.fillMaxSize()) {
            TitleBar(
                appName = appName,
                modifier = titleBarModifier,
                windowActions = windowActions,
                windowControls = windowControls,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(colors.surfaceSunken)
                    .padding(ThreadLayout.canvasInset),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(
                            elevation = ThreadLayout.windowShadow,
                            shape = windowShape,
                            ambientColor = colors.shadow,
                            spotColor = colors.shadow,
                        )
                        .clip(windowShape)
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.hairline, windowShape)
                        .testTag(ThreadShellTestTags.Window),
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
object ThreadShellTestTags {
    const val Shell: String = "thread-shell"
    const val TitleBar: String = "thread-title-bar"
    const val Window: String = "thread-window"
    const val Rail: String = "thread-rail"
    const val BottomBar: String = "thread-bottom-bar"

    fun railItem(destination: ThreadDestination): String = "thread-rail-item-${destination.name}"
}

/** 1dp hairline between the rail and the first column (contract §1). */
@Composable
internal fun VerticalHairline() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ThreadTheme.colors.hairline),
    )
}

/** 1dp hairline between stacked regions of the window. */
@Composable
internal fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ThreadTheme.colors.hairline),
    )
}

@Composable
private fun TitleBar(
    appName: String,
    modifier: Modifier,
    windowActions: ThreadWindowActions?,
    windowControls: (@Composable RowScope.() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ThreadLayout.titleBarHeight)
            .background(colors.surfaceSunken)
            .testTag(ThreadShellTestTags.TitleBar)
            .padding(horizontal = spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        WindowDots(actions = windowActions)
        BasicText(
            text = appName,
            style = typography.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
    destination: ThreadDestination,
    onDestinationChange: (ThreadDestination) -> Unit,
    unreadBadges: Map<ThreadDestination, Int>,
) {
    val spacing = ThreadTheme.spacing
    val main = ThreadDestination.entries.filter { it != ThreadDestination.Settings }
    Column(
        modifier = Modifier
            .width(ThreadLayout.railWidth)
            .fillMaxHeight()
            .background(ThreadTheme.colors.surface)
            .testTag(ThreadShellTestTags.Rail)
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
            destination = ThreadDestination.Settings,
            selected = destination == ThreadDestination.Settings,
            unread = unreadBadges[ThreadDestination.Settings] ?: 0,
            onClick = { onDestinationChange(ThreadDestination.Settings) },
        )
    }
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
            .size(ThreadLayout.railItem)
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
                    .offset(x = (-2).dp, y = 2.dp),
            )
        }
    }
}

@Composable
private fun DestinationBottomBar(
    destination: ThreadDestination,
    onDestinationChange: (ThreadDestination) -> Unit,
    unreadBadges: Map<ThreadDestination, Int>,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .testTag(ThreadShellTestTags.BottomBar)
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThreadDestination.entries.forEach { item ->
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


/** Close / minimize / maximize hooks for the traffic-light dots. */
class ThreadWindowActions(
    val close: () -> Unit,
    val minimize: () -> Unit = {},
    val maximize: () -> Unit = {},
)

/** Three 12dp dots at the left of the title bar, in the board's order. */
@Composable
private fun WindowDots(actions: ThreadWindowActions?) {
    val spacing = ThreadTheme.spacing
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
        listOf(
            Color(0xFFFF5F57) to (actions?.close),
            Color(0xFFFEBC2E) to (actions?.minimize),
            Color(0xFF28C840) to (actions?.maximize),
        ).forEach { (color, action) ->
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (action != null) {
                            Modifier.clickable(onClick = action)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}
