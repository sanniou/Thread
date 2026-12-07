package ai.saniou.thread.v2.app

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.forum.workflow.post.AttachmentPicker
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
import ai.saniou.thread.v2.account.AccountDependenciesV2
import ai.saniou.thread.v2.auth.AuthOnboardingDependenciesV2
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.chat.ChatPortsV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.home.WorkbenchHomeStateHolder
import ai.saniou.thread.v2.home.WorkbenchHomeUiState
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.history.HistoryDependenciesV2
import ai.saniou.thread.v2.readlater.ReadLaterDependenciesV2
import ai.saniou.thread.v2.profile.ProfileDependenciesV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.reader.ReaderDependenciesV2
import ai.saniou.thread.v2.crash.CrashStateHolderV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStoreV2
import ai.saniou.thread.v2.links.LinkPolicyControllerV2
import ai.saniou.thread.v2.perf.ShellDiagnosticsStoreV2
import ai.saniou.thread.v2.search.SearchDependenciesV2
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.settings.SettingsStoreV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.miniapp.MiniAppDependenciesV2
import ai.saniou.thread.v2.store.StoreDependenciesV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import ai.saniou.thread.v2.wiring.DomainContentBlockFilterV2
import ai.saniou.thread.v2.wiring.PostBookmarkWriterV2
import ai.saniou.thread.v2.wiring.DomainInboxNoticePortV2
import ai.saniou.thread.v2.wiring.ReadLaterWriterV2
import ai.saniou.thread.v2.wiring.DomainWorkbenchHomeFeed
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
 * Every field is a [ThreadV2App] parameter or a Compose local read once in that
 * composable (the coroutine scope, the clipboard, the platform share/file services).
 */

/**
 * The base wiring of the composition root: repositories, the host-level stores, the
 * background coordinator and the state holders the rest of the graph hangs off.
 *
 * The `remember` calls are unchanged — same keys, same order — so moving them out of
 * the [ThreadV2App] body does not change identity, lifetime or side-effect order. The
 * lifecycle effects that start/stop a holder travel with it.
 */

internal class ThreadV2HostPorts(
    val di: DI,
    val attachmentPicker: AttachmentPicker?,
    val postDraftRepository: PostDraftRepository?,
    val systemNotificationService: SystemNotificationService?,
    val backgroundRefreshBridge: BackgroundRefreshBridge?,
    val crashHolder: CrashStateHolderV2?,
    val clipboard: ThreadClipboard,
    val userDataFileService: UserDataFileService?,
    val shareService: ShareService?,
    val uriHandler: UriHandler,
    val scope: CoroutineScope,
)

internal class ThreadV2CoreDependencies(
    val repositories: ThreadV2Repositories,
    val drafts: PostDraftRepository?,
    val contentLinks: ContentLinkRepository?,
    val settingsForHost: SettingsRepository?,
    val linkPolicy: LinkPolicyControllerV2?,
    val clipboardIntake: ClipboardIntakeStoreV2?,
    val diagnostics: ShellDiagnosticsStoreV2?,
    val resolvedCrashHolder: CrashStateHolderV2,
    val challengeHandler: UiChallengeHandler?,
    val challengeHolder: ChallengeStateHolder?,
    val refreshCycle: ThreadV2BackgroundRefreshCycle,
    val bootstrap: ShellBootstrapCoordinator,
    val homeFeed: DomainWorkbenchHomeFeed,
    val bookmarkQueryRepository: BookmarkQueryRepository,
    val readLaterWriter: ReadLaterWriterV2,
    val inboxPagingRepository: InboxPagingRepository,
    val blockFilter: DomainContentBlockFilterV2,
    val inboxNoticePort: DomainInboxNoticePortV2?,
    val homeHolder: WorkbenchHomeStateHolder,
    val homeState: WorkbenchHomeUiState,
    val bookmarkWriter: PostBookmarkWriterV2,
)

internal class ThreadV2SurfaceDependencies(
    val libraryDependencies: LibraryDependenciesV2,
    val readLaterDependencies: ReadLaterDependenciesV2?,
    val historyDependencies: HistoryDependenciesV2?,
    val inboxDependencies: InboxDependenciesV2,
    val feedDependencies: FeedDependenciesV2,
    val socialDependencies: SocialDependenciesV2,
    val threadDependencies: ThreadDependenciesV2,
    val channelDependencies: ChannelDependenciesV2,
    val topicHubDependencies: TopicHubDependenciesV2,
    val composeDependencies: ComposeDependenciesV2,
    val articleDependencies: ArticleDependenciesV2,
    val readerDependencies: ReaderDependenciesV2,
    val searchDependencies: SearchDependenciesV2,
    val profileDependencies: ProfileDependenciesV2,
    val accountDependencies: AccountDependenciesV2?,
    val authOnboardingDependencies: AuthOnboardingDependenciesV2?,
    val invitesDependencies: InvitesDependenciesV2?,
    val miniAppDependencies: MiniAppDependenciesV2,
    val storeDependencies: StoreDependenciesV2,
    val chatPortsFor: (String) -> ChatPortsV2,
)

internal class ThreadV2SettingsDependencies(
    val updateDependencies: ai.saniou.thread.v2.update.UpdateDependenciesV2?,
    val settingsStore: SettingsStoreV2,
)

@Composable
internal fun rememberThreadV2CoreDependencies(
    host: ThreadV2HostPorts,
    scope: CoroutineScope,
): ThreadV2CoreDependencies {
    val repositories = remember(host.di) { resolveThreadV2Repositories(host.di) }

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
            LinkPolicyControllerV2(
                settings = settingsForHost,
                scope = scope,
                openExternal = { url -> runCatching { host.uriHandler.openUri(url) } },
            )
        }

    val clipboardIntake = remember(settingsForHost, scope) {
            ClipboardIntakeStoreV2(settings = settingsForHost, scope = scope)
        }

    val diagnostics = remember(settingsForHost, scope) {
            ShellDiagnosticsStoreV2(settings = settingsForHost, scope = scope)
        }

    val resolvedCrashHolder = remember(host.crashHolder) { host.crashHolder ?: CrashStateHolderV2() }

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
            ThreadV2BackgroundRefreshCycle(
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
            ReadLaterWriterV2(repositories.readLaterRepository)
        }

    val inboxPagingRepository = remember(repositories.inboxRepository) {
            repositories.inboxRepository as InboxPagingRepository
        }

    val blockFilter = remember(repositories.contentBlockRepository) {
            DomainContentBlockFilterV2(repositories.contentBlockRepository)
        }

    val inboxNoticePort = remember(
            repositories.getNoticeUseCase,
            repositories.markNoticeAsReadUseCase,
        ) {
            val getNotice = repositories.getNoticeUseCase
            val markRead = repositories.markNoticeAsReadUseCase
            if (getNotice != null && markRead != null) {
                DomainInboxNoticePortV2(getNotice, markRead)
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
            PostBookmarkWriterV2(
                bookmarkRepository = repositories.bookmarkRepository,
                registry = repositories.connectorRegistry,
            )
        }

    return ThreadV2CoreDependencies(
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
