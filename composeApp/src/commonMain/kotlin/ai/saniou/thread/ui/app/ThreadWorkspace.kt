package ai.saniou.thread.ui.app

import ai.saniou.coreui.components.theme.ThreadComponentsTokens
import ai.saniou.coreui.design.primitives.ThreadToast
import ai.saniou.coreui.design.primitives.ThreadToastAction
import ai.saniou.coreui.design.primitives.ThreadToastMessage
import ai.saniou.coreui.design.primitives.ThreadToastTone
import ai.saniou.coreui.design.primitives.LocalThreadTextInputFocusTracker
import ai.saniou.coreui.design.primitives.rememberThreadTextInputFocusTracker
import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.ui.pages.channels.LocalThreadImageOpener
import ai.saniou.thread.ui.pages.channels.PendingTopicOpen
import ai.saniou.thread.ui.pages.channels.ThreadChannelsPage
import ai.saniou.thread.ui.pages.channels.ThreadChannelsPaneWidths
import ai.saniou.thread.ui.pages.channels.ThreadImageOpener
import ai.saniou.thread.ui.pages.channels.ThreadImageViewerHost
import ai.saniou.thread.ui.pages.channels.ThreadImageViewerState
import ai.saniou.thread.ui.pages.chat.SourceChatConnector
import ai.saniou.thread.ui.pages.chat.ThreadChatDependencies
import ai.saniou.thread.ui.pages.account.ThreadLoginDependencies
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
import ai.saniou.thread.ui.pages.profile.ThreadModerationSupport
import ai.saniou.thread.ui.pages.profile.ThreadProfilePage
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import ai.saniou.thread.ui.pages.settings.threadAccountSecurityOpener
import ai.saniou.thread.ui.pages.sources.ThreadSourcesDependencies
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShell
import ai.saniou.thread.ui.shell.ThreadShellClass
import ai.saniou.thread.ui.shell.classifyThreadShell
import ai.saniou.thread.ui.shell.ThreadWindowActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

