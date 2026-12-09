package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.ui.pages.channels.LocalThreadImageOpener
import ai.saniou.thread.ui.pages.channels.ThreadChannelsPage
import ai.saniou.thread.ui.pages.channels.ThreadImageOpener
import ai.saniou.thread.ui.pages.channels.ThreadImageViewerHost
import ai.saniou.thread.ui.pages.channels.ThreadImageViewerState
import ai.saniou.thread.ui.pages.chat.SourceChatConnector
import ai.saniou.thread.ui.pages.chat.ThreadChatDependencies
import ai.saniou.thread.ui.pages.account.ThreadLoginDependencies
import ai.saniou.thread.ui.pages.account.ThreadLoginPage
import ai.saniou.thread.ui.pages.chat.ThreadChatPage
import ai.saniou.thread.ui.pages.feed.ThreadFeedPage
import ai.saniou.thread.ui.pages.home.ThreadHomeDependencies
import ai.saniou.thread.ui.pages.home.ThreadHomePage
import ai.saniou.thread.ui.pages.library.ThreadLibraryDependencies
import ai.saniou.thread.ui.pages.inbox.ThreadInboxDependencies
import ai.saniou.thread.ui.pages.inbox.ThreadInboxPage
import ai.saniou.thread.ui.pages.library.ThreadLibraryPage
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.profile.ThreadProfileDependencies
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pages.profile.ThreadProfilePage
import ai.saniou.thread.ui.pages.search.ThreadSearchPage
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import ai.saniou.thread.ui.pages.sources.ThreadSourcesDependencies
import ai.saniou.thread.ui.pages.sources.ThreadSourcesPage
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShell
import ai.saniou.thread.ui.shell.ThreadWindowActions
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
    loginDependencies: ThreadLoginDependencies? = null,
    sourcesDependencies: ThreadSourcesDependencies? = null,
    searchDependencies: ThreadSearchDependencies? = null,
    profileLoader: ThreadProfileLoader? = null,
    historyRepository: HistoryRepository,
    inboxRepository: InboxRepository,
    inboxPagingRepository: InboxPagingRepository,
    readLaterRepository: ReadLaterRepository,
    postDraftRepository: PostDraftRepository? = null,
    sourceRepository: SourceRepository? = null,
    chatConnectors: List<SourceChatConnector>,
    initialDestination: ThreadDestination = ThreadDestination.Home,
    modifier: Modifier = Modifier,
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    accent: ThreadAccent = mode.defaultAccent,
    reducedMotion: Boolean = false,
    unreadBadges: Map<ThreadDestination, Int> = emptyMap(),
    titleBarModifier: Modifier = Modifier,
    windowActions: ThreadWindowActions? = null,
    windowControls: (@Composable RowScope.() -> Unit)? = null,
) {
    var destination by remember { mutableStateOf(initialDestination) }
    var surface by remember { mutableStateOf<WorkspaceSurface?>(null) }
    val imageViewer = remember { ThreadImageViewerState() }
    val imageOpener = remember(imageViewer) { ThreadImageOpener(imageViewer::open) }
    val search = remember(searchDependencies) {
        searchDependencies?.let { deps ->
            ThreadSearchDependencies(
                connectors = deps.connectors,
                sourceLabel = deps.sourceLabel,
                onOpenTopic = { _, _ -> surface = null; destination = ThreadDestination.Channels },
                onOpenComment = { _, _ -> surface = null; destination = ThreadDestination.Channels },
                onOpenUser = { _, _ -> surface = null },
                onOpenChannel = { _, _ -> surface = null; destination = ThreadDestination.Channels },
                onCancel = { surface = null },
            )
        }
    }
    val settings = remember(settingsDependencies, loginDependencies, sourcesDependencies, search, profileLoader) {
        ThreadSettingsDependencies(
            appearanceRepository = settingsDependencies.appearanceRepository,
            settingsRepository = settingsDependencies.settingsRepository,
            accountRepository = settingsDependencies.accountRepository,
            onOpenLogin = if (loginDependencies != null) {
                { surface = WorkspaceSurface.Login }
            } else {
                null
            },
            onOpenSources = if (sourcesDependencies != null) {
                { surface = WorkspaceSurface.Sources }
            } else {
                null
            },
            onOpenProfile = if (profileLoader != null) {
                { surface = WorkspaceSurface.Profile }
            } else {
                null
            },
            onOpenSearch = if (search != null) {
                { surface = WorkspaceSurface.Search }
            } else {
                null
            },
        )
    }
    val chatDependencies = remember(chatConnectors) {
        ThreadChatDependencies(connectors = chatConnectors)
    }
    val inboxDependencies = remember(inboxRepository, inboxPagingRepository) {
        ThreadInboxDependencies(
            inboxRepository = inboxRepository,
            inboxPagingRepository = inboxPagingRepository,
        )
    }
    val libraryDependencies = remember(historyRepository, readLaterRepository, postDraftRepository) {
        ThreadLibraryDependencies(
            historyRepository = historyRepository,
            readLaterRepository = readLaterRepository,
            postDraftRepository = postDraftRepository,
        )
    }
    val homeDependencies = remember(historyRepository, inboxRepository, sourceRepository) {
        ThreadHomeDependencies(
            historyRepository = historyRepository,
            inboxRepository = inboxRepository,
            sourceRepository = sourceRepository,
            onOpenDestination = { next -> destination = next },
        )
    }
    ThreadTheme(mode = mode, accent = accent, reducedMotion = reducedMotion) {
        CompositionLocalProvider(LocalThreadImageOpener provides imageOpener) {
        ThreadShell(
            destination = destination,
            onDestinationChange = { next -> destination = next },
            unreadBadges = unreadBadges,
            titleBarModifier = titleBarModifier,
            windowActions = windowActions,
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

                ThreadDestination.Settings -> ThreadSettingsPage(dependencies = settings)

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
        ThreadImageViewerHost(state = imageViewer)
        surface?.let { open ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ThreadTheme.colors.scrim.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { surface = null },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    when (open) {
                        WorkspaceSurface.Login -> loginDependencies?.let {
                            ThreadLoginPage(dependencies = it)
                        }

                        WorkspaceSurface.Sources -> sourcesDependencies?.let {
                            ThreadSourcesPage(dependencies = it)
                        }

                        WorkspaceSurface.Search -> search?.let {
                            ThreadSearchPage(dependencies = it)
                        }

                        WorkspaceSurface.Profile -> profileLoader?.let { loader ->
                            ProfileSurface(loader)
                        }
                    }
                }
            }
        }
        }
    }
}

private enum class WorkspaceSurface { Login, Sources, Search, Profile }

/** Loads the signed-in profile on first composition and paints the page once it lands. */
@Composable
private fun ProfileSurface(loader: ThreadProfileLoader) {
    val dependencies by androidx.compose.runtime.produceState<ThreadProfileDependencies?>(null) {
        value = loader.load()
    }
    dependencies?.let { ThreadProfilePage(dependencies = it) }
}
