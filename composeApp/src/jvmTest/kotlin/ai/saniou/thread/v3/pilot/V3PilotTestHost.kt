package ai.saniou.thread.v3.pilot

import ai.saniou.coreui.v3.tokens.ThreadV3ThemeMode
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v3.app.ThreadV3Pilot
import ai.saniou.thread.v3.shell.ThreadV3Destination
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Test host: the real pilot filling the test window. Motion is reduced so the skeleton
 * shimmer never keeps the test clock busy; the window size is set by the harness
 * (`runDesktopComposeUiTest(width = 1440, height = 900)` resolves the wide shell class).
 *
 * [feedDependencies] defaults to a fresh port double, remembered so the feed store is not
 * rebuilt when the host recomposes; a test that asserts on feed calls passes its own instance.
 */
@Composable
internal fun V3PilotTestHost(
    channelDependencies: ChannelDependenciesV2,
    threadDependencies: ThreadDependenciesV2 = V3PilotThreadDependencies(),
    feedDependencies: FeedDependenciesV2? = null,
    mode: ThreadV3ThemeMode = ThreadV3ThemeMode.Paper,
    unreadBadges: Map<ThreadV3Destination, Int> = emptyMap(),
) {
    val feeds = feedDependencies ?: remember { V3PilotFeedDependencies() }
    Box(modifier = Modifier.fillMaxSize()) {
        ThreadV3Pilot(
            channelDependencies = channelDependencies,
            threadDependencies = threadDependencies,
            feedDependencies = feeds,
            mode = mode,
            reducedMotion = true,
            unreadBadges = unreadBadges,
        )
    }
}
