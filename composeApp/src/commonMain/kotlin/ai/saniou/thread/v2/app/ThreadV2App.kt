package ai.saniou.thread.v2.app

import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.platform.LocalUserDataFileService
import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.coreui.platform.LocalShareService
import ai.saniou.coreui.platform.LocalMediaFileService
import ai.saniou.coreui.v2.media.LocalThreadMediaPlaybackV2
import ai.saniou.coreui.v2.primitives.LocalThreadImageUrlTransformer
import ai.saniou.thread.domain.model.block.ContentBlockPreferences
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.v2.media.rememberPlatformMediaFileServiceV2
import ai.saniou.thread.v2.media.rememberPlatformMediaPlaybackV2
import ai.saniou.thread.v2.shell.WorkbenchNavTextStoreV2
import ai.saniou.thread.v2.crash.CrashStateHolderV2
import ai.saniou.thread.v2.settings.LocalWindowTranslucencyV2
import ai.saniou.thread.v2.settings.WindowTranslucencyV2
import ai.saniou.thread.v2.block.LocalBlockHideModeV2
import ai.saniou.thread.v2.wiring.imageUrlTransformer
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.instance
@Composable
fun ThreadV2App(
    di: DI,
    attachmentPicker: AttachmentPicker? = null,
    postDraftRepository: PostDraftRepository? = null,
    navStore: WorkbenchNavTextStoreV2? = null,
    /** OS notification surface; null keeps the shell notification-free (tests/previews). */
    systemNotificationService: SystemNotificationService? = null,
    /** Platform lifecycle bridge; null installs the fixed-interval fallback over the real cycle. */
    backgroundRefreshBridge: BackgroundRefreshBridge? = null,
    /** Launch/notification entry bus; the desktop shell enqueues launch args here. */
    appEntryController: AppEntryController? = null,
    /**
     * Render-failure holder. The desktop window creates it *outside* the window
     * composition so its `WindowExceptionHandler` can report into the same instance
     * the shell boundary renders from; null keeps the app boundary-free.
     */
    crashHolder: CrashStateHolderV2? = null,
    /** Real desktop window backend for 外观 -> 窗口不透明度; null keeps the content opaque. */
    windowTranslucency: WindowTranslucencyV2? = null,
) {
    val clipboard = rememberThreadClipboard()
    val userDataFileService = LocalUserDataFileService.current
    val shareService = LocalShareService.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val host = remember(
        di,
        attachmentPicker,
        postDraftRepository,
        systemNotificationService,
        backgroundRefreshBridge,
        crashHolder,
        clipboard,
        userDataFileService,
        shareService,
        uriHandler,
        scope,
    ) {
        ThreadV2HostPorts(
            di = di,
            attachmentPicker = attachmentPicker,
            postDraftRepository = postDraftRepository,
            systemNotificationService = systemNotificationService,
            backgroundRefreshBridge = backgroundRefreshBridge,
            crashHolder = crashHolder,
            clipboard = clipboard,
            userDataFileService = userDataFileService,
            shareService = shareService,
            uriHandler = uriHandler,
            scope = scope,
        )
    }
    val core = rememberThreadV2CoreDependencies(host, scope)
    val sources = rememberThreadV2Sources(
        core.repositories.sourceRepository,
        core.repositories.inboxRepository,
    )
    // The 稍后读 bubble reads the repository's own count, so it cannot drift from
    // the queue page; a failed read keeps the last value instead of flashing 0.
    val readLaterCount by remember(core.repositories.readLaterRepository) {
        core.repositories.readLaterRepository.observeCount()
    }.collectAsState(initial = 0L)
    // Restored navigation is the shell's first frame: no flash of Home before the
    // persisted destination appears. A host without a store keeps the defaults, so
    // mobile/preview callers are unaffected; closing the window flushes the last
    // debounced write.
    val navSession = rememberWorkbenchNavSessionV2(navStore, scope)
    val challengeState = core.challengeHolder?.let { holder ->
        val current by holder.state.collectAsState()
        current
    }
    // 屏蔽规则 -> 提示条 / 完全隐藏, observed once at the root and provided downward.
    val blockPreferences by remember(core.repositories.contentBlockPreferencesRepository) {
        core.repositories.contentBlockPreferencesRepository.observe()
    }.collectAsState(ContentBlockPreferences.Default)
    val surface = rememberThreadV2SurfaceDependencies(host, core)
    val settingsDependencies = rememberThreadV2SettingsPorts(host, core)
    val settings = rememberThreadV2SettingsDependencies(host, core, settingsDependencies)
    val settingsState by settings.settingsStore.state.collectAsState()
    // 主题「跟随系统」: this is the one place the platform preference is read; the
    // settings store only persists the choice and cannot see the OS theme.
    val systemInDarkTheme = isSystemInDarkTheme()
    // Recomputed when the persisted network settings change, so toggling the CDN
    // rewrites subsequent image requests without restarting the app.
    val imageUrlTransformer = remember(
        settingsState.network.settings.imageCdnEnabled,
        settingsState.network.settings.imageCdnBase,
    ) {
        settingsState.network.settings.imageUrlTransformer()
    }

    // Real platform ports for media: the desktop player (JCEF element) and the
    // save/copy path. A target that returns null here hides those actions instead
    // of showing a control that cannot work.
    val mediaPlayback = rememberPlatformMediaPlaybackV2()
    val mediaFileService = rememberPlatformMediaFileServiceV2(core.repositories.networkPolicy)
    val appearance = settingsState.appearanceFor(systemDark = systemInDarkTheme)

    CompositionLocalProvider(
        LocalThreadImageUrlTransformer provides imageUrlTransformer,
        LocalThreadMediaPlaybackV2 provides mediaPlayback,
        LocalMediaFileService provides mediaFileService,
        // 屏蔽规则 -> 提示条 / 完全隐藏. Provided once, obeyed by every surface.
        LocalBlockHideModeV2 provides blockPreferences.hideMode,
        // 窗口不透明度: the desktop window implements the port; a host without one
        // renders no opacity row and paints the content opaque.
        LocalWindowTranslucencyV2 provides windowTranslucency,
    ) {
        ThreadV2AppReadingEnvironmentV2(appearance) {
            WindowOpacityHostV2(opacity = appearance.windowOpacity) {
                ThreadV2ShellHost(
                    homeState = core.homeState,
                    sources = sources,
                    feedDependencies = surface.feedDependencies,
                    socialDependencies = surface.socialDependencies,
                    threadDependencies = surface.threadDependencies,
                    channelDependencies = surface.channelDependencies,
                    topicHubDependencies = surface.topicHubDependencies,
                    miniAppDependencies = surface.miniAppDependencies,
                    storeDependencies = surface.storeDependencies,
                    composeDependencies = surface.composeDependencies,
                    libraryDependencies = surface.libraryDependencies,
                    historyDependencies = surface.historyDependencies,
                    readLaterDependencies = surface.readLaterDependencies,
                    readLaterCount = readLaterCount,
                    inboxDependencies = surface.inboxDependencies,
                    productActionExecutor = core.repositories.productActionExecutor,
                    clearCompletedActivities = core.repositories.activityCenterRepository?.let { center ->
                        { center.clearCompletedActions() }
                    },
                    articleDependencies = surface.articleDependencies,
                    readerDependencies = surface.readerDependencies,
                    searchDependencies = surface.searchDependencies,
                    profileDependencies = surface.profileDependencies,
                    appearance = appearance,
                    settingsDependencies = settingsDependencies,
                    settingsStore = settings.settingsStore,
                    updateDependencies = settings.updateDependencies,
                    consentRepository = core.repositories.consentRepository,
                    accountDependencies = surface.accountDependencies,
                    authOnboarding = surface.authOnboardingDependencies,
                    invitesDependencies = surface.invitesDependencies,
                    chatPortsFor = surface.chatPortsFor,
                    onHomeRefresh = core.homeHolder::refresh,
                    initialNavState = navSession.initialState,
                    onNavChange = navSession.onNavChange,
                    appEntryController = appEntryController,
                    contentLinks = core.contentLinks,
                    onOpenExternal = { url -> runCatching { uriHandler.openUri(url) } },
                    // The production graph always installs all four host-level stores; a
                    // test/preview host passes them explicitly or gets the old behaviour.
                    linkPolicy = core.linkPolicy,
                    clipboardIntake = core.clipboardIntake,
                    diagnostics = core.diagnostics,
                    crashHolder = core.resolvedCrashHolder,
                    challenge = challengeState,
                    onDismissChallenge = { core.challengeHolder?.dismiss() },
                    onChallengeSuccess = { cookies -> core.challengeHolder?.complete(cookies) },
                )
            }
        }
    }
}
