package ai.saniou.thread.v3.pilot

import ai.saniou.coreui.v3.tokens.ThreadV3ThemeMode
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v3.app.ThreadV3Pilot
import ai.saniou.thread.v3.shell.ThreadV3Destination
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Test host: the real pilot filling the test window. Motion is reduced so the skeleton
 * shimmer never keeps the test clock busy; the window size is set by the harness
 * (`runDesktopComposeUiTest(width = 1440, height = 900)` resolves the wide shell class).
 */
@Composable
internal fun V3PilotTestHost(
    channelDependencies: ChannelDependenciesV2,
    threadDependencies: ThreadDependenciesV2 = V3PilotThreadDependencies(),
    mode: ThreadV3ThemeMode = ThreadV3ThemeMode.Paper,
    unreadBadges: Map<ThreadV3Destination, Int> = emptyMap(),
) {
    Box(modifier = Modifier.fillMaxSize()) {
        ThreadV3Pilot(
            channelDependencies = channelDependencies,
            threadDependencies = threadDependencies,
            mode = mode,
            reducedMotion = true,
            unreadBadges = unreadBadges,
        )
    }
}
