package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.LocalThreadDensity
import ai.saniou.coreui.design.tokens.LocalThreadFontScale
import ai.saniou.coreui.design.tokens.LocalThreadReadingLineHeight
import ai.saniou.coreui.design.tokens.LocalThreadReadingWidth
import ai.saniou.coreui.design.tokens.LocalThreadShowPostImages
import ai.saniou.coreui.design.tokens.ThreadDensity
import ai.saniou.coreui.components.content.BodyDisplay
import ai.saniou.coreui.components.content.LocalBodyDisplay
import ai.saniou.coreui.components.theme.ThreadThemeStyle
import ai.saniou.coreui.components.theme.ThreadThemeStyleStore
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.NestedTreeDefault
import ai.saniou.thread.domain.model.settings.PostEmojiSize
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.data.connectivity.DefaultConnectivityRepository
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe
import ai.saniou.thread.domain.repository.ConnectivityRepository
import ai.saniou.thread.feature.settings.SettingsAppearanceMapper
import ai.saniou.thread.feature.settings.SettingsExperimentalStore
import ai.saniou.thread.feature.settings.SettingsStore
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.app.ChallengeDependencies
import ai.saniou.thread.app.ChallengeStateHolder
import ai.saniou.thread.feature.settings.nextThemeMode
import ai.saniou.thread.feature.thread.LocalNestedTreePreferences
import ai.saniou.thread.feature.thread.NestedTreePreferences
import ai.saniou.thread.ui.pages.account.ThreadLoginDependencies
import ai.saniou.thread.ui.pages.chat.SourceChatConnector
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pages.search.SourceSearchConnector
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.sources.ThreadSourcesDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.coreui.platform.CustomFontPort
import ai.saniou.coreui.platform.LocalBackgroundRefreshBridge
import ai.saniou.coreui.platform.LocalCustomFontPort
import ai.saniou.coreui.platform.LocalMediaFileService
import ai.saniou.coreui.platform.LocalSystemNotificationService
import ai.saniou.thread.feature.media.ImageCompressor
import ai.saniou.thread.feature.media.LocalImageCompressor
import ai.saniou.thread.feature.media.LocalVoiceRecorder
import ai.saniou.thread.feature.media.VoiceRecorder
import ai.saniou.thread.feature.media.downloads.MediaDownloadQueue
import ai.saniou.thread.feature.media.rememberPlatformMediaFileService
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.ui.pages.channels.ThreadChannelsPaneWidths
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadWindowActions
import ai.saniou.thread.feature.app.rememberShellBootstrapCoordinator
import ai.saniou.thread.feature.app.resolveThreadRepositories
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.feature.wiring.DomainChannelDependencies
import ai.saniou.thread.feature.wiring.DomainContentBlockFilter
import ai.saniou.thread.feature.wiring.DomainAuthOnboardingDependencies
import ai.saniou.thread.feature.wiring.DomainCdnSettings
import ai.saniou.thread.feature.wiring.DomainFeedDependencies
import ai.saniou.thread.feature.wiring.DomainNetworkDiagnostics
import ai.saniou.thread.feature.wiring.DomainNetworkSettings
import ai.saniou.thread.feature.wiring.DomainSettingsDependencies
import ai.saniou.thread.feature.wiring.DomainThreadDependencies
import ai.saniou.thread.feature.wiring.PostBookmarkWriter
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.direct
import org.kodein.di.instance

/**
 * The application: one shell, one set of destinations, one data graph.
 *
 * Every platform entry (desktop, Android, iOS) composes this and nothing else; a platform
 * supplies only what the graph cannot know (attachment picker, share sheet, window
 * controls). Destinations are filled in one at a time — see [ThreadWorkspace] — but there
 * is no second app to fall back to.
 *
 * @param onShare platform share sheet; null keeps the action local (copy) instead of
 * pretending something was shared.
 */
