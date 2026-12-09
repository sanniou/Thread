package ai.saniou.thread.feature.app

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.coreui.platform.ShareService
import ai.saniou.thread.app.ChallengeDependencies
import ai.saniou.thread.app.ChallengeStateHolder
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.domain.repository.BookmarkQueryRepository
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.account.AccountDependencies
import ai.saniou.thread.feature.auth.AuthOnboardingDependencies
import ai.saniou.thread.feature.article.ArticleDependencies
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.chat.ChatPorts
import ai.saniou.thread.feature.compose.ComposeDependencies
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.home.WorkbenchHomeStateHolder
import ai.saniou.thread.feature.home.WorkbenchHomeUiState
import ai.saniou.thread.feature.inbox.InboxDependencies
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.history.HistoryDependencies
import ai.saniou.thread.feature.readlater.ReadLaterDependencies
import ai.saniou.thread.feature.profile.ProfileDependencies
import ai.saniou.thread.feature.invites.InvitesDependencies
import ai.saniou.thread.feature.reader.ReaderDependencies
import ai.saniou.thread.feature.crash.CrashStateHolder
import ai.saniou.thread.feature.intake.ClipboardIntakeStore
import ai.saniou.thread.feature.links.LinkPolicyController
import ai.saniou.thread.feature.perf.ShellDiagnosticsStore
import ai.saniou.thread.feature.search.SearchDependencies
import ai.saniou.thread.feature.social.SocialDependencies
import ai.saniou.thread.feature.settings.SettingsStore
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.miniapp.MiniAppDependencies
import ai.saniou.thread.feature.store.StoreDependencies
import ai.saniou.thread.feature.topichub.TopicHubDependencies
import ai.saniou.thread.feature.wiring.DomainContentBlockFilter
import ai.saniou.thread.feature.wiring.PostBookmarkWriter
import ai.saniou.thread.feature.wiring.DomainInboxNoticePort
import ai.saniou.thread.feature.wiring.ReadLaterWriter
import ai.saniou.thread.feature.wiring.DomainWorkbenchHomeFeed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.getString
import org.kodein.di.DI
import org.kodein.di.direct
import org.kodein.di.instance
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_543fab9d19
import thread.composeapp.generated.resources.s_abe10f8a12
import thread.composeapp.generated.resources.s_cd0aecbcd0
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ai.saniou.coreui.interaction.ThreadClipboard
import ai.saniou.coreui.platform.UserDataFileService
import androidx.compose.ui.platform.UriHandler
import kotlinx.coroutines.CoroutineScope

/**
 * The host-level values the wiring needs from the composition.
 *
 * Every field is a composition-root parameter or a Compose local read once there
 * (the coroutine scope, the clipboard, the platform share/file services).
 */

/**
 * The base wiring of the composition root: repositories, the host-level stores, the
 * background coordinator and the state holders the rest of the graph hangs off.
 *
 * The `remember` calls are unchanged — same keys, same order — so moving them out of
 * the app body does not change identity, lifetime or side-effect order. The
 * lifecycle effects that start/stop a holder travel with it.
 */

internal class ThreadHostPorts(
    val di: DI,
    val attachmentPicker: AttachmentPicker?,
    val postDraftRepository: PostDraftRepository?,
    val systemNotificationService: SystemNotificationService?,
    val backgroundRefreshBridge: BackgroundRefreshBridge?,
    val crashHolder: CrashStateHolder?,
    val clipboard: ThreadClipboard,
    val userDataFileService: UserDataFileService?,
    val shareService: ShareService?,
    val uriHandler: UriHandler,
    val scope: CoroutineScope,
)

