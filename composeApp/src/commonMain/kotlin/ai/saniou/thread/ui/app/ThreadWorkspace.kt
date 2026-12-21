package ai.saniou.thread.ui.app

import ai.saniou.coreui.components.theme.ThreadComponentsTokens
import ai.saniou.coreui.design.primitives.ThreadToast
import ai.saniou.coreui.design.primitives.ThreadToastAction
import ai.saniou.coreui.design.primitives.ThreadToastMessage
import ai.saniou.coreui.design.primitives.ThreadToastSink
import ai.saniou.coreui.design.primitives.ThreadToastTone
import ai.saniou.coreui.design.primitives.LocalThreadTextInputFocusTracker
import ai.saniou.coreui.design.primitives.rememberThreadTextInputFocusTracker
import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.domain.repository.ConnectivityRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.LocalThreadTagOpener
import ai.saniou.thread.feature.feed.ThreadTagTarget
import ai.saniou.thread.feature.auth.AuthOnboardingDependencies
import ai.saniou.thread.feature.auth.AuthOnboardingEvent
import ai.saniou.thread.feature.auth.AuthOnboardingSheet
import ai.saniou.thread.feature.auth.AuthOnboardingStore
import ai.saniou.thread.feature.crash.CrashBoundary
import ai.saniou.thread.feature.crash.CrashStateHolder
import ai.saniou.thread.feature.intake.ClipboardIntakeEvent
import ai.saniou.thread.feature.intake.ClipboardIntakeStore
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.links.LinkPolicyController
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.wiring.DomainLibraryDependencies
import ai.saniou.thread.feature.wiring.LibraryArticleState
import ai.saniou.thread.feature.wiring.ReaderArticleState
import ai.saniou.thread.ui.pages.channels.LocalThreadImageOpener
import ai.saniou.thread.ui.pages.channels.PendingChannelOpen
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
import ai.saniou.thread.ui.pages.settings.ThreadUpdateSheetHost
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.profile.ThreadProfileDependencies
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pages.profile.ThreadModerationSupport
import ai.saniou.thread.ui.pages.profile.ThreadProfilePage
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import ai.saniou.thread.ui.pages.settings.threadAccountSecurityOpener
import ai.saniou.thread.ui.pages.intake.ClipboardIntakeEffect
import ai.saniou.thread.ui.pages.intake.ClipboardOfferCard
import ai.saniou.thread.ui.pages.intake.rememberClipboardReader
import ai.saniou.thread.ui.pages.sources.ThreadSourcesDependencies
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import ai.saniou.thread.ui.shell.ThreadOfflineBanner
import ai.saniou.thread.ui.shell.LocalThreadOffline
import ai.saniou.thread.ui.shell.reconnectSignals
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShell
import ai.saniou.thread.ui.shell.ThreadShellClass
import ai.saniou.thread.ui.shell.classifyThreadShell
import ai.saniou.thread.ui.shell.ThreadWindowActions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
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
 * @param unreadBadges real per-destination counts: the inbox's own unread summary and the
 * channels' cached-topic unread sum. An empty map (or a zero entry) simply paints no badge.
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
    subscriptionRepository: SubscriptionRepository? = null,
    /** Real bookmark store for the 收藏 shelf section; null hides that section. */
    bookmarkRepository: ai.saniou.thread.domain.repository.BookmarkRepository? = null,
    bookmarkQueryRepository: ai.saniou.thread.domain.repository.BookmarkQueryRepository? = null,
    readerRepository: ai.saniou.thread.domain.repository.ReaderRepository? = null,
    chatConnectors: List<SourceChatConnector>,
    /** Real connectivity owner; null keeps the shell at UNKNOWN and paints no banner. */
    connectivityRepository: ConnectivityRepository? = null,
    initialDestination: ThreadDestination = ThreadDestination.Home,
    modifier: Modifier = Modifier,
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    accent: ThreadAccent = mode.defaultAccent,
    reducedMotion: Boolean = false,
    /** A registered imported face; null keeps the bundled/system stack. */
    customFontFamily: androidx.compose.ui.text.font.FontFamily? = null,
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
    /** Real window factory; null leaves ⌘⇧T unhandled. */
    onNewWindow: (() -> Unit)? = null,
    /** Theme cycle supplied by the host; null leaves ⌘T unhandled. */
    onCycleTheme: (() -> Unit)? = null,
    /** Meta image share surface; null makes the viewer copy the URL instead. */
    onShareImage: ((String) -> Unit)? = null,
    /** Platform crash capture point; null keeps the app-scoped holder (desktop wires its window). */
    crashHolder: CrashStateHolder? = null,
    /**
     * First-run onboarding port (catalog sources + one persisted flag). Null skips the
     * first-run overlay (previews/tests without a settings store).
     */
    onboardingDependencies: AuthOnboardingDependencies? = null,
    /** Release-check dependencies for the update sheet; null hides the 检查更新 entry. */
    updateDependencies: ai.saniou.thread.feature.update.UpdateDependencies? = null,
    /**
     * Persisted store backing the link policy and the clipboard intake (suppression list).
     * Null turns both off so test hosts never touch the system clipboard and keep the
     * legacy direct `LocalUriHandler` opens.
     */
    settingsRepository: ai.saniou.thread.domain.repository.SettingsRepository? = null,
    /**
     * Explicit link-policy controller (tests / a host that owns its own policy). Null
     * builds one from [settingsRepository] when that is present.
     */
    linkPolicyController: LinkPolicyController? = null,
) {
    var destination by remember { mutableStateOf(initialDestination) }
    var settingsSectionRequest by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var settingsRequestSerial by remember { mutableStateOf(0) }
    // One holder for the whole app: the desktop window handler reports into it and the
    // boundary below renders the fallback instead of a dead window.
    val appCrashHolder = crashHolder ?: remember { CrashStateHolder() }
    val scope = rememberCoroutineScope()
    var surface by remember { mutableStateOf<WorkspaceSurface?>(null) }
    // Tag page target, paired with [WorkspaceSurface.Tag]; kept out of the enum so the
    // surface itself stays a constant.
    var tagTarget by remember { mutableStateOf<ThreadTagTarget?>(null) }
    // Which profile the surface shows; null source falls back to the first signed-in account.
    val profile = remember { WorkspaceProfileState() }
    val openProfile: ((String, String?) -> Unit)? = profileLoader?.let { _ ->
        { sourceId, userId -> profile.open(sourceId, userId); surface = WorkspaceSurface.Profile }
    }
    // A topic another destination asked to open. Channels owns the reader, so the request
    // rides through this one state slot and is cleared by the page after it is applied.
    var pendingTopic by remember { mutableStateOf<PendingTopicOpen?>(null) }
    // A board another destination asked to open (search channel hit).
    var pendingChannel by remember { mutableStateOf<PendingChannelOpen?>(null) }
    // Every entry point that opens a stored topic shares this one transition, so a new route
    // cannot forget the destination switch.
    fun openPending(target: PendingTopicOpen?) {
        target?.let { pendingTopic = it; destination = ThreadDestination.Channels }
    }
    // Workspace-level toast. It lives here, not in the login page: publishing a topic is a
    // workspace event, and its 「查看帖子 →」 has to route the reader like any other open.
    var toast by remember { mutableStateOf<ThreadToastMessage?>(null) }
    var toastId by remember { mutableStateOf(0L) }
    // First-run choice: shown once until the reader picks guest or login; the store reads
    // the persisted flag (and existing accounts) before deciding.
    val onboardingStore = remember(onboardingDependencies, scope) {
        onboardingDependencies?.let { deps ->
            AuthOnboardingStore(dependencies = deps, scope = scope)
        }
    }
    LaunchedEffect(onboardingStore) { onboardingStore?.start() }
    val onboardingState = onboardingStore?.state?.collectAsState()?.value
    LaunchedEffect(onboardingState?.pendingLoginSourceId) {
        val pending = onboardingState?.pendingLoginSourceId ?: return@LaunchedEffect
        loginDependencies?.preferredSourceId = pending
        surface = WorkspaceSurface.Login
        onboardingStore?.dispatch(AuthOnboardingEvent.LoginHandled)
    }
    // One counter for every text field under the workspace: the key handler stands down
    // while it is non-zero, so `/` and `` ` `` stay characters instead of commands.
    val textInputFocus = rememberThreadTextInputFocusTracker()
    // Bumped by the refresh chord; every mounted page reloads itself through this key.
    var refreshTick by remember { mutableStateOf(0) }
    // The last probe result, collected once for the banner, Settings ▸ 离线模式 and the
    // pages that must not start a network read they know cannot finish.
    val connectivityState by produceState<ConnectivityState?>(
        initialValue = connectivityRepository?.state?.value,
        connectivityRepository,
    ) {
        val repository = connectivityRepository ?: return@produceState
        repository.state.collect { value = it }
    }
    val offline = connectivityState?.status == ConnectivityStatus.OFFLINE
    // 导航布局/顺序 read the same appearance document the theme paints; the shell takes the
    // ordered list, so a persisted order reorders the rail instead of only the settings row.
    val appearanceFlow = remember(settingsDependencies.appearanceRepository) {
        settingsDependencies.appearanceRepository.observe()
    }
    val appearance by appearanceFlow.collectAsState(initial = null)
    val primaryDestinations = remember(appearance?.navOrder) {
        ThreadDestination.orderedPrimary(appearance?.navOrder.orEmpty())
    }
    // A real OFFLINE → ONLINE transition refreshes the mounted page. UNKNOWN → ONLINE is
    // the first probe, not a reconnect, so it does not bump the counter.
    LaunchedEffect(connectivityRepository) {
        connectivityRepository?.state?.reconnectSignals()?.collect { refreshTick += 1 }
    }
    var pendingCompose by remember { mutableStateOf(false) }
    var updateSheetOpen by remember { mutableStateOf(false) }
    val settingsUriHandler = LocalUriHandler.current
    // Outbound-link policy: the controller classifies, asks and remembers; the shell turns
    // its in-app answer into the browser overlay.
    val policy = remember(linkPolicyController, settingsRepository, scope) {
        linkPolicyController ?: settingsRepository?.let { repository ->
            LinkPolicyController(
                settings = repository,
                scope = scope,
                openExternal = { url -> runCatching { settingsUriHandler.openUri(url) } },
            )
        }
    }
    LaunchedEffect(policy) { policy?.start() }
    val inAppRequest = policy?.inAppRequest?.collectAsState()?.value
    LaunchedEffect(inAppRequest) {
        val url = inAppRequest ?: return@LaunchedEffect
        surface = WorkspaceSurface.Browser(url)
        policy?.consumeInAppRequest()
    }
    val openOutbound: (String) -> Unit = { url ->
        if (policy != null) {
            policy.request(url)
        } else {
            runCatching { settingsUriHandler.openUri(url) }
        }
    }
    // Clipboard intake: reads the clipboard on launch and on focus regain, offers the link
    // as a non-blocking corner card. Null repository keeps the effect off (tests).
    val clipboardStore = remember(settingsRepository, scope) {
        settingsRepository?.let { ClipboardIntakeStore(it, scope) }
    }
    LaunchedEffect(clipboardStore) { clipboardStore?.start() }
    val clipboardState = clipboardStore?.state?.collectAsState()?.value
    val clipboardIntakeEnabled = appearance?.clipboardIntakeEnabled ?: true
    val clipboardReader = rememberClipboardReader()
    if (clipboardStore != null) {
        ClipboardIntakeEffect(
            enabled = clipboardIntakeEnabled,
            onLink = { url -> clipboardStore.dispatch(ClipboardIntakeEvent.Offer(url)) },
            read = clipboardReader,
        )
    }
    val imageViewer = remember { ThreadImageViewerState() }
    // Reader Notify effects (已复制 / 举报失败) share the design toast layer instead of
    // a second components host: one toast stack for the whole workspace.
    var readerToast by remember { mutableStateOf<ThreadToastMessage?>(null) }
    var readerToastSeq by remember { mutableStateOf(0L) }
    val readerToastHost = remember {
        object : ThreadToastSink {
            override fun show(message: String) {
                readerToastSeq += 1
                readerToast = ThreadToastMessage(
                    text = message,
                    tone = if (message.contains("失败") || message.contains("无法")) {
                        ThreadToastTone.Danger
                    } else {
                        ThreadToastTone.Neutral
                    },
                    id = readerToastSeq,
                )
            }
        }
    }
    val imageOpener = remember(imageViewer) { ThreadImageOpener(imageViewer::open) }
    // Related boards for the search empty state: the real catalog of each configured
    // source, capped so the block stays a short prompt rather than a directory dump.
    val relatedChannels by produceState(
        initialValue = emptyList<ai.saniou.thread.domain.model.forum.Channel>(),
        sourceRepository,
    ) {
        val repo = sourceRepository ?: return@produceState
        value = runCatching {
            repo.getAvailableSources()
                .flatMap { source ->
                    runCatching { source.observeChannels().first() }.getOrDefault(emptyList())
                }
                .distinctBy { "${it.sourceId}:${it.id}" }
                .take(6)
        }.getOrDefault(emptyList())
    }
    val search = remember(searchDependencies, relatedChannels) {
        searchDependencies?.let { deps ->
            ThreadSearchDependencies(
                connectors = deps.connectors,
                sourceLabel = deps.sourceLabel,
                onOpenTopic = { sourceId, topic ->
                    openPending(
                        pendingTopicOpenOrNull(sourceId, topic.channelId, topic.id),
                    )
                    surface = null
                },
                onOpenComment = { sourceId, comment ->
                    // A comment reference names its parent topic but not the board; the
                    // reader can open the topic root from source + topic alone. No floor
                    // is carried because ThreadReaderHost exposes no JumpToFloor entry.
                    openPending(pendingTopicOpenOrNull(sourceId, null, comment.topicId))
                    surface = null
                },
                onOpenUser = { sourceId, author ->
                    val open = openProfile
                    if (open != null) {
                        open(sourceId, author.id)
                    } else {
                        surface = null
                    }
                },
                searchHistory = deps.searchHistory,
                onOpenChannel = { sourceId, channel ->
                    pendingChannel = PendingChannelOpen(sourceId, channel.id)
                    surface = null
                    destination = ThreadDestination.Channels
                },
                // A 标签 hit opens the real tag page on the source that returned it.
                onOpenTag = { sourceId, tag ->
                    tagTarget = ThreadTagTarget(sourceId, tag)
                    surface = WorkspaceSurface.Tag
                },
                onCancel = { surface = null },
                relatedChannels = relatedChannels,
            )
        }
    }
    // The settings page's browser entry and account-security callback share this repository.
    val settingsSources = sourceRepository
    val availableSources by remember(settingsSources) {
        settingsSources?.observeAvailableSources() ?: flowOf(null)
    }.collectAsState(initial = settingsSources?.getAvailableSources())
    // The review queue is async: source capability and profile connector are account facts;
    // null keeps the 举报与审核 section out of the index entirely.
    val moderationSupport by androidx.compose.runtime.produceState<ThreadModerationSupport?>(
        null,
        profileLoader,
        refreshTick,
    ) {
        value = profileLoader?.moderationSupport()
    }
    // The sources page's 添加数据源 needs the same login surface the settings entry opens.
    val sourcesWithLogin = remember(sourcesDependencies, loginDependencies) {
        sourcesDependencies?.let { deps ->
            ThreadSourcesDependencies(
                sourceRepository = deps.sourceRepository,
                accountRepository = deps.accountRepository,
                connectorRegistry = deps.connectorRegistry,
                onManageSource = deps.onManageSource,
                onOpenLogin = deps.onOpenLogin
                    ?: loginDependencies?.let { { surface = WorkspaceSurface.Login } },
                onOpenSettings = { sectionKey ->
                    settingsRequestSerial += 1
                    settingsSectionRequest = sectionKey to settingsRequestSerial
                    surface = null
                    destination = ThreadDestination.Settings
                },
            )
        }
    }
    val settings = remember(
        settingsDependencies, loginDependencies, sourcesDependencies, search, profileLoader,
        settingsSources, availableSources, settingsUriHandler, moderationSupport, openProfile,
        settingsDependencies.mediaDownloads, updateDependencies, policy,
    ) {
        ThreadSettingsDependencies(
            appearanceRepository = settingsDependencies.appearanceRepository,
            settingsRepository = settingsDependencies.settingsRepository,
            accountRepository = settingsDependencies.accountRepository,
            sources = availableSources,
            moderation = moderationSupport,
            onOpenLogin = loginDependencies?.let { { surface = WorkspaceSurface.Login } },
            onOpenSources = sourcesDependencies?.let { { surface = WorkspaceSurface.Sources } },
            // Null stays null: the profile surface shows its own choose-account state.
            onOpenProfile = openProfile?.let { open -> { id -> id?.let { open(it, null) } } },
            onOpenSearch = search?.let { { surface = WorkspaceSurface.Search } },
            mediaDownloads = settingsDependencies.mediaDownloads,
            notificationPreferencesRepository = settingsDependencies.notificationPreferencesRepository,
            currentVersion = settingsDependencies.currentVersion,
            onOpenUpdate = updateDependencies?.let { { updateSheetOpen = true } },
            onOpenAccountSecurity = settingsDependencies.onOpenAccountSecurity
                ?: threadAccountSecurityOpener(
                    sources = settingsSources,
                    openUri = openOutbound,
                ),
            settingsStore = settingsDependencies.settingsStore,
            settingsPort = settingsDependencies.settingsPort,
            experimentalStore = settingsDependencies.experimentalStore,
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
    val libraryDependencies = remember(
        historyRepository,
        readLaterRepository,
        postDraftRepository,
        subscriptionRepository,
        sourceRepository,
    ) {
        ThreadLibraryDependencies(
            historyRepository = historyRepository,
            readLaterRepository = readLaterRepository,
            postDraftRepository = postDraftRepository,
            subscriptionRepository = subscriptionRepository,
            bookmarkDependencies = if (bookmarkRepository != null && bookmarkQueryRepository != null) {
                DomainLibraryDependencies(
                    bookmarkRepository = bookmarkRepository,
                    bookmarkQuery = bookmarkQueryRepository,
                    articleState = readerRepository?.let { ReaderArticleState(it) }
                        ?: LibraryArticleState.None,
                )
            } else {
                null
            },
            onOpenBookmark = { item -> openPending(bookmarkPendingTarget(item)) },
            onOpenReadLater = { item ->
                val target = readLaterPendingTarget(item)
                when {
                    target != null -> openPending(target)
                    item.sourceType == "Article" && !item.url.isNullOrBlank() ->
                        runCatching { settingsUriHandler.openUri(item.url.orEmpty()) }
                }
            },
            onResumeDraft = { draft ->
                // Resume in the real composer: the channels page loads the stored draft by
                // key, so the host only needs to route there with the draft's board selected.
                pendingChannel = PendingChannelOpen(draft.key.sourceId, draft.key.targetId)
                pendingCompose = true
                destination = ThreadDestination.Channels
            },
            capabilitiesOf = { sourceId ->
                sourceRepository?.getSource(sourceId)?.capabilities
                    ?: SourceCapabilities.Default
            },
            onOpenSubscription = { topic ->
                openPending(
                    pendingTopicOpenOrNull(topic.sourceId, topic.channelId.ifBlank { null }, topic.id),
                )
            },
            onOpen = { item -> openPending(historyPendingTarget(item)) },
        )
    }
    val homeDependencies = remember(historyRepository, inboxRepository, sourceRepository) {
        ThreadHomeDependencies(
            historyRepository = historyRepository,
            inboxRepository = inboxRepository,
            sourceRepository = sourceRepository,
            capabilitiesOf = { sourceId ->
                sourceRepository?.getSource(sourceId)?.capabilities
                    ?: SourceCapabilities.Default
            },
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
    ThreadTheme(
        mode = mode,
        accent = accent,
        reducedMotion = reducedMotion,
        fontFamily = customFontFamily,
    ) {
        // Components hosted by a design page (popovers, menus, toasts) read the same
        // canonical palette instead of their static Paper default.
        ThreadComponentsTokens {
        // The tracker is provided, not merely remembered: the handler below and every field
        // under it must read the same counter, or a chord would fire while typing.
        CompositionLocalProvider(
            LocalThreadImageOpener provides imageOpener,
            LocalThreadTextInputFocusTracker provides textInputFocus,
            LocalThreadOffline provides offline,
            // Any tag chip under the workspace opens the real tag page; a preview without a
            // feed surface leaves the local null and the chip stays a label.
            LocalThreadTagOpener provides { target ->
                tagTarget = target
                surface = WorkspaceSurface.Tag
            },
        ) {
        // ONE preview handler for the whole product tree: it sees a chord before the page
        // below consumes it, reads the persisted overrides, and stands down while a text
        // field holds focus. The viewer, pages and sheets keep their own Esc handling
        // because this handler only claims Back when an overlay is actually open.
        val shortcutActions = threadWorkspaceShortcutActions(
            openSearch = { if (search != null) surface = WorkspaceSurface.Search },
            compose = {
                destination = ThreadDestination.Channels
                pendingCompose = true
            },
            refresh = { refreshTick += 1 },
            newWindow = onNewWindow,
            cycleTheme = onCycleTheme,
            openSettings = {
                surface = null
                destination = ThreadDestination.Settings
            },
            openDestination = { slot ->
                val next = ThreadDestination.primaryShortcutDestinations.getOrNull(slot)
                    ?: return@threadWorkspaceShortcutActions false
                surface = null
                destination = next
                true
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
        CrashBoundary(holder = appCrashHolder) {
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
            navLayout = appearance?.navLayout ?: NavigationLayout.AUTO,
            primaryDestinations = primaryDestinations,
            titleBarModifier = titleBarModifier,
            windowActions = windowActions,
            banner = if (offline) {
                {
                    ThreadOfflineBanner(
                        onRetry = {
                            connectivityRepository?.let { repository ->
                                scope.launch { repository.checkNow() }
                            }
                        },
                    )
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxSize(),
        ) { shellClass ->
            // Contract page transition: 180ms fade + small horizontal slide; reduced motion
            // keeps only the fade (the motion tokens zero the displacement duration).
            val motion = ThreadTheme.motion
            val pageSpec = motion.tweenSpec<Float>(motion.standardMs, motion.easeOutCubic)
            val slideSpec = motion.tweenSpec<androidx.compose.ui.unit.IntOffset>(motion.standardMs, motion.easeOutCubic)
            AnimatedContent(
                targetState = destination,
                transitionSpec = {
                    val enter = if (motion.reducedMotion) {
                        fadeIn(pageSpec)
                    } else {
                        fadeIn(pageSpec) + slideInHorizontally(slideSpec) { it / 24 }
                    }
                    val exit = if (motion.reducedMotion) {
                        fadeOut(pageSpec)
                    } else {
                        fadeOut(pageSpec) + slideOutHorizontally(slideSpec) { -it / 24 }
                    }
                    (enter togetherWith exit)
                },
                label = "workspace-destination",
            ) { dest ->
                when (dest) {
                    ThreadDestination.Home -> ThreadHomePage(
                        dependencies = homeDependencies,
                        refreshRequest = refreshTick,
                        isOffline = offline,
                    )

                    ThreadDestination.Channels -> ThreadChannelsPage(
                        channelDependencies = channelDependencies,
                        threadDependencies = threadDependencies,
                        toastHost = readerToastHost,
                        shellClass = shellClass,
                        pendingOpen = pendingTopic,
                        onPendingConsumed = { pendingTopic = null },
                        pendingChannelOpen = pendingChannel,
                        onPendingChannelConsumed = { pendingChannel = null },
                        composeRequest = pendingCompose,
                        onComposeRequestConsumed = { pendingCompose = false },
                        refreshRequest = refreshTick,
                        paneWidths = channelsPaneWidths,
                        onPaneWidthsChange = onChannelsPaneWidthsChange,
                        onOpenSearch = search?.let { { surface = WorkspaceSurface.Search } },
                        onOpenProfile = openProfile?.let { open -> { s, u -> open(s, u) } },
                        onTopicPublished = { published ->
                            toastId += 1
                            toast = ThreadToastMessage(
                                text = "发布成功",
                                tone = ThreadToastTone.Success,
                                id = toastId,
                                action = ThreadToastAction("查看帖子 →") {
                                    pendingTopicOpenOrNull(
                                        published.sourceId, published.channelId, published.topicId,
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
                        toastHost = readerToastHost,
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

                    ThreadDestination.Settings -> ThreadSettingsPage(
                        dependencies = settings,
                        onOpenUri = policy?.let { controller -> controller::request },
                        connectivityState = connectivityState,
                        onRetryConnectivity = {
                            connectivityRepository?.let { repository ->
                                scope.launch { repository.checkNow() }
                            }
                        },
                        sectionRequest = settingsSectionRequest,
                    )
                }
            }
        }
        ThreadImageViewerHost(state = imageViewer, onShare = onShareImage)
        WorkspaceSurfaceStack(
            surface = surface,
            onDismiss = { surface = null },
            loginDependencies = loginDependencies,
            sourcesDependencies = sourcesWithLogin,
            searchDependencies = search,
            profileLoader = profileLoader,
            profileSourceId = profile.sourceId,
            profileUserId = profile.userId,
            onChooseProfileAccount = profile::choose,
            tagTarget = tagTarget,
            feedDependencies = feedDependencies,
            onOpenTagTopic = { sourceId, item ->
                pendingTopicOpenOrNull(
                    sourceId = sourceId,
                    channelId = item.channelId.ifBlank { null },
                    topicId = item.id.substringAfter(':'),
                )?.let { target ->
                    pendingTopic = target
                    destination = ThreadDestination.Channels
                }
                surface = null
            },
            onCloseTag = { surface = null },
            onOpenExternal = { url -> if (url.isNotBlank()) runCatching { settingsUriHandler.openUri(url) } },
            onOpenUri = policy?.let { controller -> controller::request },
        )
        onboardingState?.let { state ->
            AuthOnboardingSheet(state = state, onEvent = onboardingStore::dispatch)
        }
        updateDependencies?.let { deps ->
            ThreadUpdateSheetHost(
                dependencies = deps,
                currentVersion = settingsDependencies.currentVersion,
                open = updateSheetOpen,
                onDismiss = { updateSheetOpen = false },
                onOpenReleasePage = { url ->
                    if (url.isNotBlank()) openOutbound(url)
                },
            )
        }
        ThreadLinkPolicyHost(controller = policy)
        // The clipboard offer is a non-blocking corner card, never a sheet: it must not
        // steal focus from what the reader is doing. 打开 goes through the link policy so a
        // risky link still asks before it leaves the app.
        val offer = clipboardState?.offer
        val store = clipboardStore
        if (offer != null && store != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = ThreadTheme.spacing.s16,
                        bottom = if (rootShellClass == ThreadShellClass.Compact) {
                            ThreadTheme.spacing.s16 + ThreadLayout.bottomBarHeight
                        } else {
                            ThreadTheme.spacing.s16
                        },
                    ),
            ) {
                ClipboardOfferCard(
                    offer = offer,
                    onOpen = {
                        store.dispatch(ClipboardIntakeEvent.Accept)
                        openOutbound(offer.url)
                    },
                    onDismiss = { store.dispatch(ClipboardIntakeEvent.Dismiss) },
                    onSuppress = { store.dispatch(ClipboardIntakeEvent.SuppressCurrent) },
                )
            }
        }
        // The toast is the last layer of the workspace so it is never covered by a
        // surface. Both its alignment and the compact lift live in the toast host itself.
        WorkspaceToast(message = toast, shellClass = rootShellClass, onDismiss = { toast = null })
        WorkspaceToast(message = readerToast, shellClass = rootShellClass, onDismiss = { readerToast = null })
        }
        }
        }
        }
    }
}
