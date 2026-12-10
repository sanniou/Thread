package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.ui.app.ThreadWorkspace
import ai.saniou.thread.ui.pages.channels.ThreadChannelsPaneWidths
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.shell.ThreadDestination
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
internal fun WorkspaceTestHost(
    channelDependencies: ChannelDependencies,
    threadDependencies: ThreadDependencies = WorkspaceThreadDependencies(),
    feedDependencies: FeedDependencies? = null,
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    settingsDependencies: ThreadSettingsDependencies? = null,
    historyRepository: ai.saniou.thread.domain.repository.HistoryRepository =
        remember { WorkspaceHistoryRepository() }.let { it },
    inboxRepository: ai.saniou.thread.domain.repository.InboxRepository =
        remember { WorkspaceInboxRepository() }.let { it },
    inboxPagingRepository: ai.saniou.thread.domain.repository.InboxPagingRepository =
        remember { WorkspaceInboxPagingRepository() }.let { it },
    readLaterRepository: ai.saniou.thread.domain.repository.ReadLaterRepository =
        remember { WorkspaceReadLaterRepository() }.let { it },
    chatConnectors: List<ai.saniou.thread.ui.pages.chat.SourceChatConnector> = emptyList(),
    sourceRepository: ai.saniou.thread.domain.repository.SourceRepository? = null,
    profileLoader: ai.saniou.thread.ui.pages.profile.ThreadProfileLoader? = null,
    unreadBadges: Map<ThreadDestination, Int> = emptyMap(),
    initialDestination: ThreadDestination = ThreadDestination.Channels,
    searchDependencies: ThreadSearchDependencies = remember { ThreadSearchDependencies() },
    channelsPaneWidths: ThreadChannelsPaneWidths = ThreadChannelsPaneWidths(),
    onChannelsPaneWidthsChange: (ThreadChannelsPaneWidths) -> Unit = {},
    /** Persisted rebinds, so a test can prove the workspace dispatches through them. */
    shortcutOverrides: Map<String, String> = emptyMap(),
    onNewWindow: (() -> Unit)? = null,
    /** ⌘T target; a screenshot host with no theme document leaves it unhandled. */
    onCycleTheme: (() -> Unit)? = null,
) {
    val feeds = feedDependencies ?: remember { WorkspaceFeedDependencies() }
    val settings = settingsDependencies
        ?: remember {
            ThreadSettingsDependencies(
                appearanceRepository = WorkspaceAppearanceRepository(),
                settingsRepository = WorkspaceSettingsRepository(),
                accountRepository = WorkspaceAccountRepository(),
            )
        }
    Box(modifier = Modifier.fillMaxSize()) {
        ThreadWorkspace(
            channelDependencies = channelDependencies,
            threadDependencies = threadDependencies,
            feedDependencies = feeds,
            settingsDependencies = settings,
            searchDependencies = searchDependencies,
            historyRepository = historyRepository,
            inboxRepository = inboxRepository,
            inboxPagingRepository = inboxPagingRepository,
            readLaterRepository = readLaterRepository,
            postDraftRepository = remember { WorkspaceDraftRepository() },
            chatConnectors = chatConnectors,
            sourceRepository = sourceRepository,
            profileLoader = profileLoader,
            initialDestination = initialDestination,
            mode = mode,
            reducedMotion = true,
            unreadBadges = unreadBadges,
            channelsPaneWidths = channelsPaneWidths,
            onChannelsPaneWidthsChange = onChannelsPaneWidthsChange,
            shortcutOverrides = shortcutOverrides,
            onNewWindow = onNewWindow,
            onCycleTheme = onCycleTheme,
        )
    }
}
