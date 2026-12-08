package ai.saniou.thread.v3.app

import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.tokens.ThreadV3AccentSeed
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.coreui.v3.tokens.ThreadV3ThemeMode
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v3.pages.channels.ThreadV3ChannelsPage
import ai.saniou.thread.v3.pages.feed.ThreadV3FeedPage
import ai.saniou.thread.v3.shell.ThreadV3Destination
import ai.saniou.thread.v3.shell.ThreadV3Shell
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The v3 pilot behind `--ui=v3`: the real forum workspace.
 *
 * The shell owns the window frame and the destination rail; Channels and Feed are the two
 * destinations wired to real data. Every other destination renders an honest "not migrated
 * yet" state with a real way back, never placeholder rows or invented counts.
 *
 * @param unreadBadges real per-destination counts; the desktop host supplies the inbox
 * unread total, and an empty map simply paints no badge.
 */
@Composable
fun ThreadV3Pilot(
    channelDependencies: ChannelDependenciesV2,
    threadDependencies: ThreadDependenciesV2,
    feedDependencies: FeedDependenciesV2,
    modifier: Modifier = Modifier,
    mode: ThreadV3ThemeMode = ThreadV3ThemeMode.Paper,
    accent: ThreadV3AccentSeed = mode.defaultAccent,
    reducedMotion: Boolean = false,
    unreadBadges: Map<ThreadV3Destination, Int> = emptyMap(),
    titleBarModifier: Modifier = Modifier,
    windowControls: (@Composable RowScope.() -> Unit)? = null,
) {
    var destination by remember { mutableStateOf(ThreadV3Destination.Channels) }
    ThreadV3Theme(mode = mode, accent = accent, reducedMotion = reducedMotion) {
        ThreadV3Shell(
            destination = destination,
            onDestinationChange = { next -> destination = next },
            unreadBadges = unreadBadges,
            titleBarModifier = titleBarModifier,
            windowControls = windowControls,
            modifier = modifier,
        ) { shellClass ->
            when (destination) {
                ThreadV3Destination.Channels -> ThreadV3ChannelsPage(
                    channelDependencies = channelDependencies,
                    threadDependencies = threadDependencies,
                    shellClass = shellClass,
                )

                ThreadV3Destination.Feed -> ThreadV3FeedPage(
                    feedDependencies = feedDependencies,
                    threadDependencies = threadDependencies,
                    shellClass = shellClass,
                )

                else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    V3Empty(
                        title = "还没迁移到 v3",
                        message = "v3 试点接入了板块与信息流；${destination.label} 仍由 v2 提供，" +
                            "这里不显示占位数据。",
                        actionLabel = "回到板块",
                        onAction = { destination = ThreadV3Destination.Channels },
                    )
                }
            }
        }
    }
}