@Composable
fun ThreadApp(
    di: DI,
    modifier: Modifier = Modifier,
    attachmentPicker: AttachmentPicker? = null,
    onShare: ((title: String, link: String) -> Unit)? = null,
    /** Desktop font registration; null hides the import/reset actions. */
    customFontPort: CustomFontPort? = null,
    /** Desktop pre-upload compression; null uploads the picked bytes unchanged. */
    imageCompressor: ImageCompressor? = null,
    /** Desktop Java Sound recorder; null hides the microphone tile. */
    voiceRecorder: VoiceRecorder? = null,
    /** Offline download queue; null omits the 离线媒体 settings section. */
    mediaDownloads: MediaDownloadQueue? = null,
    titleBarModifier: Modifier = Modifier,
    windowActions: ThreadWindowActions? = null,
    /**
     * Opens a second product window (⌘T). Only a host that really owns windows can do
     * this, so it is a callback: a target without windows passes null and the chord is
     * then left unhandled instead of being swallowed by a no-op.
     */
    onNewWindow: (() -> Unit)? = null,
    /**
     * The shell's background coordinator. A host that opens several product windows over
     * one process hoists a single instance and owns its start/stop (two instances would
     * start two refresh loops over the same repositories); null creates and owns one here.
     */
    shellBootstrap: ShellBootstrapCoordinator? = null,
    /** Platform crash capture point; desktop hands its window handler's holder here. */
    crashHolder: ai.saniou.thread.feature.crash.CrashStateHolder? = null,
) {
    val repositories = remember(di) { resolveThreadRepositories(di) }
    val appearanceScope = rememberCoroutineScope()
    // The shell's long-lived background concerns live behind one coordinator: the reader
    // schedule, the server-notification loop, the refresh bridge and the inbox collector
    // whose delivery the persisted NotificationPreferences gate. The host-supplied service
    // and bridge are the real platform ports; a host without them still refreshes and
    // simply has no OS surface for the notification.
    val bootstrapScope = rememberCoroutineScope()
    val bootstrap = shellBootstrap ?: rememberShellBootstrapCoordinator(
        repositories = repositories,
        systemNotificationService = LocalSystemNotificationService.current,
        backgroundRefreshBridge = LocalBackgroundRefreshBridge.current,
        scope = bootstrapScope,
    )
    DisposableEffect(bootstrap, shellBootstrap) {
        // A hoisted instance belongs to its host; only the instance created here is
        // started and stopped here.
        val owned = shellBootstrap == null
        if (owned) bootstrap.start()
        onDispose { if (owned) bootstrap.stop() }
    }
    // One app-scoped connectivity owner: the shell banner, Settings ▸ 离线模式 and the
    // reconnect refresh all read this instance; a graph without a probe stays UNKNOWN.
    val connectivityScope = rememberCoroutineScope()
    val connectivity: ConnectivityRepository? = remember(di, connectivityScope) {
        runCatching { di.direct.instance<ConnectivityProbe>() }.getOrNull()?.let { probe ->
            DefaultConnectivityRepository(probe = probe, scope = connectivityScope)
        }
    }
    DisposableEffect(connectivity) {
        connectivity?.start()
        onDispose { connectivity?.stop() }
    }
    val clipboard = rememberThreadClipboard()
    // The image viewer's save/copy port. `rememberPlatformMediaFileService` is the only
    // implementation of the platform contract (desktop writes through the real save dialog;
    // Android/iOS return null and the viewer then hides the action). It was never provided,
    // so `LocalMediaFileService` stayed null and every viewer save was unreachable.
    val mediaFileService = rememberPlatformMediaFileService(
        networkPolicy = repositories.networkPolicy,
    )
    LaunchedEffect(mediaDownloads) { mediaDownloads?.restore() }
    val inboxPagingRepository = remember(di) { di.direct.instance<InboxPagingRepository>() }
    // One lookup for every surface that stores drafts: the composer inside the Channels
    // workspace and the reader dock must write the same records, so they share one instance.
    val postDraftRepository = remember(di) {
        runCatching { di.direct.instance<PostDraftRepository>() }.getOrNull()
    }
    // The settings logic layer: one production port, one appearance/network store and
    // one experimental store for the whole app. The stores observe the repositories the
    // shell already reads, so a change made here is the same document the theme paints.
    val settingsScope = rememberCoroutineScope()
    val settingsPort = remember(repositories, clipboard, postDraftRepository) {
        DomainSettingsDependencies(
            appearanceRepository = repositories.appearanceRepository,
            sourceRepository = repositories.sourceRepository,
            networkSettings = repositories.networkPolicy?.let { policy ->
                DomainNetworkSettings(
                    settingsRepository = repositories.settingsRepository,
                    engineHealth = policy.dohHealth(),
                )
            },
            cdnSettings = repositories.cdnManager?.let { manager ->
                DomainCdnSettings(
                    settingsRepository = repositories.settingsRepository,
                    cdnManager = manager,
                    policyProvider = repositories.cdnPolicy,
                )
            },
            networkDiagnostics = DomainNetworkDiagnostics(
                policyStore = repositories.networkPolicy,
                operationsRepository = repositories.operationsRepository,
                productActionExecutor = repositories.productActionExecutor,
            ),
            syncRepository = repositories.syncRepository,
            historyRepository = repositories.historyRepository,
            draftRepository = postDraftRepository,
            onCopyText = { text -> clipboard.copyText(text) },
            contentBlockRepository = repositories.contentBlockRepository,
            contentBlockPreferencesRepository = repositories.contentBlockPreferencesRepository,
            settingsRepository = repositories.settingsRepository,
            consentRepository = repositories.consentRepository,
        )
    }
    val settingsStore = remember(settingsPort, settingsScope) {
        SettingsStore(settingsPort, settingsScope)
    }
    val experimentalStore = remember(settingsPort, settingsScope) {
        SettingsExperimentalStore(settingsPort, settingsScope)
    }
    DisposableEffect(settingsStore) {
        settingsStore.start()
        onDispose { settingsStore.stop() }
    }
    DisposableEffect(experimentalStore) {
        experimentalStore.start()
        onDispose { experimentalStore.stop() }
    }
    // Cloudflare verification surface. The network plugin suspends a 403 until a
    // ChallengeHandler answers; the deleted legacy shell was its only collector, so
    // without this overlay a Cloudflare 403 blocks every later read on that source
    // for the plugin's full timeout and then fails. One holder for the whole app:
    // a challenge can arrive while any page is open.
    val challengeHandler = remember(di) {
        runCatching { di.direct.instance<UiChallengeHandler>() }.getOrNull()
    }
    val challengeScope = rememberCoroutineScope()
    val challengeHolder = remember(challengeHandler, challengeScope) {
        challengeHandler?.let { handler ->
            ChallengeStateHolder(
                dependencies = ChallengeDependencies(
                    challengeEvents = handler.challengeEvents,
                    forwardResult = { sourceId, success, cookies ->
                        handler.onChallengeResult(sourceId, success, cookies)
                    },
                ),
                scope = challengeScope,
            )
        }
    }
    DisposableEffect(challengeHolder) {
        challengeHolder?.start()
        onDispose { challengeHolder?.stop() }
    }
    val challenge by (challengeHolder?.state
        ?: remember { kotlinx.coroutines.flow.MutableStateFlow<UiChallengeHandler.ChallengeRequest?>(null) })
        .collectAsState()
    // Chat exists only where a source registers a connector; the list is discovered
    // from the same registry the forum pages use, never from a hard-coded capability.
    val profileLoader = remember(di) {
        ThreadProfileLoader(
            accountRepository = repositories.accountRepository,
            connectorRegistry = repositories.connectorRegistry,
        )
    }
    val searchConnectors = remember(repositories) {
        listOf("discourse", "nmb", "tieba").mapNotNull { sourceId ->
            repositories.connectorRegistry.search(sourceId)
                ?.let { connector ->
                    SourceSearchConnector(
                        sourceId = sourceId,
                        connector = connector,
                        capabilities = repositories.sourceRepository.getSource(sourceId)?.capabilities
                            ?: ai.saniou.thread.domain.model.SourceCapabilities.Default,
                    )
                }
        }
    }
    val chatConnectors = remember(repositories) {
        listOf("discourse", "nmb", "tieba").mapNotNull { sourceId ->
            repositories.connectorRegistry.chat(sourceId)
                ?.let { connector -> SourceChatConnector(sourceId, connector) }
        }
    }
    // The settings document is the only theme source. A stored 深色 must paint the
    // first frame dark, not flash Paper until the page is opened.
    val preferences by repositories.appearanceRepository.observe()
        .collectAsState(initial = null)
    val systemDark = isSystemInDarkTheme()
    val effectiveMode = when (preferences?.themeMode) {
        ThemeMode.LIGHT -> ThreadThemeMode.Paper
        ThemeMode.DARK -> ThreadThemeMode.Graphite
        ThemeMode.AMOLED -> ThreadThemeMode.Aurora
        ThemeMode.SYSTEM, null -> if (systemDark) ThreadThemeMode.Graphite else ThreadThemeMode.Paper
    }
    val reducedMotion = preferences?.motionMode == MotionMode.REDUCED
    // One mapping, two consumers. The persisted row is decoded once into the canonical
    // style: the token stack reads it through the parameters below, the component stack
    // through `ThreadThemeStyleStore`. A stored custom path is re-validated on every
    // emission, so a deleted font degrades to the stock stack instead of a broken face.
    val themeStyle = remember(
        preferences?.fontFamily,
        preferences?.customFontPath,
        preferences?.accent,
        customFontPort,
    ) {
        preferences?.let { stored ->
            SettingsAppearanceMapper.themeStyle(stored) { path -> customFontPort?.resolve(path) }
        } ?: ThreadThemeStyle.Default
    }
    val customFontFamily: FontFamily? = themeStyle.customFontFamily
    // The design-token theme takes its own accent enum; both stacks must decode the same
    // persisted value or the components would paint a different hue than the shell.
    val accentHue = SettingsAppearanceMapper.designAccent(
        preferences?.accent ?: AccentScheme.INDIGO,
    )
    // Installing during composition would mutate state other nodes read mid-frame.
    SideEffect { ThreadThemeStyleStore.install(themeStyle) }
    val channelsPaneWidths = ThreadChannelsPaneWidths(
        channelList = preferences?.channelListWidthDp?.dp ?: ThreadChannelsPaneWidths().channelList,
        topicList = preferences?.channelTopicWidthDp?.dp ?: ThreadChannelsPaneWidths().topicList,
    )
    val saveChannelsPaneWidths: (ThreadChannelsPaneWidths) -> Unit = { widths ->
        val current = preferences
        if (current != null) {
            appearanceScope.launch {
                runCatching {
                    repositories.appearanceRepository.save(
                        current.copy(
                            channelListWidthDp = widths.channelList.value.roundToInt(),
                            channelTopicWidthDp = widths.topicList.value.roundToInt(),
                        ),
                    )
                }
            }
        }
    }
    // ⌘T (切换主题). The appearance document is the only theme source, so the chord writes
    // it like the Settings cards do; with no document loaded there is nothing honest to
    // cycle, and the chord stays unhandled.
    val loadedPreferences = preferences
    val cycleTheme: (() -> Unit)? = loadedPreferences?.let { current ->
        {
            appearanceScope.launch {
                runCatching {
                    repositories.appearanceRepository.save(
                        current.copy(themeMode = nextThemeMode(current.themeMode, systemDark)),
                    )
                }
            }
        }
    }
    // The reader resolves `>>No.x` quotes through the source's reference endpoint. NMB is
    // the only graph that binds it; a graph without the binding keeps the floor-jump path.
    val referenceRepository = repositories.referenceRepository
    // No platform share sheet (Android/iOS entry): copy the link instead of pretending
    // something was shared. A refused clipboard write propagates to the store as a failure.
    val share: (String, String) -> Unit = threadShareAction(onShare) { link ->
        runCatching { clipboard.copyText(link) }
    }
    val channelDependencies = remember(
        repositories,
        onShare,
        postDraftRepository,
        attachmentPicker,
    ) {
        DomainChannelDependencies(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            settings = repositories.settingsRepository,
            onShare = share,
            postDraftRepository = postDraftRepository,
            attachmentPicker = attachmentPicker,
            blockFilter = DomainContentBlockFilter(repositories.contentBlockRepository),
        )
    }
    val threadDependencies = remember(
        repositories,
        attachmentPicker,
        onShare,
        postDraftRepository,
        referenceRepository,
        imageCompressor,
    ) {
        DomainThreadDependencies(
            topicRepository = repositories.topicRepository,
            sourceRepository = repositories.sourceRepository,
            postRepository = repositories.postRepository,
            historyRepository = repositories.historyRepository,
            registry = repositories.connectorRegistry,
            bookmarkRepository = repositories.bookmarkRepository,
            contentBlockRepository = repositories.contentBlockRepository,
            postDraftRepository = postDraftRepository,
            attachmentPicker = attachmentPicker,
            imageCompressor = imageCompressor,
            onCopy = clipboard::copyText,
            onShare = share,
            shareUsesClipboard = onShare == null,
            referenceRepository = referenceRepository,
            subscriptionRepository = repositories.subscriptionRepository,
            readLaterRepository = repositories.readLaterRepository,
            // The reader asks the same account store the old shell asked, so "my floor"
            // stays true instead of silently turning every own post into someone else's.
            currentUserIdFor = { sourceId ->
                repositories.accountRepository.getCurrentAccount(sourceId).first()
                    ?.let { account -> account.uid ?: account.id }
            },
        )
    }
    val feedDependencies = remember(repositories, onShare) {
        DomainFeedDependencies(
            sourceRepository = repositories.sourceRepository,
            onCopy = clipboard::copyText,
            onShare = share,
            // 「不感兴趣」 is the server-side dislike: a source without a reaction
            // connector fails instead of hiding the row locally.
            onNotInterested = { item ->
                repositories.reactionRepository.submitNotInterested(
                    sourceId = item.sourceId,
                    topicId = item.id.substringAfter(':'),
                    channelId = null,
                ).map { }
            },
            bookmarkWriter = PostBookmarkWriter(
                bookmarkRepository = repositories.bookmarkRepository,
                registry = repositories.connectorRegistry,
            ),
            topicRepository = repositories.topicRepository,
            registry = repositories.connectorRegistry,
            blockFilter = DomainContentBlockFilter(repositories.contentBlockRepository),
            settings = repositories.settingsRepository,
        )
    }
    // Real unread total for the rail badge; an empty inbox paints no badge.
    val unread by produceState(initialValue = 0) {
        runCatching {
            repositories.inboxRepository.observeSummary().collect { summary ->
                value = summary.unread
            }
        }
    }
    // 版块 badge: the sum of the channels' real unread totals, which come from one grouped
    // read over the local Topic cache (ChannelUnreadRepository). A cache with no unread
    // topic paints no badge; nothing here is inferred from a channel catalog.
    val channelsUnread by produceState(initialValue = 0) {
        runCatching {
            repositories.channelUnreadRepository.observeUnreadCounts().collect { counts ->
                value = counts.sumOf { it.unread }
            }
        }
    }

    // Appearance preferences are installed as composition locals above the workspace:
    // `ThreadTheme` and the reader pages consume them without every page signature
    // carrying fontScale / width / line height / image visibility. Until the document's
    // first frame lands, each local keeps the pre-preference rendering.
    //
    // 阅读 ▸ 正字法/链接预览/表情大小/图片/视频 and 树形话题 are the reader's own
    // document, so they travel the same way: one provider above every rendered body
    // instead of five parameters on each page.
    val bodyDisplay = remember(
        preferences?.panguSpacing,
        preferences?.showLinkPreviews,
        preferences?.postEmojiSize,
        preferences?.showPostImages,
        preferences?.showPostVideo,
    ) {
        BodyDisplay(
            panguSpacing = preferences?.panguSpacing ?: false,
            showLinkPreviews = preferences?.showLinkPreviews ?: true,
            emojiSize = SettingsAppearanceMapper.emojiSize(
                preferences?.postEmojiSize ?: PostEmojiSize.NORMAL,
            ),
            showImages = preferences?.showPostImages ?: true,
            showVideo = preferences?.showPostVideo ?: true,
        )
    }
    val nestedTreePreferences = remember(
        preferences?.nestedTreeDefault,
        preferences?.nestedTreeAutoLoad,
    ) {
        NestedTreePreferences(
            defaultExpanded = preferences?.nestedTreeDefault == NestedTreeDefault.EXPANDED,
            autoLoadChildren = preferences?.nestedTreeAutoLoad ?: true,
        )
    }
    CompositionLocalProvider(
        LocalThreadFontScale provides (preferences?.fontScale ?: 1f),
        LocalThreadDensity provides threadDensityOf(preferences?.density),
        LocalThreadReadingWidth provides preferences?.readerWidthDp?.dp,
        LocalThreadReadingLineHeight provides preferences?.readerLineHeight,
        LocalThreadShowPostImages provides (preferences?.showPostImages ?: true),
        LocalBodyDisplay provides bodyDisplay,
        LocalNestedTreePreferences provides nestedTreePreferences,
        LocalMediaFileService provides mediaFileService,
        LocalCustomFontPort provides customFontPort,
        LocalImageCompressor provides imageCompressor,
        LocalVoiceRecorder provides voiceRecorder,
    ) {
        WindowOpacityHost(
            opacity = SettingsAppearanceMapper.windowOpacity(
                preferences?.windowOpacityPercent ?: 100,
            ),
        ) {
            ThreadImageCdnProvider(repositories.settingsRepository) {
                ThreadWorkspace(
                    channelDependencies = channelDependencies,
                    threadDependencies = threadDependencies,
                    feedDependencies = feedDependencies,
                    settingsDependencies = ThreadSettingsDependencies(
                        appearanceRepository = repositories.appearanceRepository,
                        settingsRepository = repositories.settingsRepository,
                        accountRepository = repositories.accountRepository,
                        mediaDownloads = mediaDownloads,
                        notificationPreferencesRepository = repositories.notificationPreferencesRepository,
                        currentVersion = ai.saniou.thread.feature.settings.ThreadBuildInfo.VERSION,
                        settingsStore = settingsStore,
                        settingsPort = settingsPort,
                        experimentalStore = experimentalStore,
                    ),
                    loginDependencies = ThreadLoginDependencies(
                        loginRepository = repositories.loginRepository,
                        accountRepository = repositories.accountRepository,
                        connectorRegistry = repositories.connectorRegistry,
                        sourceRepository = repositories.sourceRepository,
                    ),
                    searchDependencies = ThreadSearchDependencies(
                        connectors = searchConnectors,
                        // 搜索空态的 热门搜索 读本机查询历史；没有历史时该段不渲染。
                        searchHistory = repositories.searchHistoryRepository,
                    ),
                    profileLoader = profileLoader,
                    onboardingDependencies = remember(repositories) {
                        DomainAuthOnboardingDependencies(
                            settingsRepository = repositories.settingsRepository,
                            sourceRepository = repositories.sourceRepository,
                            accountRepository = repositories.accountRepository,
                        )
                    },
                    sourcesDependencies = ThreadSourcesDependencies(
                        sourceRepository = repositories.sourceRepository,
                        accountRepository = repositories.accountRepository,
                        connectorRegistry = repositories.connectorRegistry,
                    ),
                    historyRepository = repositories.historyRepository,
                    inboxRepository = repositories.inboxRepository,
                    inboxPagingRepository = inboxPagingRepository,
                    readLaterRepository = repositories.readLaterRepository,
                    postDraftRepository = postDraftRepository,
                    sourceRepository = repositories.sourceRepository,
                    subscriptionRepository = repositories.subscriptionRepository,
                    bookmarkRepository = repositories.bookmarkRepository,
                    bookmarkQueryRepository = runCatching {
                        di.direct.instance<ai.saniou.thread.domain.repository.BookmarkQueryRepository>()
                    }.getOrNull(),
                    readerRepository = repositories.readerRepository,
                    chatConnectors = chatConnectors,
                    connectivityRepository = connectivity,
                    modifier = modifier,
                    mode = effectiveMode,
                    accent = accentHue,
                    reducedMotion = reducedMotion,
                    customFontFamily = customFontFamily,
                    unreadBadges = threadRailUnreadBadges(unread, channelsUnread),
                    titleBarModifier = titleBarModifier,
                    windowActions = windowActions,
                    channelsPaneWidths = channelsPaneWidths,
                    onChannelsPaneWidthsChange = saveChannelsPaneWidths,
                    // The persisted rebinds, so a chord changed in Settings really dispatches.
                    shortcutOverrides = preferences?.shortcutOverrides.orEmpty(),
                    onNewWindow = onNewWindow,
                    onCycleTheme = cycleTheme,
                    // Only a real platform sheet reaches the viewer. Passing the clipboard fallback
                    // here would make the viewer claim 已打开分享 for a copy nobody can see.
                    onShareImage = threadImageViewerShare(onShare),
                    crashHolder = crashHolder,
                    updateDependencies = repositories.updateRepository?.let { repo ->
                        ai.saniou.thread.feature.update.DomainUpdateDependencies(
                            repository = repo,
                            onCopy = clipboard::copyText,
                        )
                    },
                    settingsRepository = repositories.settingsRepository,
                )
            }
        }
        ThreadChallengeOverlay(
            challenge = challenge,
            onDismiss = { challengeHolder?.dismiss() },
            onSuccess = { cookies -> challengeHolder?.complete(cookies) },
        )
    }
}