internal class ThreadCoreDependencies(
    val repositories: ThreadRepositories,
    val drafts: PostDraftRepository?,
    val contentLinks: ContentLinkRepository?,
    val settingsForHost: SettingsRepository?,
    val linkPolicy: LinkPolicyController?,
    val clipboardIntake: ClipboardIntakeStore?,
    val diagnostics: ShellDiagnosticsStore?,
    val resolvedCrashHolder: CrashStateHolder,
    val challengeHandler: UiChallengeHandler?,
    val challengeHolder: ChallengeStateHolder?,
    val refreshCycle: ThreadBackgroundRefreshCycle,
    val bootstrap: ShellBootstrapCoordinator,
    val homeFeed: DomainWorkbenchHomeFeed,
    val bookmarkQueryRepository: BookmarkQueryRepository,
    val readLaterWriter: ReadLaterWriter,
    val inboxPagingRepository: InboxPagingRepository,
    val blockFilter: DomainContentBlockFilter,
    val inboxNoticePort: DomainInboxNoticePort?,
    val homeHolder: WorkbenchHomeStateHolder,
    val homeState: WorkbenchHomeUiState,
    val bookmarkWriter: PostBookmarkWriter,
)

internal class ThreadSurfaceDependencies(
    val libraryDependencies: LibraryDependencies,
    val readLaterDependencies: ReadLaterDependencies?,
    val historyDependencies: HistoryDependencies?,
    val inboxDependencies: InboxDependencies,
    val feedDependencies: FeedDependencies,
    val socialDependencies: SocialDependencies,
    val threadDependencies: ThreadDependencies,
    val channelDependencies: ChannelDependencies,
    val topicHubDependencies: TopicHubDependencies,
    val composeDependencies: ComposeDependencies,
    val articleDependencies: ArticleDependencies,
    val readerDependencies: ReaderDependencies,
    val searchDependencies: SearchDependencies,
    val profileDependencies: ProfileDependencies,
    val accountDependencies: AccountDependencies?,
    val authOnboardingDependencies: AuthOnboardingDependencies?,
    val invitesDependencies: InvitesDependencies?,
    val miniAppDependencies: MiniAppDependencies,
    val storeDependencies: StoreDependencies,
    val chatPortsFor: (String) -> ChatPorts,
)

internal class ThreadSettingsDependencies(
    val updateDependencies: ai.saniou.thread.feature.update.UpdateDependencies?,
    val settingsStore: SettingsStore,
)

