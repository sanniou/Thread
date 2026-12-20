package ai.saniou.thread.ui.shell

import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.settings.NavigationLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The destinations of contract §1. The five primary ones are the board's rail. */
enum class ThreadDestination(val label: String, val icon: ThreadIconName) {
    Home(label = "首页", icon = ThreadIconName.Home),
    Channels(label = "版块", icon = ThreadIconName.Channels),
    Feed(label = "动态", icon = ThreadIconName.Feed),
    Library(label = "收藏", icon = ThreadIconName.Library),
    Inbox(label = "消息", icon = ThreadIconName.Inbox),
    Chat(label = "聊天", icon = ThreadIconName.Chat),
    Settings(label = "设置", icon = ThreadIconName.Settings),
    ;

    companion object {
        /** The five primary destinations ⌘1–⌘5 address, in the rail's authored order. */
        val primaryShortcutDestinations: List<ThreadDestination> = listOf(
            Home,
            Channels,
            Feed,
            Library,
            Inbox,
        )

        /**
         * The primary destinations in the reader's persisted order.
         *
         * `AppearancePreferences.navOrder` stores the stable ids of the old
         * `WorkbenchDestination` (`home`, `channels`, …); this enum shares those
         * names, so the same list orders the rail. Unknown ids are dropped and
         * missing ones are appended, so a retired id can never hide a destination.
         */
        fun orderedPrimary(order: List<String>): List<ThreadDestination> {
            val chosen = order.mapNotNull { id ->
                primaryShortcutDestinations.firstOrNull { it.name.equals(id, ignoreCase = true) }
            }.distinct()
            return chosen + primaryShortcutDestinations.filterNot { it in chosen }
        }
    }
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
 * The window frame.
 *
 * The workspace is one 14dp rounded `surfaceRaised` window floating 12dp inside the
 * `surfaceSunken` canvas. The brand row and the three traffic lights are drawn *inside*
 * that card's top-left, so there is no second title strip or extra rounded edge. Inside
 * the window the 72dp destination rail and the page's columns are continuous, divided by
 * 1dp hairlines — never separate pane cards.
 *
 * [titleBarModifier] is applied to the card's brand row: the desktop entry passes the drag
 * handler there, a test passes nothing. Window controls live in that row, not in a
 * duplicate icon strip on the right.
 */
@Composable
fun ThreadShell(
    destination: ThreadDestination,
    onDestinationChange: (ThreadDestination) -> Unit,
    modifier: Modifier = Modifier,
    unreadBadges: Map<ThreadDestination, Int> = emptyMap(),
    appName: String = "Thread",
    accountName: String = "Thread",
    titleBarModifier: Modifier = Modifier,
    windowActions: ThreadWindowActions? = null,
    /** 外观 ▸ 导航布局: AUTO follows the window class, the other two force one bar. */
    navLayout: NavigationLayout = NavigationLayout.AUTO,
    /** 外观 ▸ 导航顺序: the primary destinations in the reader's order. */
    primaryDestinations: List<ThreadDestination> = ThreadDestination.primaryShortcutDestinations,
    /** Optional strip under the title bar (the offline banner); null paints nothing. */
    banner: (@Composable () -> Unit)? = null,
    content: @Composable (ThreadShellClass) -> Unit,
) {
    val colors = ThreadTheme.colors
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(ThreadShellTestTags.Shell),
    ) {
        val shellClass = classifyThreadShell(maxWidth)
        val bottomNavigation = when (navLayout) {
            NavigationLayout.AUTO -> shellClass.bottomNavigation
            NavigationLayout.RAIL -> false
            NavigationLayout.BOTTOM_BAR -> true
        }
        val windowShape = RoundedCornerShape(ThreadLayout.paneRadius)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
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
                WindowBrandRow(
                    appName = appName,
                    modifier = titleBarModifier,
                    windowActions = windowActions,
                )
                HorizontalHairline()
                banner?.invoke()
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (!bottomNavigation) {
                        DestinationRail(
                            destination = destination,
                            onDestinationChange = onDestinationChange,
                            unreadBadges = unreadBadges,
                            accountName = accountName,
                            destinations = primaryDestinations,
                        )
                        VerticalHairline()
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { content(shellClass) }
                }
                if (bottomNavigation) {
                    HorizontalHairline()
                    DestinationBottomBar(
                        destination = destination,
                        onDestinationChange = onDestinationChange,
                        unreadBadges = unreadBadges,
                        accountName = accountName,
                        destinations = primaryDestinations,
                    )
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
    const val AccountButton: String = "thread-rail-account"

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
