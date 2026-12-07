package ai.saniou.thread.v2.app

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.v2.primitives.rememberThreadToastHostState
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.v2.account.AccountDependenciesV2
import ai.saniou.thread.v2.account.AccountEventV2
import ai.saniou.thread.v2.account.AccountFocusV2
import ai.saniou.thread.v2.account.AccountStateV2
import ai.saniou.thread.v2.account.AccountStoreV2
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.auth.AuthOnboardingDependenciesV2
import ai.saniou.thread.v2.auth.AuthOnboardingEventV2
import ai.saniou.thread.v2.auth.AuthOnboardingStateV2
import ai.saniou.thread.v2.auth.AuthOnboardingStoreV2
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.chat.ChatPortsV2
import ai.saniou.thread.v2.compose.ComposeBackGuardV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.compose.ComposeResultV2
import ai.saniou.thread.v2.crash.CrashStateHolderV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.history.HistoryDependenciesV2
import ai.saniou.thread.v2.home.WorkbenchHomeUiState
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxQuickPanelSizeV2
import ai.saniou.thread.v2.inbox.InboxStoreV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStoreV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibrarySectionV2
import ai.saniou.thread.v2.links.LinkPolicyControllerV2
import ai.saniou.thread.v2.miniapp.MiniAppDependenciesV2
import ai.saniou.thread.v2.perf.ShellDiagnosticsStoreV2
import ai.saniou.thread.v2.profile.ProfileDependenciesV2
import ai.saniou.thread.v2.reader.ReaderDependenciesV2
import ai.saniou.thread.v2.readlater.ReadLaterDependenciesV2
import ai.saniou.thread.v2.search.SearchDependenciesV2
import ai.saniou.thread.v2.settings.SettingsAppearanceV2
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SettingsStoreV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.shell.WorkbenchStrings
import ai.saniou.thread.v2.shell.reduceWorkbenchNav
import ai.saniou.thread.v2.shell.workbenchWidthClass
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.store.StoreDependenciesV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import ai.saniou.thread.v2.update.UpdateDependenciesV2
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import org.kodein.di.DI
import org.kodein.di.direct
import org.kodein.di.instance



// shell host

/**
 * Shell host with injected state and ports. Kept free of DI so tests and previews
 * can render the real shell/home/feed/thread stack without constructing the app
 * graph.
 *
 * Navigation is owned here: every shell/home/feed intent goes through
 * [reduceWorkbenchNav], and feed rows are intercepted so opening a row pushes the
 * thread route onto the current destination stack.
 */
