package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.model.inbox.InboxEvent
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
import ai.saniou.thread.ui.pages.channels.PendingTopicOpen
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
import ai.saniou.thread.ui.pages.settings.threadAccountSecurityOpener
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler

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
    // Which account the profile surface opens; null falls back to the first signed-in one.
    var profileSourceId by remember { mutableStateOf<String?>(null) }
    // A topic another destination asked to open. Channels owns the reader, so the request
    // rides through this one state slot and is cleared by the page after it is applied.
    var pendingTopic by remember { mutableStateOf<PendingTopicOpen?>(null) }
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
                onOpenChannel = { _, _ -> surface = null; destination = ThreadDestination.Channels },
                onCancel = { surface = null },
            )
        }
    }
    // The settings page's browser entry and account-security callback both resolve sources
    // through the same repository; the security URL rule itself lives in `ui/pages/settings`.
    val settingsUriHandler = LocalUriHandler.current
    val settingsSources = sourceRepository
    val settings = remember(
        settingsDependencies,
        loginDependencies,
        sourcesDependencies,
        search,
        profileLoader,
        settingsSources,
        settingsUriHandler,
    ) {
        ThreadSettingsDependencies(
            appearanceRepository = settingsDependencies.appearanceRepository,
            settingsRepository = settingsDependencies.settingsRepository,
            accountRepository = settingsDependencies.accountRepository,
            sources = settingsSources?.getAvailableSources(),
            onOpenLogin = loginDependencies?.let { { surface = WorkspaceSurface.Login } },
            onOpenSources = sourcesDependencies?.let { { surface = WorkspaceSurface.Sources } },
            onOpenProfile = profileLoader?.let {
                {
                    // TODO(settings-row): pass the clicked account's sourceId here once
                    // ThreadSettingsDependencies.onOpenProfile carries it.
                    profileSourceId = null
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
    val inboxDependencies = remember(inboxRepository, inboxPagingRepository) {
        ThreadInboxDependencies(
            inboxRepository = inboxRepository,
            inboxPagingRepository = inboxPagingRepository,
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
                    pendingOpen = pendingTopic,
                    onPendingConsumed = { pendingTopic = null },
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
                            ProfileSurface(loader, profileSourceId, onClose = { surface = null })
                        }
                    }
                }
            }
        }
        }
    }
}

private enum class WorkspaceSurface { Login, Sources, Search, Profile }

/**
 * A pending open is built only from ids the origin actually carried.
 *
 * A blank source/topic id is treated as "not routable" rather than replaced with a
 * default: the old behaviour of switching to Channels was exactly what a fabricated
 * target would look like, and it left the reader on an unrelated topic.
 */
private fun pendingTopicOpenOrNull(
    sourceId: String,
    channelId: String?,
    topicId: String,
): PendingTopicOpen? {
    if (sourceId.isBlank() || topicId.isBlank()) return null
    return PendingTopicOpen(
        sourceId = sourceId,
        channelId = channelId?.takeIf { it.isNotBlank() },
        topicId = topicId,
    )
}

/**
 * Maps an inbox row to a forum topic, or null for kinds this workspace cannot open.
 *
 * A `COMMENT` reference names its parent topic in `parentId` but carries no board; the
 * reader opens the topic root. `ARTICLE`, `SOCIAL_POST` and `EXTERNAL_URL` are not forum
 * topics and are deliberately left to their own surfaces.
 */
private fun inboxPendingTarget(event: InboxEvent): PendingTopicOpen? {
    val reference = event.reference ?: return null
    val sourceId = reference.sourceId ?: event.sourceId
    return when (reference.kind) {
        ContentReferenceKind.TOPIC -> pendingTopicOpenOrNull(
            sourceId = sourceId,
            channelId = null,
            topicId = reference.id,
        )

        ContentReferenceKind.COMMENT -> pendingTopicOpenOrNull(
            sourceId = sourceId,
            channelId = null,
            topicId = reference.parentId ?: return null,
        )

        else -> null
    }
}

/**
 * Maps one history row to a forum topic.
 *
 * A post carries its board, so the Channels page can select that board and load its
 * topics. A local reply carries only source + topic; its `floor` is not carried because
 * `ThreadReaderHost` exposes no `JumpToFloor` entry, so it opens the topic root. An article
 * is not a forum topic and stays in the shelf.
 */
private fun historyPendingTarget(item: HistoryItem): PendingTopicOpen? = when (item) {
    is HistoryPost -> pendingTopicOpenOrNull(
        sourceId = item.post.sourceId,
        channelId = item.post.channelId,
        topicId = item.post.id,
    )

    is HistoryReply -> pendingTopicOpenOrNull(
        sourceId = item.sourceId,
        channelId = null,
        topicId = item.topicId,
    )

    else -> null
}

/**
 * Loads the signed-in profile in a coroutine and paints the page once the read settles.
 *
 * The surface owns the three pieces of profile state: the dependency snapshot, the retry
 * counter, and the follow toggle. Nothing is painted from a placeholder — while the read
 * runs the page says so, and a failed read offers the server's message plus 重试. 关注 is
 * wired only when the loader proved a relation target and the follow state; otherwise the
 * page keeps the action hidden.
 */
@Composable
private fun ProfileSurface(
    loader: ThreadProfileLoader,
    sourceId: String?,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var attempt by remember(sourceId) { mutableStateOf(0) }
    var followOverride by remember(sourceId) { mutableStateOf<Boolean?>(null) }
    var followBusy by remember(sourceId) { mutableStateOf(false) }
    var followError by remember(sourceId) { mutableStateOf<String?>(null) }
    val dependencies by androidx.compose.runtime.produceState<ThreadProfileDependencies?>(
        null,
        loader,
        sourceId,
        attempt,
    ) {
        value = loader.load(sourceId)
    }
    val loaded = dependencies
    if (loaded == null) {
        ThreadProfilePage(
            dependencies = ThreadProfileDependencies(isLoading = true, onClose = onClose),
        )
        return
    }

    val target = loaded.followTarget
    val profile = loaded.profile
    val isFollowing = followOverride ?: profile?.isFollowed
    val onFollow: (() -> Unit)? = if (target == null) {
        null
    } else {
        {
            if (!followBusy) {
                followBusy = true
                scope.launch {
                    val next = !(followOverride ?: target.isFollowing)
                    loader.setFollow(target, next)
                        .onSuccess {
                            followOverride = next
                            followError = null
                        }
                        .onFailure { failure ->
                            followError = failure.message?.takeIf { it.isNotBlank() }
                                ?: "关注操作失败"
                        }
                    followBusy = false
                }
            }
        }
    }
    ThreadProfilePage(
        dependencies = loaded.copy(
            profile = profile?.copy(isFollowed = isFollowing),
            isLoading = false,
            followBusy = followBusy,
            followError = followError,
            onFollow = onFollow,
            onRetry = { attempt += 1 },
            onClose = onClose,
        ),
    )
}