@Composable
internal fun rememberThreadCoreDependencies(
    host: ThreadHostPorts,
    scope: CoroutineScope,
): ThreadCoreDependencies {
    val repositories = remember(host.di) { resolveThreadRepositories(host.di) }

    val drafts = remember(host.di, host.postDraftRepository) {
            host.postDraftRepository ?: runCatching { host.di.direct.instance<PostDraftRepository>() }.getOrNull()
        }

    val contentLinks = remember(host.di) {
            runCatching { host.di.direct.instance<ContentLinkRepository>() }.getOrNull()
        }

    val settingsForHost = remember(host.di) {
            runCatching { host.di.direct.instance<SettingsRepository>() }.getOrNull()
        }

    val linkPolicy = remember(settingsForHost, scope) {
            LinkPolicyController(
                settings = settingsForHost,
                scope = scope,
                openExternal = { url -> runCatching { host.uriHandler.openUri(url) } },
            )
        }

    val clipboardIntake = remember(settingsForHost, scope) {
            ClipboardIntakeStore(settings = settingsForHost, scope = scope)
        }

    val diagnostics = remember(settingsForHost, scope) {
            ShellDiagnosticsStore(settings = settingsForHost, scope = scope)
        }

    val resolvedCrashHolder = remember(host.crashHolder) { host.crashHolder ?: CrashStateHolder() }

    val challengeHandler = remember(host.di) {
            runCatching { host.di.direct.instance<UiChallengeHandler>() }.getOrNull()
        }

    val challengeHolder = remember(challengeHandler, scope) {
            challengeHandler?.let { handler ->
                ChallengeStateHolder(
                    dependencies = ChallengeDependencies(
                        challengeEvents = handler.challengeEvents,
                        forwardResult = { sourceId, success, cookies ->
                            handler.onChallengeResult(sourceId, success, cookies)
                        },
                    ),
                    scope = scope,
                )
            }
        }

    LaunchedEffect(challengeHolder) { challengeHolder?.start() }
        DisposableEffect(challengeHolder) { onDispose { challengeHolder?.stop() } }

    val refreshCycle = remember(repositories) {
            ThreadBackgroundRefreshCycle(
                readerScheduler = repositories.readerScheduler,
                notificationSync = repositories.notificationSync,
                refreshTiebaInbox = repositories.tiebaInboxSync?.let { sync ->
                    { sync.refresh(maxPages = 1) }
                },
            )
        }

    val bootstrap = remember(
            repositories,
            refreshCycle,
            host.systemNotificationService,
            host.backgroundRefreshBridge,
            scope,
        ) {
            ShellBootstrapCoordinator(
                dependencies = ShellBootstrapDependencies(
                    readerScheduler = repositories.readerScheduler,
                    backgroundRefreshBridge = host.backgroundRefreshBridge,
                    fallbackRefresh = { refreshCycle.refreshOnce() },
                    observeInboxSummary = { repositories.inboxRepository.observeSummary() },
                    notificationService = host.systemNotificationService,
                    notificationTexts = ShellNotificationTextResolver { text ->
                        when (text) {
                            ShellNotificationText.InboxTitle -> getString(Res.string.s_cd0aecbcd0)
                            ShellNotificationText.SingleUnread -> getString(Res.string.s_543fab9d19)
                            is ShellNotificationText.MultipleUnread ->
                                getString(Res.string.s_abe10f8a12, text.delta)
                        }
                    },
                    notificationSync = repositories.notificationSync,
                    // One sync pass writes rows one at a time; fold that burst into one
                    // notification carrying the total delta instead of one per row.
                    notificationCoalesceMillis = 1_000L,
                ),
                scope = scope,
            )
        }

    DisposableEffect(bootstrap) {
            bootstrap.start()
            onDispose { bootstrap.stop() }
        }

    val homeFeed = remember(repositories) {
            DomainWorkbenchHomeFeed(
                sourceRepository = repositories.sourceRepository,
                inboxRepository = repositories.inboxRepository,
                historyRepository = repositories.historyRepository,
                activityCenterRepository = repositories.activityCenterRepository,
            )
        }

    val bookmarkQueryRepository = remember(repositories.bookmarkRepository) {
            repositories.bookmarkRepository as BookmarkQueryRepository
        }

    val readLaterWriter = remember(repositories.readLaterRepository) {
            ReadLaterWriter(repositories.readLaterRepository)
        }

    val inboxPagingRepository = remember(repositories.inboxRepository) {
            repositories.inboxRepository as InboxPagingRepository
        }

    val blockFilter = remember(repositories.contentBlockRepository) {
            DomainContentBlockFilter(repositories.contentBlockRepository)
        }

    val inboxNoticePort = remember(
            repositories.getNoticeUseCase,
            repositories.markNoticeAsReadUseCase,
        ) {
            val getNotice = repositories.getNoticeUseCase
            val markRead = repositories.markNoticeAsReadUseCase
            if (getNotice != null && markRead != null) {
                DomainInboxNoticePort(getNotice, markRead)
            } else {
                null
            }
        }

    val homeHolder = remember(homeFeed, scope) { WorkbenchHomeStateHolder(homeFeed, scope) }

    DisposableEffect(homeHolder) {
            homeHolder.start()
            onDispose { homeHolder.stop() }
        }

    val homeState by homeHolder.state.collectAsState()

    val bookmarkWriter = remember(repositories.bookmarkRepository, repositories.connectorRegistry) {
            PostBookmarkWriter(
                bookmarkRepository = repositories.bookmarkRepository,
                registry = repositories.connectorRegistry,
            )
        }

    return ThreadCoreDependencies(
        repositories = repositories,
        drafts = drafts,
        contentLinks = contentLinks,
        settingsForHost = settingsForHost,
        linkPolicy = linkPolicy,
        clipboardIntake = clipboardIntake,
        diagnostics = diagnostics,
        resolvedCrashHolder = resolvedCrashHolder,
        challengeHandler = challengeHandler,
        challengeHolder = challengeHolder,
        refreshCycle = refreshCycle,
        bootstrap = bootstrap,
        homeFeed = homeFeed,
        bookmarkQueryRepository = bookmarkQueryRepository,
        readLaterWriter = readLaterWriter,
        inboxPagingRepository = inboxPagingRepository,
        blockFilter = blockFilter,
        inboxNoticePort = inboxNoticePort,
        homeHolder = homeHolder,
        homeState = homeState,
        bookmarkWriter = bookmarkWriter,
    )
}