/**
 * The thread workspace: the real forum workspace.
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
    channelDependencies: ChannelDependencies,
    threadDependencies: ThreadDependencies,
    feedDependencies: FeedDependencies,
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
    channelsPaneWidths: ThreadChannelsPaneWidths = ThreadChannelsPaneWidths(),
    onChannelsPaneWidthsChange: (ThreadChannelsPaneWidths) -> Unit = {},
    /**
     * The reader's persisted chord overrides; the workspace dispatches through
     * [WorkbenchShortcuts.resolve] with them so a rebound chord really works.
     */
    shortcutOverrides: Map<String, String> = emptyMap(),
    /**
     * Opens a second product window. Desktop passes the real window factory; a target
     * without windows leaves it null and ⌘T is then not consumed.
     */
    onNewWindow: (() -> Unit)? = null,
) {
    var destination by remember { mutableStateOf(initialDestination) }
    var surface by remember { mutableStateOf<WorkspaceSurface?>(null) }
    // Which account the profile surface opens; null falls back to the first signed-in one.
    var profileSourceId by remember { mutableStateOf<String?>(null) }
    // A topic another destination asked to open. Channels owns the reader, so the request
    // rides through this one state slot and is cleared by the page after it is applied.
    var pendingTopic by remember { mutableStateOf<PendingTopicOpen?>(null) }
    // Workspace-level toast. It lives here, not in the login page: publishing a topic is a
    // workspace event, and its 「查看帖子 →」 has to route the reader like any other open.
    var toast by remember { mutableStateOf<ThreadToastMessage?>(null) }
    var toastId by remember { mutableStateOf(0L) }
    // One counter for every text field under the workspace: the key handler stands down
    // while it is non-zero, so `/` and `` ` `` stay characters instead of commands.
    val textInputFocus = rememberThreadTextInputFocusTracker()
    // Bumped by the refresh chord; every mounted page reloads itself through this key.
    var refreshTick by remember { mutableStateOf(0) }
    var pendingCompose by remember { mutableStateOf(false) }
    val imageViewer = remember { ThreadImageViewerState() }
    val imageOpener = remember(imageViewer) { ThreadImageOpener(imageViewer::open) }
    val search = remember(searchDependencies) {
        searchDependencies?.let { deps ->
            ThreadSearchDependencies(
                connectors = deps.connectors,
                sourceLabel = deps.sourceLabel,
                onOpenTopic = { sourceId, topic ->
                    pendingTopicOpenOrNull(
                        sourceId = sourceId,
                        channelId = topic.channelId,
                        topicId = topic.id,
                    )?.let { target ->
                        pendingTopic = target
                        destination = ThreadDestination.Channels
                    }
                    surface = null
                },
                onOpenComment = { sourceId, comment ->
                    // A comment reference names its parent topic but not the board; the
                    // reader can open the topic root from source + topic alone. No floor
                    // is carried because ThreadReaderHost exposes no JumpToFloor entry.
                    pendingTopicOpenOrNull(
                        sourceId = sourceId,
                        channelId = null,
                        topicId = comment.topicId,
                    )?.let { target ->
                        pendingTopic = target
                        destination = ThreadDestination.Channels
                    }
                    surface = null
                },
                onOpenUser = { _, _ -> surface = null },
                searchHistory = deps.searchHistory,
                onOpenChannel = { _, _ -> surface = null; destination = ThreadDestination.Channels },
                onCancel = { surface = null },
            )
        }
    }
    // The settings page's browser entry and account-security callback both resolve sources
    // through the same repository; the security URL rule itself lives in `ui/pages/settings`.
    val settingsUriHandler = LocalUriHandler.current
    val settingsSources = sourceRepository
    // The review queue is resolved asynchronously: the source capability and the profile
    // connector are both facts about the signed-in account, and neither is known synchronously.
    // Null keeps the 举报与审核 section out of the index entirely.
    val moderationSupport by androidx.compose.runtime.produceState<ThreadModerationSupport?>(
        null,
        profileLoader,
        refreshTick,
    ) {
        value = profileLoader?.moderationSupport()
    }
    val settings = remember(
        settingsDependencies,
        loginDependencies,
        sourcesDependencies,
        search,
        profileLoader,
        settingsSources,
        settingsUriHandler,
        moderationSupport,
    ) {
        ThreadSettingsDependencies(
            appearanceRepository = settingsDependencies.appearanceRepository,
            settingsRepository = settingsDependencies.settingsRepository,
            accountRepository = settingsDependencies.accountRepository,
            sources = settingsSources?.getAvailableSources(),
            moderation = moderationSupport,
            onOpenLogin = loginDependencies?.let { { surface = WorkspaceSurface.Login } },
            onOpenSources = sourcesDependencies?.let { { surface = WorkspaceSurface.Sources } },
            onOpenProfile = profileLoader?.let { _ -> 
                { sourceId ->
                    // The settings row names the account it was clicked on. Null (a host with
                    // no account id) stays null so the profile surface shows its honest
                    // choose-account state instead of guessing an account.
                    profileSourceId = sourceId
                    surface = WorkspaceSurface.Profile
                }
            },
            onOpenSearch = search?.let { { surface = WorkspaceSurface.Search } },
            onOpenAccountSecurity = settingsDependencies.onOpenAccountSecurity
                ?: threadAccountSecurityOpener(
                    sources = settingsSources,
                    openUri = settingsUriHandler::openUri,
                ),
        )
    }
    val chatDependencies = remember(chatConnectors) {
        ThreadChatDependencies(connectors = chatConnectors)
    }
    // The detail column names a source; the repository is the only place that knows the
    // user-facing name, and a null answer omits the line instead of printing the id.
    val inboxSourceLabel: ((String) -> String?)? = sourceRepository?.let { repository ->
        { sourceId -> repository.getSource(sourceId)?.name }
    }
    val inboxDependencies = remember(inboxRepository, inboxPagingRepository, inboxSourceLabel) {
        ThreadInboxDependencies(
            inboxRepository = inboxRepository,
            inboxPagingRepository = inboxPagingRepository,
            sourceLabel = inboxSourceLabel,
            onOpen = { event ->
                inboxPendingTarget(event)?.let { target ->
                    pendingTopic = target
                    destination = ThreadDestination.Channels
                }
            },
        )
    }
    val libraryDependencies = remember(historyRepository, readLaterRepository, postDraftRepository) {
        ThreadLibraryDependencies(
            historyRepository = historyRepository,
            readLaterRepository = readLaterRepository,
            postDraftRepository = postDraftRepository,
            onOpen = { item ->
                historyPendingTarget(item)?.let { target ->
                    pendingTopic = target
                    destination = ThreadDestination.Channels
                }
            },
        )
    }
    val homeDependencies = remember(historyRepository, inboxRepository, sourceRepository) {
        ThreadHomeDependencies(
            historyRepository = historyRepository,
            inboxRepository = inboxRepository,
            sourceRepository = sourceRepository,
            onOpenDestination = { next -> destination = next },
            onOpenSearch = if (search != null) {
                { surface = WorkspaceSurface.Search }
            } else {
                null
            },
            onOpenTopic = { topic ->
                pendingTopicOpenOrNull(
                    sourceId = topic.sourceId,
                    channelId = topic.channelId,
                    topicId = topic.id,
                )?.let { target ->
                    pendingTopic = target
                    destination = ThreadDestination.Channels
                }
            },
            onOpenChannel = { destination = ThreadDestination.Channels },
        )
    }
    ThreadTheme(mode = mode, accent = accent, reducedMotion = reducedMotion) {
        // Components hosted by a design page (popovers, menus, toasts) read the same
        // canonical palette instead of their static Paper default.
        ThreadComponentsTokens {
        // The tracker is provided, not merely remembered: the handler below and every field
        // under it must read the same counter, or a chord would fire while typing.
        CompositionLocalProvider(
            LocalThreadImageOpener provides imageOpener,
            LocalThreadTextInputFocusTracker provides textInputFocus,
        ) {
        // ONE preview handler for the whole product tree: it sees a chord before the page
        // below consumes it, reads the persisted overrides, and stands down while a text
        // field holds focus. The viewer, pages and sheets keep their own Esc handling
        // because this handler only claims Back when an overlay is actually open.
        val shortcutActions = ThreadWorkspaceShortcutActions(
            openSearch = {
                if (search != null) surface = WorkspaceSurface.Search
            },
            compose = {
                destination = ThreadDestination.Channels
                pendingCompose = true
            },
            refresh = { refreshTick += 1 },
            newWindow = onNewWindow,
            openSettings = {
                surface = null
                destination = ThreadDestination.Settings
            },
            closeOverlay = {
                val open = surface != null || imageViewer.items.isNotEmpty()
                if (open) {
                    if (imageViewer.items.isNotEmpty()) imageViewer.close() else surface = null
                }
                open
            },
        )
        // The handler must own keyboard focus for a preview to see any key: the pages are
        // scroll containers, not focus targets, so without this the root box never receives
        // an event and every chord would be dead. `focusable` is on the *root*, so a focused
        // field deeper in the tree still wins the event first (preview walks root -> leaf).
        val shortcutFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { shortcutFocus.requestFocus() } }
        // Navigating replaces the page, which drops the focused node with it. Take the keys
        // back for the new page — but never while a text field holds focus, or the caret
        // would jump out of the field the reader is typing in.
        LaunchedEffect(destination, surface) {
            if (!textInputFocus.isFocused) runCatching { shortcutFocus.requestFocus() }
        }
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .focusRequester(shortcutFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    handleThreadWorkspaceKey(
                        event = event,
                        textInputFocus = textInputFocus,
                        shortcutOverrides = shortcutOverrides,
                        actions = shortcutActions,
                    )
                },
        ) {
        val rootShellClass = classifyThreadShell(maxWidth)
        ThreadShell(
            destination = destination,
            onDestinationChange = { next -> destination = next },
            unreadBadges = unreadBadges,
            titleBarModifier = titleBarModifier,
            windowActions = windowActions,
            modifier = Modifier.fillMaxSize(),
        ) { shellClass ->
            when (destination) {
                ThreadDestination.Home -> ThreadHomePage(
                    dependencies = homeDependencies,
                    refreshRequest = refreshTick,
                )

                ThreadDestination.Channels -> ThreadChannelsPage(
                    channelDependencies = channelDependencies,
                    threadDependencies = threadDependencies,
                    shellClass = shellClass,
                    pendingOpen = pendingTopic,
                    onPendingConsumed = { pendingTopic = null },
                    composeRequest = pendingCompose,
                    onComposeRequestConsumed = { pendingCompose = false },
                    refreshRequest = refreshTick,
                    paneWidths = channelsPaneWidths,
                    onPaneWidthsChange = onChannelsPaneWidthsChange,
                    onOpenSearch = search?.let { { surface = WorkspaceSurface.Search } },
                    onTopicPublished = { published ->
                        // 「发布成功」 carries the server's own id; the action opens exactly
                        // that topic through the same pending-open route every list uses.
                        toastId += 1
                        toast = ThreadToastMessage(
                            text = "发布成功",
                            tone = ThreadToastTone.Success,
                            id = toastId,
                            action = ThreadToastAction("查看帖子 →") {
                                pendingTopicOpenOrNull(
                                    sourceId = published.sourceId,
                                    channelId = published.channelId,
                                    topicId = published.topicId,
                                )?.let { target ->
                                    pendingTopic = target
                                    destination = ThreadDestination.Channels
                                }
                            },
                        )
                    },
                )

                ThreadDestination.Feed -> ThreadFeedPage(
                    feedDependencies = feedDependencies,
                    threadDependencies = threadDependencies,
                    shellClass = shellClass,
                    refreshRequest = refreshTick,
                )

                ThreadDestination.Library -> ThreadLibraryPage(
                    dependencies = libraryDependencies,
                    refreshRequest = refreshTick,
                )

                ThreadDestination.Inbox -> ThreadInboxPage(
                    dependencies = inboxDependencies,
                    refreshRequest = refreshTick,
                )

                ThreadDestination.Chat -> ThreadChatPage(
                    dependencies = chatDependencies,
                    refreshRequest = refreshTick,
                )

                ThreadDestination.Settings -> ThreadSettingsPage(dependencies = settings)
            }
        }
        ThreadImageViewerHost(state = imageViewer)
        WorkspaceSurfaceStack(
            surface = surface,
            onDismiss = { surface = null },
            loginDependencies = loginDependencies,
            sourcesDependencies = sourcesDependencies,
            searchDependencies = search,
            profileLoader = profileLoader,
            profileSourceId = profileSourceId,
            onChooseProfileAccount = { chosen -> profileSourceId = chosen },
        )
        // The toast is the last layer of the workspace so it is never covered by a surface.
        // Desktop/medium put it over the workspace's bottom-left corner (24dp in); a compact
        // window centres it above the bottom navigation. Above the composer in both cases.
        ThreadToast(
            message = toast,
            onDismiss = { toast = null },
            alignment = toastAlignment(rootShellClass),
            modifier = Modifier
                .align(toastAlignment(rootShellClass))
                // ThreadToast already pads 24dp inside its own box, which is the desktop
                // offset from the window corner. A compact window has the bottom navigation
                // under the content, so the toast is lifted clear of it.
                .padding(
                    bottom = if (rootShellClass == ThreadShellClass.Compact) {
                        ThreadLayout.bottomBarHeight
                    } else {
                        0.dp
                    },
                ),
        )
        }
        }
        }
    }
}