/**
 * 侧栏未读角标, built only from the destinations that own a persisted total.
 *
 * 动态 stays absent on purpose: there is no persisted projection over the 动态 connector
 * query's own rows; the reader article cache (`ArticleEntity.isRead`, counted per source by
 * `getArticleCounts` and aggregated for the storage report by `getReaderCacheStats`) is a
 * separate source and is not counted here. That cache backs the reader page and the flat
 * `TimelineItem` timeline, not the `Source.getFeedPage` rows this destination renders, so
 * counting it would label 动态 with rows it never shows.
 *
 * The rail clamps a large count to `99+`; the values here stay the real totals.
 */
internal fun threadRailUnreadBadges(
    inboxUnread: Int,
    channelsUnread: Int,
): Map<ThreadDestination, Int> = buildMap {
    if (inboxUnread > 0) put(ThreadDestination.Inbox, inboxUnread)
    if (channelsUnread > 0) put(ThreadDestination.Channels, channelsUnread)
}

/**
 * Persisted 界面密度 → the 3.0 row ladder. `null` (preferences not loaded yet) keeps the
 * comfortable rhythm the workspace painted before this preference was consumed.
 */
private fun threadDensityOf(density: InterfaceDensity?): ThreadDensity = when (density) {
    InterfaceDensity.COMPACT -> ThreadDensity.Compact
    InterfaceDensity.COMFORTABLE -> ThreadDensity.Comfortable
    InterfaceDensity.SPACIOUS -> ThreadDensity.Spacious
    null -> ThreadDensity.Comfortable
}

/**
 * The one 分享 action: the platform sheet when the host has one, otherwise a real copy of
 * the link. A clipboard that refuses throws, so the store reports 分享失败 instead of a
 * success nobody can see.
 */
internal fun threadShareAction(
    onShare: ((String, String) -> Unit)?,
    copyText: (String) -> Result<Unit>,
): (String, String) -> Unit = onShare ?: { _, link -> copyText(link).getOrThrow() }

/**
 * The viewer's share port, gated on a real platform sheet.
 *
 * Unlike [threadShareAction], this must stay null when the host has no sheet: the viewer
 * owns its own clipboard fallback and spells it out (已复制图片链接), so handing it the
 * copy closure would make it report 已打开分享 for a copy that never opened anything.
 */
internal fun threadImageViewerShare(
    onShare: ((String, String) -> Unit)?,
): ((String) -> Unit)? = onShare?.let { platformShare ->
    { url -> platformShare("分享图片", url) }
}
