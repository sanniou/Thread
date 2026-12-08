package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.ui.pages.channels.ThreadChannelsPage
import ai.saniou.thread.ui.pages.chat.SourceChatConnector
import ai.saniou.thread.ui.pages.chat.ThreadChatDependencies
import ai.saniou.thread.ui.pages.chat.ThreadChatPage
import ai.saniou.thread.ui.pages.feed.ThreadFeedPage
import ai.saniou.thread.ui.pages.home.ThreadHomeDependencies
import ai.saniou.thread.ui.pages.home.ThreadHomePage
import ai.saniou.thread.ui.pages.library.ThreadLibraryDependencies
import ai.saniou.thread.ui.pages.inbox.ThreadInboxDependencies
import ai.saniou.thread.ui.pages.inbox.ThreadInboxPage
import ai.saniou.thread.ui.pages.library.ThreadLibraryPage
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShell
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
 * The thread pilot behind `--ui=thread`: the real forum workspace.
 *
 * The shell owns the window frame and the destination rail. Destinations are filled in one
 * at a time; one that has not been built yet says so and offers a real way back rather than
 * painting placeholder rows.
 *
 * @param unreadBadges real per-destination counts; the desktop host supplies the inbox
 * unread total, and an empty map simply paints no badge.
 */
@Composable
fun ThreadWorkspace(
    channelDependencies: ChannelDependenciesV2,
    threadDependencies: ThreadDependenciesV2,
    feedDependencies: FeedDependenciesV2,
    settingsDependencies: ThreadSettingsDependencies,
    historyRepository: HistoryRepository,
    inboxRepository: InboxRepository,
    inboxPagingRepository: InboxPagingRepository,
    readLaterRepository: ReadLaterRepository,
    chatConnectors: List<SourceChatConnector>,
    initialDestination: ThreadDestination = ThreadDestination.Home,
    modifier: Modifier = Modifier,
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    accent: ThreadAccent = mode.defaultAccent,
    reducedMotion: Boolean = false,
    unreadBadges: Map<ThreadDestination, Int> = emptyMap(),
    titleBarModifier: Modifier = Modifier,
    windowControls: (@Composable RowScope.() -> Unit)? = null,
) {
    var destination by remember { mutableStateOf(initialDestination) }
    val chatDependencies = remember(chatConnectors) {
        ThreadChatDependencies(connectors = chatConnectors)
    }
    val inboxDependencies = remember(inboxRepository, inboxPagingRepository) {
        ThreadInboxDependencies(
            inboxRepository = inboxRepository,
            inboxPagingRepository = inboxPagingRepository,
        )
    }
    val libraryDependencies = remember(historyRepository, readLaterRepository) {
        ThreadLibraryDependencies(
            historyRepository = historyRepository,
            readLaterRepository = readLaterRepository,
        )
    }
    val homeDependencies = remember(historyRepository, inboxRepository) {
        ThreadHomeDependencies(
            historyRepository = historyRepository,
            inboxRepository = inboxRepository,
            onOpenDestination = { next -> destination = next },
        )
    }
    ThreadTheme(mode = mode, accent = accent, reducedMotion = reducedMotion) {
        ThreadShell(
            destination = destination,
            onDestinationChange = { next -> destination = next },
            unreadBadges = unreadBadges,
            titleBarModifier = titleBarModifier,
            windowControls = windowControls,
            modifier = modifier,
        ) { shellClass ->
            when (destination) {
                ThreadDestination.Home -> ThreadHomePage(dependencies = homeDependencies)

                ThreadDestination.Channels -> ThreadChannelsPage(
                    channelDependencies = channelDependencies,
                    threadDependencies = threadDependencies,
                    shellClass = shellClass,
                )

                ThreadDestination.Feed -> ThreadFeedPage(
                    feedDependencies = feedDependencies,
                    threadDependencies = threadDependencies,
                    shellClass = shellClass,
                )

                ThreadDestination.Library -> ThreadLibraryPage(dependencies = libraryDependencies)

                ThreadDestination.Inbox -> ThreadInboxPage(dependencies = inboxDependencies)

                ThreadDestination.Chat -> ThreadChatPage(dependencies = chatDependencies)

                ThreadDestination.Settings -> ThreadSettingsPage(
                    dependencies = settingsDependencies,
                )

                // Not built yet: say so instead of painting rows that do not exist.
                else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ThreadEmpty(
                        title = "${destination.label}还没做完",
                        message = "这里会按设计图显示${destination.label}，现在先不摆占位数据。",
                        actionLabel = "回到板块",
                        onAction = { destination = ThreadDestination.Channels },
                    )
                }
            }
        }
    }
}
