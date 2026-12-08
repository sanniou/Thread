package ai.saniou.thread.v3.shell

import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3Row
import ai.saniou.coreui.v3.primitives.V3RowVariant
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The seven destinations of contract §1, in rail order. */
enum class ThreadV3Destination(val label: String, val glyph: String) {
    Home(label = "首页", glyph = "⌂"),
    Channels(label = "板块", glyph = "#"),
    Feed(label = "信息流", glyph = "≡"),
    Library(label = "书架", glyph = "▤"),
    Inbox(label = "消息", glyph = "✉"),
    Chat(label = "聊天", glyph = "◍"),
    Settings(label = "设置", glyph = "⚙"),
}

/** How many columns the Channels workspace may use at the current window width. */
enum class ThreadV3PaneCount { One, Two, Three }

/**
 * Window classes of contract §1, resolved once by the shell.
 *
 * Pages receive this instead of measuring the window again, so the rail width, the
 * bottom navigation and the Channels pane count can never disagree.
 */
enum class ThreadV3ShellClass(val railWidth: Dp, val bottomNavigation: Boolean, val panes: ThreadV3PaneCount) {
    Compact(railWidth = ThreadV3Layout.railCompact, bottomNavigation = true, panes = ThreadV3PaneCount.One),
    Medium(railWidth = ThreadV3Layout.railCompact, bottomNavigation = false, panes = ThreadV3PaneCount.Two),
    Regular(railWidth = ThreadV3Layout.railCompact, bottomNavigation = false, panes = ThreadV3PaneCount.Three),
    Wide(railWidth = ThreadV3Layout.railWide, bottomNavigation = false, panes = ThreadV3PaneCount.Three),
    ;

    /** True when the rail shows destination labels instead of glyphs only. */
    val labelledRail: Boolean get() = this == Wide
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
 * 44dp title bar (drag area + the window-control slot the desktop host fills), then the
 * destination rail and the content slot. Contract §1 breakpoints are resolved here and
 * handed to [content], so a page never measures the window on its own.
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
            .background(colors.surface)
            .testTag(ThreadV3ShellTestTags.Shell),
    ) {
        val shellClass = classifyThreadV3Shell(maxWidth)
        Column(modifier = Modifier.fillMaxSize()) {
            TitleBar(
                appName = appName,
                modifier = titleBarModifier,
                windowControls = windowControls,
            )
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (!shellClass.bottomNavigation) {
                    DestinationRail(
                        destination = destination,
                        onDestinationChange = onDestinationChange,
                        unreadBadges = unreadBadges,
                        shellClass = shellClass,
                    )
                    Box(modifier = Modifier.fillMaxHeight().width(1.dp).background(colors.hairline))
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) { content(shellClass) }
            }
            if (shellClass.bottomNavigation) {
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
                DestinationBottomBar(
                    destination = destination,
                    onDestinationChange = onDestinationChange,
                    unreadBadges = unreadBadges,
                )
            }
        }
    }
}

/** Test tags the pilot tests target; pixels are never asserted. */
object ThreadV3ShellTestTags {
    const val Shell: String = "v3-shell"
    const val TitleBar: String = "v3-title-bar"
    const val Rail: String = "v3-rail"
    const val BottomBar: String = "v3-bottom-bar"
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
            .background(colors.surfaceRaised)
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

@Composable
private fun DestinationRail(
    destination: ThreadV3Destination,
    onDestinationChange: (ThreadV3Destination) -> Unit,
    unreadBadges: Map<ThreadV3Destination, Int>,
    shellClass: ThreadV3ShellClass,
) {
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier
            .width(shellClass.railWidth)
            .fillMaxHeight()
            .background(ThreadV3Theme.colors.surfaceRaised)
            .testTag(ThreadV3ShellTestTags.Rail)
            .padding(vertical = spacing.s8, horizontal = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadV3Destination.entries.forEach { item ->
            val unread = unreadBadges[item] ?: 0
            if (shellClass.labelledRail) {
                RailLabelItem(
                    destination = item,
                    selected = item == destination,
                    unread = unread,
                    onClick = { onDestinationChange(item) },
                )
            } else {
                RailIconItem(
                    destination = item,
                    selected = item == destination,
                    unread = unread,
                    onClick = { onDestinationChange(item) },
                )
            }
        }
    }
}

@Composable
private fun RailLabelItem(
    destination: ThreadV3Destination,
    selected: Boolean,
    unread: Int,
    onClick: () -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    V3Row(
        title = destination.label,
        variant = V3RowVariant.Setting,
        selected = selected,
        onClick = onClick,
        leading = {
            BasicText(
                text = destination.glyph,
                style = typography.heading.copy(
                    color = if (selected) colors.accent else colors.inkSecondary,
                ),
            )
        },
        trailing = if (unread > 0) {
            { RailBadge(count = unread) }
        } else {
            null
        },
    )
}

@Composable
private fun RailIconItem(
    destination: ThreadV3Destination,
    selected: Boolean,
    unread: Int,
    onClick: () -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val radii = ThreadV3Theme.radius
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(radii.sm))
                .background(if (selected) colors.selection else Color.Transparent),
        ) {
            V3IconButton(
                contentDescription = destination.label,
                onClick = onClick,
                variant = V3IconButtonVariant.Plain,
                size = V3IconButtonSize.Medium,
            ) {
                BasicText(
                    text = destination.glyph,
                    style = ThreadV3Theme.typography.heading.copy(
                        color = if (selected) colors.accent else colors.inkSecondary,
                    ),
                )
            }
        }
        if (unread > 0) {
            RailBadge(
                count = unread,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-8).dp, y = 4.dp),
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
                        BasicText(
                            text = item.glyph,
                            style = typography.bodyStrong.copy(
                                color = if (selected) colors.accent else colors.inkSecondary,
                            ),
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