@Composable
fun ThreadV2ShellHost(
    homeState: WorkbenchHomeUiState,
    sources: List<ThreadV2Source>,
    feedDependencies: FeedDependenciesV2,
    threadDependencies: ThreadDependenciesV2,
    /** Social timeline/detail port; [SocialDependenciesV2.Empty] keeps the surface honest-empty. */
    socialDependencies: SocialDependenciesV2 = SocialDependenciesV2.Empty,
    channelDependencies: ChannelDependenciesV2 = ChannelDependenciesV2.Empty,
    topicHubDependencies: TopicHubDependenciesV2 = TopicHubDependenciesV2.Empty,
    /** 应用广场端口；[MiniAppDependenciesV2.Unavailable] 让入口完全消失。 */
    miniAppDependencies: MiniAppDependenciesV2 = MiniAppDependenciesV2.Unavailable,
    /**
     * 商城端口；[StoreDependenciesV2.Unavailable] 让入口完全消失。入口还要过运行时
     * 探测：能力位 + 连接器 + `probe()` 三条都成立才渲染。
     */
    storeDependencies: StoreDependenciesV2 = StoreDependenciesV2.Unavailable,
    composeDependencies: ComposeDependenciesV2 = ComposeDependenciesV2.Empty,
    libraryDependencies: LibraryDependenciesV2,
    inboxDependencies: InboxDependenciesV2,
    /** Real retry/enable executor for Home activity rows; null hides their action. */
    productActionExecutor: ProductActionExecutor? = null,
    /** Clears completed activity records; null reports that the host has no center. */
    clearCompletedActivities: (suspend () -> Unit)? = null,
    /** Library 历史 tab; null keeps the tab honest-empty on hosts without it. */
    historyDependencies: HistoryDependenciesV2? = null,
    /** Library 稍后读 tab; null keeps the tab honest-empty on hosts without it. */
    readLaterDependencies: ReadLaterDependenciesV2? = null,
    /** Real 稍后读 row count for the floating entry; 0 hides it. */
    readLaterCount: Long = 0L,
    articleDependencies: ArticleDependenciesV2 = ArticleDependenciesV2.Empty,
    readerDependencies: ReaderDependenciesV2 = ReaderDependenciesV2.Empty,
    searchDependencies: SearchDependenciesV2 = SearchDependenciesV2.Empty,
    profileDependencies: ProfileDependenciesV2 = ProfileDependenciesV2.Empty,
    modifier: Modifier = Modifier,
    strings: WorkbenchStrings = WorkbenchStrings.Default,
    initialNavState: WorkbenchNavState = WorkbenchNavState(),
    appearance: SettingsAppearanceV2 = SettingsAppearanceV2.Default,
    settingsDependencies: SettingsDependenciesV2? = null,
    settingsStore: SettingsStoreV2? = null,
    /** Release checks; null hides the About 检查更新 row instead of faking one. */
    updateDependencies: ai.saniou.thread.v2.update.UpdateDependenciesV2? = null,
    /**
     * 第三方服务 consent. Null keeps the disclosure from ever appearing (preview/test
     * hosts); the production graph always passes the real repository.
     */
    consentRepository: ai.saniou.thread.domain.repository.ConsentRepository? = null,
    accountDependencies: AccountDependenciesV2? = null,
    accountStore: AccountStoreV2? = null,
    /** First-run decision port; null keeps the overlay from ever appearing. */
    authOnboarding: AuthOnboardingDependenciesV2? = null,
    invitesDependencies: InvitesDependenciesV2? = null,
    /**
     * Outbound-link policy: risk tiers, the confirm sheet and the remembered
     * default. Null means every outbound link goes straight to the OS handler,
     * which is the pre-1.19 behaviour — a host that wants the confirm must pass one.
     */
    linkPolicy: LinkPolicyControllerV2? = null,
    /** Clipboard offer; null keeps the app from ever reading the clipboard. */
    clipboardIntake: ClipboardIntakeStoreV2? = null,
    /** Diagnostics switches (frame overlay); null leaves the overlay unreachable. */
    diagnostics: ShellDiagnosticsStoreV2? = null,
    /** Render-failure holder; null keeps the shell boundary-free. */
    crashHolder: CrashStateHolderV2? = null,
    chatPortsFor: (String) -> ChatPortsV2 = EmptyChatPortsFor,
    onHomeRefresh: () -> Unit = {},
    /** Observation point for hosts that persist navigation; called for every new state. */
    onNavChange: ((WorkbenchNavState) -> Unit)? = null,
    /** Entry bus for deep links and notification clicks; null keeps the host entry-free. */
    appEntryController: AppEntryController? = null,
    /** Real link resolver for http(s) entries; null ignores them with a visible reason. */
    contentLinks: ContentLinkRepository? = null,
    /** External-open path for links that do not address local content. */
    onOpenExternal: ((String) -> Unit)? = null,
    /**
     * Pending Cloudflare verification. The network layer suspends the failing request
     * until a surface answers, so a host that never renders this deadlocks the source;
     * null keeps the host challenge-free (tests/previews).
     */
    challenge: UiChallengeHandler.ChallengeRequest? = null,
    onDismissChallenge: () -> Unit = {},
    onChallengeSuccess: (String) -> Unit = {},
) {
    var nav by remember(initialNavState) { mutableStateOf(initialNavState) }

    var inboxQuickPanelOpen by remember { mutableStateOf(false) }
    val toastHost = rememberThreadToastHostState()
    val uriHandler = LocalUriHandler.current
    val openExternal = remember(uriHandler, onOpenExternal) {
        onOpenExternal ?: { url: String -> runCatching { uriHandler.openUri(url) } }
    }

    // Link policy, clipboard intake and diagnostics are host-owned singletons: they
    // are started once here, not per page, so a page change cannot restart a
    // persisted preference or re-read the clipboard.
    val hostScope = rememberCoroutineScope()
    LaunchedEffect(linkPolicy) { linkPolicy?.start() }
    LaunchedEffect(clipboardIntake) { clipboardIntake?.start() }
    LaunchedEffect(diagnostics) { diagnostics?.start() }

    val currentOnNavChange = rememberUpdatedState(onNavChange)
    LaunchedEffect(nav) { currentOnNavChange.value?.invoke(nav) }

    // The 社交 scope is a real route inside the Feed destination: the list pane
    // shows the social timeline while that route is on the stack, and the post
    // route keeps the timeline in the list pane and opens the detail beside it.
    val socialScope = nav.currentStack.any {
        it.name == WorkbenchRoutes.Social || it.name == WorkbenchRoutes.SocialPost
    }

    // Library tabs are routes inside the Library destination (spec §6.8), so the
    // top route names the tab and there is no sixth primary destination.
    val librarySection = LibrarySectionV2.fromRouteName(nav.topRoute.name)

    // The account store lives above the sheet so the shell chrome can show the
    // current account while the overlay is closed. One instance per host.
    val accountScope = rememberCoroutineScope()
    val resolvedAccountStore = remember(accountDependencies, accountStore, accountScope) {
        accountStore ?: accountDependencies?.let { dependencies ->
            AccountStoreV2(dependencies, accountScope)
        }
    }
    LaunchedEffect(resolvedAccountStore) { resolvedAccountStore?.start() }
    DisposableEffect(resolvedAccountStore) {
        onDispose { resolvedAccountStore?.stop() }
    }
    val accountState: AccountStateV2? = resolvedAccountStore?.let { store ->
        val current by store.state.collectAsState()
        current
    }
    val onboardingStore = remember(authOnboarding, accountScope) {
        authOnboarding?.let { AuthOnboardingStoreV2(it, accountScope) }
    }
    LaunchedEffect(onboardingStore) { onboardingStore?.start() }
    val onboardingState: AuthOnboardingStateV2? = onboardingStore?.let { store ->
        val current by store.state.collectAsState()
        current
    }
    // 登录账户 only opens the account overlay; the overlay owns the credential.
    LaunchedEffect(onboardingState?.pendingLoginSourceId) {
        val sourceId = onboardingState?.pendingLoginSourceId ?: return@LaunchedEffect
        resolvedAccountStore?.dispatch(AccountEventV2.Open(sourceId = sourceId))
        onboardingStore?.dispatch(AuthOnboardingEventV2.LoginHandled)
    }

    // Quick panel: one InboxStoreV2 over the same repository, started only while the
    // panel is open. It is a real 8-row page, not a second list maintained by hand.
    val shellScope = rememberCoroutineScope()

    // Clipboard offer and diagnostics are plain state flows read by the shell.
    val clipboardState = clipboardIntake?.let { store ->
        val current by store.state.collectAsState()
        current
    }
    val diagnosticsState = diagnostics?.let { store ->
        val current by store.state.collectAsState()
        current
    }
    val linkPolicyState = linkPolicy?.let { controller ->
        val current by controller.state.collectAsState()
        current
    }

    /**
     * Entry gating: an account store that has not loaded yet means the shell cannot
     * yet say which source/account a link belongs to. A host with no account store
     * (tests, previews, a graph without accounts) is ready immediately — otherwise
     * the gate would silently disable deep links for those hosts.
     */
    val sessionReadyForEntries = accountState?.loaded ?: true
    val inboxQuickStore = remember(inboxDependencies, shellScope) {
        InboxStoreV2(
            dependencies = inboxDependencies,
            scope = shellScope,
            pageSize = InboxQuickPanelSizeV2,
            toastHost = toastHost,
        )
    }
    LaunchedEffect(inboxQuickPanelOpen, inboxQuickStore) {
        if (inboxQuickPanelOpen) inboxQuickStore.start() else inboxQuickStore.stop()
    }
    DisposableEffect(inboxQuickStore) { onDispose { inboxQuickStore.stop() } }
    val inboxQuickState by inboxQuickStore.state.collectAsState()



    ThreadV2AppReadingEnvironmentV2(appearance) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val widthClass = workbenchWidthClass(maxWidth)

        // The Compose route binds an unsaved-changes guard: a shell back/Esc asks the
        // page first, and a `true` answer means the page opened its discard confirm.
        val composeBackGuard = remember { ComposeBackGuardV2() }

        fun dispatch(action: WorkbenchAction) {
            if (action == WorkbenchAction.Back && composeBackGuard.intercept()) return
            nav = reduceWorkbenchNav(nav, action, widthClass)
        }

        // One collector for the app's whole lifetime, gated on session readiness:
        // the account store loads asynchronously, and an entry applied before it
        // finishes lands on a shell whose source/account selection is still the
        // default. The controller is a buffered queue, so gating delays entries
        // instead of dropping them. `WorkbenchEntryHostV2` owns the whole rule.
        WorkbenchEntryHostV2(
            controller = appEntryController,
            contentLinks = contentLinks,
            strings = strings,
            sessionReady = sessionReadyForEntries,
            onDispatch = ::dispatch,
            // Every outbound link from an entry goes through the policy when the host
            // installed one; a host without a policy keeps the direct OS handoff.
            onOpenExternal = { url ->
                val policy = linkPolicy
                if (policy != null) policy.request(url) else openExternal(url)
            },
            onUnsupported = { message -> toastHost.show(message) },
        )

        fun openCompose() {
            // Preselect the channel only when the current nav actually names one; the
            // source comes from the shell selection and is passed to the page.
            val top = nav.topRoute
            val channelId = top.arguments["channel"].takeIf {
                top.name == WorkbenchRoutes.Channel || top.name == WorkbenchRoutes.Compose
            }
            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.compose(channelId)))
        }

        fun finishCompose(result: ComposeResultV2?) {
            val popped = reduceWorkbenchNav(nav, WorkbenchAction.Back, widthClass)
            val topicId = result?.topicId
            if (result == null) {
                nav = popped
                return
            }
            if (topicId == null) {
                // Created, but the connector did not return a topic id: land on the
                // real channel browser instead of a route that cannot be addressed.
                nav = reduceWorkbenchNav(
                    popped,
                    WorkbenchAction.SelectDestination(WorkbenchDestination.Channels),
                    widthClass,
                )
                return
            }
            val sourceId = result.sourceId.ifBlank { nav.sourceId }
                .ifBlank { sources.firstOrNull()?.id.orEmpty() }
            if (sourceId.isBlank()) {
                nav = popped
                return
            }
            val selected = reduceWorkbenchNav(popped, WorkbenchAction.SelectSource(sourceId), widthClass)
            nav = reduceWorkbenchNav(
                selected,
                WorkbenchAction.OpenRoute(WorkbenchRoutes.thread(sourceId, topicId)),
                widthClass,
            )
        }

        val firstSourceId = sources.firstOrNull()?.id
        LaunchedEffect(firstSourceId, sources) {
            val target = firstSourceId ?: return@LaunchedEffect
            // A restored nav may name a source that is no longer in the catalog
            // (uninstalled provider, renamed id). Re-point it at a real source
            // instead of rendering a page for an unknown source.
            if (nav.sourceId.isBlank() || sources.none { it.id == nav.sourceId }) {
                nav = reduceWorkbenchNav(
                    nav,
                    WorkbenchAction.SelectSource(target),
                    widthClass,
                )
            }
        }

        val wiring = rememberThreadV2ShellWiring(
            nav = nav,
            sources = sources,
            dispatch = ::dispatch,
            firstSourceId = firstSourceId,
            feedDependencies = feedDependencies,
            socialDependencies = socialDependencies,
            channelDependencies = channelDependencies,
            miniAppDependencies = miniAppDependencies,
            storeDependencies = storeDependencies,
            libraryDependencies = libraryDependencies,
            historyDependencies = historyDependencies,
            readLaterDependencies = readLaterDependencies,
            inboxDependencies = inboxDependencies,
            readerDependencies = readerDependencies,
            searchDependencies = searchDependencies,
            profileDependencies = profileDependencies,
            chatPortsFor = chatPortsFor,
            onDispatch = { action -> dispatch(action) },
        )

        val chrome = remember(
            nav,
            sources,
            strings,
            homeState.refreshing,
            accountState,
            wiring.storeEntry,
        ) {
            buildChrome(
                nav = nav,
                sources = sources,
                strings = strings,
                refreshing = homeState.refreshing,
                account = accountState?.workbenchAccount(nav.sourceId),
                storeEntry = wiring.storeEntry,
            )
        }

        fun openAccount(focus: AccountFocusV2) {
            val store = resolvedAccountStore ?: return
            // Stay consistent with the avatar: when this source is signed out the
            // chrome shows another source's current account, so the sheet opens
            // that source (its tab is still one click away).
            val shown = accountState?.chromeAccountFor(nav.sourceId)
            store.dispatch(
                AccountEventV2.Open(
                    sourceId = shown?.sourceId ?: nav.sourceId.takeIf { it.isNotBlank() },
                    focus = focus,
                ),
            )
        }


        val list: @Composable () -> Unit = {
            ThreadV2ListSlot(
                nav = nav,
                strings = strings,
                dispatch = ::dispatch,
                firstSourceId = firstSourceId,
                homeState = homeState,
                onHomeRefresh = onHomeRefresh,
                productActionExecutor = productActionExecutor,
                clearCompletedActivities = clearCompletedActivities,
                shellScope = shellScope,
                toastHost = toastHost,
                librarySection = librarySection,
                socialScope = socialScope,
                chatInitialState = wiring.chatInitialState,
                openCompose = ::openCompose,
                wiring = wiring,
            )
        }
        val reading: @Composable () -> Unit = {
            ThreadV2ReadingSlot(
                nav = nav,
                sources = sources,
                strings = strings,
                dispatch = ::dispatch,
                firstSourceId = firstSourceId,
                widthClass = widthClass,
                openExternal = { url -> openExternal(url) },
                librarySection = librarySection,
                composeBackGuard = composeBackGuard,
                finishCompose = { result -> finishCompose(result) },
                accountState = accountState,
                updateDependencies = updateDependencies,
                threadDependencies = threadDependencies,
                topicHubDependencies = topicHubDependencies,
                composeDependencies = composeDependencies,
                articleDependencies = articleDependencies,
                invitesDependencies = invitesDependencies,
                settingsDependencies = settingsDependencies,
                settingsStore = settingsStore,
                wiring = wiring,
            )
        }

        ThreadV2ShellFrame(
            nav = nav,
            chrome = chrome,
            strings = strings,
            appearance = appearance,
            crashHolder = crashHolder,
            toastHost = toastHost,
            diagnostics = diagnostics,
            diagnosticsState = diagnosticsState,
            linkPolicy = linkPolicy,
            clipboardIntake = clipboardIntake,
            clipboardState = clipboardState,
            readLaterCount = readLaterCount,
            challenge = challenge,
            onDismissChallenge = onDismissChallenge,
            onChallengeSuccess = onChallengeSuccess,
            maxWidth = maxWidth,
            dispatch = ::dispatch,
            accountState = accountState,
            widthClass = widthClass,
            firstSourceId = firstSourceId,
            homeState = homeState,
            onHomeRefresh = onHomeRefresh,
            productActionExecutor = productActionExecutor,
            clearCompletedActivities = clearCompletedActivities,
            shellScope = shellScope,
            librarySection = librarySection,
            socialScope = socialScope,
            sources = sources,
            openExternal = { url -> openExternal(url) },
            composeBackGuard = composeBackGuard,
            finishCompose = { result -> finishCompose(result) },
            updateDependencies = updateDependencies,
            threadDependencies = threadDependencies,
            topicHubDependencies = topicHubDependencies,
            composeDependencies = composeDependencies,
            articleDependencies = articleDependencies,
            invitesDependencies = invitesDependencies,
            settingsDependencies = settingsDependencies,
            settingsStore = settingsStore,
            wiring = wiring,
            openCompose = ::openCompose,
            openAccount = ::openAccount,
            inboxQuickPanelOpen = inboxQuickPanelOpen,
            onToggleInboxQuickPanel = { inboxQuickPanelOpen = !inboxQuickPanelOpen },
            list = list,
            reading = reading,
        )
    ThreadV2AppSheets(
        maxWidth = maxWidth,
        maxHeight = maxHeight,
        appearance = appearance,
        resolvedAccountStore = resolvedAccountStore,
        accountState = accountState,
        onboardingStore = onboardingStore,
        onboardingState = onboardingState,
        inboxQuickPanelOpen = inboxQuickPanelOpen,
        inboxQuickState = inboxQuickState,
        inboxQuickStore = inboxQuickStore,
        consentRepository = consentRepository,
        onQuickPanelClose = { inboxQuickPanelOpen = false },
        onQuickPanelViewAll = {
            inboxQuickPanelOpen = false
            dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox))
        },
        onQuickPanelOpenItem = { item ->
            inboxQuickPanelOpen = false
            val route = inboxRoute(item)
            if (route != null) {
                dispatch(WorkbenchAction.OpenRoute(route))
            } else {
                dispatch(WorkbenchAction.SelectItem(item.id))
                dispatch(
                    WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox),
                )
            }
        },
    )
    }
    }
}
