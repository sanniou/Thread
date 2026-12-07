package ai.saniou.thread.v2.app

import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.platform.LocalUserDataFileService
import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.coreui.platform.LocalShareService
import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.v2.patterns.ThreadBreadcrumbSegmentV2
import ai.saniou.coreui.platform.LocalMediaFileService
import ai.saniou.coreui.v2.media.LocalThreadMediaPlaybackV2
import ai.saniou.coreui.v2.primitives.LocalThreadImageUrlTransformer
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.rememberThreadToastHostState
import ai.saniou.coreui.v2.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.v2.theme.ReadingMeasureV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.coreui.v2.theme.classifyThreadWindowV2
import ai.saniou.thread.createAppDi
import ai.saniou.thread.app.ChallengeDependencies
import ai.saniou.thread.app.ChallengeStateHolder
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.data.source.tieba.TiebaInboxSync
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.BookmarkQueryRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.model.block.ContentBlockPreferences
import ai.saniou.thread.domain.repository.ContentBlockPreferencesRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.ChannelRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.domain.repository.UpdateRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.ReactionRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.data.network.SettingsNetworkPolicyStore
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.usecase.notice.GetNoticeUseCase
import ai.saniou.thread.domain.usecase.notice.MarkNoticeAsReadUseCase
import ai.saniou.thread.domain.usecase.reader.SetArticleBookmarkUseCase
import ai.saniou.thread.v2.FeedScreenV2
import ai.saniou.thread.v2.SocialPostScreenV2
import ai.saniou.thread.v2.SocialScreenV2
import ai.saniou.thread.v2.ChannelScreenV2
import ai.saniou.thread.v2.ThreadScreenV2
import ai.saniou.thread.v2.account.AccountDependenciesV2
import ai.saniou.thread.v2.account.AccountEventV2
import ai.saniou.thread.v2.account.AccountFocusV2
import ai.saniou.thread.v2.account.AccountLoginHostV2
import ai.saniou.thread.v2.account.AccountSheetModeV2
import ai.saniou.thread.v2.account.AccountSheetV2
import ai.saniou.thread.v2.account.AccountStateV2
import ai.saniou.thread.v2.account.AccountStoreV2
import ai.saniou.thread.v2.account.AccountV2
import ai.saniou.thread.v2.auth.AuthOnboardingDependenciesV2
import ai.saniou.thread.v2.auth.AuthOnboardingEventV2
import ai.saniou.thread.v2.auth.AuthOnboardingSheetV2
import ai.saniou.thread.v2.auth.AuthOnboardingStateV2
import ai.saniou.thread.v2.auth.AuthOnboardingStoreV2
import ai.saniou.thread.v2.auth.AuthSessionExpiryBannerV2
import ai.saniou.thread.v2.auth.AuthSessionExpiryV2
import ai.saniou.thread.v2.wiring.DomainAuthOnboardingDependenciesV2
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.article.ArticleScreenV2
import ai.saniou.thread.v2.article.ArticleStateV2
import ai.saniou.thread.v2.article.ArticleSummaryV2
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelTopicHubV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.chat.ChatChannelV2
import ai.saniou.thread.v2.chat.ChatConversationDependenciesV2
import ai.saniou.thread.v2.chat.ChatConversationScreenV2
import ai.saniou.thread.v2.chat.ChatListDependenciesV2
import ai.saniou.thread.v2.chat.ChatListScreenV2
import ai.saniou.thread.v2.chat.ChatListStateV2
import ai.saniou.thread.v2.chat.ChatPortsV2
import ai.saniou.thread.v2.chat.ChatPrivateMessageV2
import ai.saniou.thread.v2.compose.ComposeBackGuardV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.compose.ComposeResultV2
import ai.saniou.thread.v2.compose.ComposeScreenV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.home.WorkbenchActivityItem
import ai.saniou.thread.v2.home.WorkbenchHomePage
import ai.saniou.thread.v2.home.WorkbenchHomeStateHolder
import ai.saniou.thread.v2.home.WorkbenchHomeUiState
import ai.saniou.thread.v2.inbox.InboxBellV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxEventV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxPageV2
import ai.saniou.thread.v2.inbox.InboxQuickPanelSizeV2
import ai.saniou.thread.v2.inbox.InboxQuickPanelV2
import ai.saniou.thread.v2.inbox.InboxStoreV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryStateV2
import ai.saniou.thread.v2.library.LibraryDestinationV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryPageV2
import ai.saniou.thread.v2.library.LibrarySectionReadingHintV2
import ai.saniou.thread.v2.library.LibrarySectionV2
import ai.saniou.thread.v2.library.LibraryStoreV2
import ai.saniou.thread.v2.history.HistoryChannelV2
import ai.saniou.thread.v2.history.HistoryDependenciesV2
import ai.saniou.thread.v2.history.HistoryPaneV2
import ai.saniou.thread.v2.history.HistoryRowV2
import ai.saniou.thread.v2.history.historyRoute
import ai.saniou.thread.v2.readlater.ReadLaterDependenciesV2
import ai.saniou.thread.v2.readlater.ReadLaterBubbleV2
import ai.saniou.thread.v2.readlater.ReadLaterPaneV2
import ai.saniou.thread.v2.readlater.ReadLaterRowV2
import ai.saniou.thread.v2.readlater.readLaterRoute
import ai.saniou.thread.v2.profile.ProfileDependenciesV2
import ai.saniou.thread.v2.media.rememberPlatformMediaFileServiceV2
import ai.saniou.thread.v2.media.rememberPlatformMediaPlaybackV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.profile.ProfileScreenV2
import ai.saniou.thread.v2.reader.ReaderDependenciesV2
import ai.saniou.thread.v2.reader.ReaderScreenV2
import ai.saniou.thread.v2.shell.ThreadChallengeOverlayV2
import ai.saniou.thread.v2.shell.WorkbenchAccount
import ai.saniou.thread.v2.shell.WorkbenchAccountCommand
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchChrome
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchNavTextStoreV2
import ai.saniou.thread.v2.shell.WorkbenchRefreshEffectV2
import ai.saniou.thread.v2.shell.WorkbenchRoute
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.shell.WorkbenchShell
import ai.saniou.thread.v2.browser.BrowserPageV2
import ai.saniou.thread.v2.crash.CrashBoundaryV2
import ai.saniou.thread.v2.crash.CrashStateHolderV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStoreV2
import ai.saniou.thread.v2.links.LinkPolicyControllerV2
import ai.saniou.thread.v2.perf.ShellDiagnosticsStoreV2
import ai.saniou.thread.v2.shell.ShellDiagnosticsMenuV2
import ai.saniou.thread.v2.shell.WorkbenchSource
import ai.saniou.thread.v2.shell.WorkbenchStatus
import ai.saniou.thread.v2.shell.WorkbenchStatusKind
import ai.saniou.thread.v2.settings.SettingsAppearanceV2
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SettingsScreenV2
import ai.saniou.thread.v2.search.SearchDependenciesV2
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialInteractionBusV2
import ai.saniou.thread.v2.social.SocialPostV2
import ai.saniou.thread.v2.search.SearchScreenV2
import ai.saniou.thread.v2.settings.LocalWindowTranslucencyV2
import ai.saniou.thread.v2.settings.SettingsStoreV2
import ai.saniou.thread.v2.settings.WindowTranslucencyV2
import ai.saniou.thread.v2.shell.WorkbenchStrings
import ai.saniou.thread.v2.shell.reduceWorkbenchNav
import ai.saniou.thread.v2.shell.workbenchWidthClass
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadVariantV2
import ai.saniou.thread.v2.miniapp.MiniAppDependenciesV2
import ai.saniou.thread.v2.wiring.DomainMiniAppDependenciesV2
import ai.saniou.thread.v2.miniapp.MiniAppRoutePaneV2
import ai.saniou.thread.v2.store.StoreDependenciesV2
import ai.saniou.thread.v2.store.StoreEntryV2
import ai.saniou.thread.v2.store.StoreRoutePaneV2
import ai.saniou.thread.v2.store.rememberStoreEntryV2
import ai.saniou.thread.v2.wiring.DomainStoreDependenciesV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import ai.saniou.thread.v2.threadInitialStateV2
import ai.saniou.thread.v2.block.LocalBlockHideModeV2
import ai.saniou.thread.v2.wiring.DomainAccountDependenciesV2
import ai.saniou.thread.v2.wiring.DomainContentBlockFilterV2
import ai.saniou.thread.v2.wiring.PostBookmarkWriterV2
import ai.saniou.thread.v2.wiring.DomainChannelDependenciesV2
import ai.saniou.thread.v2.wiring.DomainTopicHubDependenciesV2
import ai.saniou.thread.v2.wiring.DomainArticleDependenciesV2
import ai.saniou.thread.v2.wiring.DomainChatDependenciesV2
import ai.saniou.thread.v2.wiring.DomainComposeDependenciesV2
import ai.saniou.thread.v2.wiring.DomainFeedDependenciesV2
import ai.saniou.thread.v2.wiring.DomainSocialDependenciesV2
import ai.saniou.thread.v2.wiring.DomainInboxDependenciesV2
import ai.saniou.thread.v2.wiring.DomainInboxNoticePortV2
import ai.saniou.thread.v2.wiring.DomainHistoryDependenciesV2
import ai.saniou.thread.v2.wiring.DomainReadLaterDependenciesV2
import ai.saniou.thread.v2.wiring.ReadLaterWriterV2
import ai.saniou.thread.v2.wiring.DomainLibraryDependenciesV2
import ai.saniou.thread.v2.wiring.ReaderArticleStateV2
import ai.saniou.thread.v2.wiring.DomainProfileDependenciesV2
import ai.saniou.thread.v2.wiring.DomainInvitesDependenciesV2
import ai.saniou.thread.v2.wiring.DomainReaderDependenciesV2
import ai.saniou.thread.v2.wiring.DomainSearchDependenciesV2
import ai.saniou.thread.v2.wiring.SearchHistoryStoreV2
import ai.saniou.thread.v2.wiring.DomainSettingsDependenciesV2
import ai.saniou.thread.v2.wiring.imageUrlTransformer
import ai.saniou.thread.v2.wiring.DomainThreadDependenciesV2
import ai.saniou.thread.v2.wiring.DomainWorkbenchHomeFeed
import ai.saniou.thread.v2.wiring.DomainCdnSettingsV2
import ai.saniou.thread.v2.wiring.DomainNetworkDiagnosticsV2
import ai.saniou.thread.v2.wiring.DomainNetworkSettingsV2
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.kodein.di.DI
import org.kodein.di.direct
import org.kodein.di.instance
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_543fab9d19
import thread.composeapp.generated.resources.s_abe10f8a12
import thread.composeapp.generated.resources.s_cd0aecbcd0

/**
 * One source as the v2 app needs it: presentation identity plus the capabilities
 * used to build a thread dialect before the first repository read.
 */
@Immutable
data class ThreadV2Source(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    val unread: Int = 0,
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
)

internal fun Source.toThreadV2Source(unread: Int = 0): ThreadV2Source = ThreadV2Source(
    id = id,
    name = name,
    accent = SourceIdentityTableV2.accentFor(id),
    unread = unread,
    capabilities = capabilities,
)

private class ThreadV2Repositories(
    val sourceRepository: SourceRepository,
    val accountRepository: AccountRepository,
    val loginRepository: LoginRepository,
    val appearanceRepository: AppearanceRepository,
    val inboxRepository: InboxRepository,
    val historyRepository: HistoryRepository,
    val channelRepository: ChannelRepository,
    /** NMB's cloud subscription set; null when the graph does not bind it. */
    val subscriptionRepository: SubscriptionRepository?,
    val readLaterRepository: ReadLaterRepository,
    val bookmarkRepository: BookmarkRepository,
    val contentBlockRepository: ContentBlockRepository,
    val contentBlockPreferencesRepository: ContentBlockPreferencesRepository,
    val topicRepository: TopicRepository,
    val reactionRepository: ReactionRepository,
    val topicHubRepository: TopicHubRepository,
    val socialRepository: SocialRepository,
    val postRepository: PostRepository,
    val readerRepository: ReaderRepository,
    val readerScheduler: ReaderRefreshScheduler,
    val activityCenterRepository: ActivityCenterRepository?,
    val connectorRegistry: ConnectorRegistry,
    /** Retry/enable/dismiss actions of Home's activity rows; optional in older graphs. */
    val productActionExecutor: ProductActionExecutor?,
    /** NMB announcement banner; optional when the graph has no notice binding. */
    val getNoticeUseCase: GetNoticeUseCase?,
    val markNoticeAsReadUseCase: MarkNoticeAsReadUseCase?,
    val settingsRepository: SettingsRepository,
    val networkPolicy: SettingsNetworkPolicyStore?,
    /** Image-CDN manager; optional so a graph without it simply has no CDN section data. */
    val cdnManager: ai.saniou.thread.data.manager.CdnManager?,
    /** Image-mirror consent/pin keys, read by the CDN port. */
    val cdnPolicy: ai.saniou.thread.data.network.SettingsCdnPolicyStore?,
    /** Per-source health for Settings → 网络 → 诊断. */
    val operationsRepository: ai.saniou.thread.domain.repository.OperationsRepository?,
    /** Optional: a graph without the sync binding simply has no notification loop. */
    val notificationSync: NotificationInboxSync?,
    /** Tieba reply/at/agree writer; optional for graphs that do not bind it. */
    val tiebaInboxSync: TiebaInboxSync?,
    /** Settings -> 备份与恢复; optional so a graph without sync still opens Settings. */
    val syncRepository: SyncRepository?,
    /** Cache-backed search (`search.local`); optional so a graph without it still opens Search. */
    val globalSearchRepository: GlobalSearchRepository?,
    /** Release checks; null only for a graph built without the update binding. */
    val updateRepository: UpdateRepository?,
)

private fun resolveThreadV2Repositories(di: DI): ThreadV2Repositories = ThreadV2Repositories(
    sourceRepository = di.direct.instance(),
    accountRepository = di.direct.instance(),
    loginRepository = di.direct.instance(),
    appearanceRepository = di.direct.instance(),
    inboxRepository = di.direct.instance(),
    historyRepository = di.direct.instance(),
    channelRepository = di.direct.instance(),
    subscriptionRepository = runCatching { di.direct.instance<SubscriptionRepository>() }.getOrNull(),
    readLaterRepository = di.direct.instance(),
    bookmarkRepository = di.direct.instance(),
    contentBlockRepository = di.direct.instance(),
    contentBlockPreferencesRepository = di.direct.instance(),
    topicRepository = di.direct.instance(),
    reactionRepository = di.direct.instance(),
    topicHubRepository = di.direct.instance(),
    socialRepository = di.direct.instance(),
    postRepository = di.direct.instance(),
    readerRepository = di.direct.instance(),
    readerScheduler = di.direct.instance(),
    // Optional: older DI graphs may not bind the activity center; Home simply has no
    // activity rows then instead of failing the whole preview.
    activityCenterRepository = runCatching { di.direct.instance<ActivityCenterRepository>() }.getOrNull(),
    connectorRegistry = di.direct.instance(),
    productActionExecutor = runCatching { di.direct.instance<ProductActionExecutor>() }.getOrNull(),
    getNoticeUseCase = runCatching { di.direct.instance<GetNoticeUseCase>() }.getOrNull(),
    markNoticeAsReadUseCase = runCatching { di.direct.instance<MarkNoticeAsReadUseCase>() }.getOrNull(),
    settingsRepository = di.direct.instance(),
    networkPolicy = runCatching { di.direct.instance<SettingsNetworkPolicyStore>() }.getOrNull(),
    cdnManager = runCatching { di.direct.instance<ai.saniou.thread.data.manager.CdnManager>() }.getOrNull(),
    cdnPolicy = runCatching {
        di.direct.instance<ai.saniou.thread.data.network.SettingsCdnPolicyStore>()
    }.getOrNull(),
    operationsRepository = runCatching {
        di.direct.instance<ai.saniou.thread.domain.repository.OperationsRepository>()
    }.getOrNull(),
    notificationSync = runCatching { di.direct.instance<NotificationInboxSync>() }.getOrNull(),
    tiebaInboxSync = runCatching { di.direct.instance<TiebaInboxSync>() }.getOrNull(),
    syncRepository = runCatching { di.direct.instance<SyncRepository>() }.getOrNull(),
    globalSearchRepository = runCatching {
        di.direct.instance<GlobalSearchRepository>()
    }.getOrNull(),
    updateRepository = runCatching { di.direct.instance<UpdateRepository>() }.getOrNull(),
)

/** Runnable Thread 2.0 entry. Builds the DI graph lazily and delegates to [ThreadV2App]. */
@Composable
fun ThreadV2App() {
    val di = remember { createAppDi() }
    ThreadV2App(di)
}

/**
 * Thread 2.0 desktop preview entry.
 *
 * The composition root resolves repositories, owns Home's passive state and the
 * production feed/thread adapters, then hands everything to [ThreadV2ShellHost].
 * Routes that are not migrated yet render an honest pending page instead of fake
 * content or a claim of feature parity.
 *
 * [attachmentPicker] is the platform file picker; when absent the composers offer no
 * attachment control. [postDraftRepository] defaults to the DI binding, so a host that
 * does not override it still gets real local draft persistence.
 */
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
    val repositories = remember(di) { resolveThreadV2Repositories(di) }
    val drafts = remember(di, postDraftRepository) {
        postDraftRepository ?: runCatching { di.direct.instance<PostDraftRepository>() }.getOrNull()
    }
    val clipboard = rememberThreadClipboard()
    val userDataFileService = LocalUserDataFileService.current
    // The 稍后读 bubble reads the repository's own count, so it cannot drift from
    // the queue page; a failed read keeps the last value instead of flashing 0.
    val readLaterCount by remember(repositories.readLaterRepository) {
        repositories.readLaterRepository.observeCount()
    }.collectAsState(initial = 0L)
    val shareService = LocalShareService.current
    val uriHandler = LocalUriHandler.current
    // Optional: a graph without the link binding still routes thread:// destinations;
    // only http(s) entry resolution needs it and then reports a visible no-op.
    val contentLinks = remember(di) {
        runCatching { di.direct.instance<ContentLinkRepository>() }.getOrNull()
    }
    // Host-level 1.19 stores. All four are optional in the DI graph: a graph that
    // does not bind SettingsRepository still gets the confirm sheet, it just cannot
    // remember a preference.
    val hostScope = rememberCoroutineScope()
    val settingsForHost = remember(di) {
        runCatching { di.direct.instance<SettingsRepository>() }.getOrNull()
    }
    val linkPolicy = remember(settingsForHost, hostScope) {
        LinkPolicyControllerV2(
            settings = settingsForHost,
            scope = hostScope,
            openExternal = { url -> runCatching { uriHandler.openUri(url) } },
        )
    }
    val clipboardIntake = remember(settingsForHost, hostScope) {
        ClipboardIntakeStoreV2(settings = settingsForHost, scope = hostScope)
    }
    val diagnostics = remember(settingsForHost, hostScope) {
        ShellDiagnosticsStoreV2(settings = settingsForHost, scope = hostScope)
    }
    val resolvedCrashHolder = remember(crashHolder) { crashHolder ?: CrashStateHolderV2() }
    val sources = rememberThreadV2Sources(repositories.sourceRepository, repositories.inboxRepository)
    val scope = rememberCoroutineScope()

    // Cloudflare verification. The network plugin suspends the failing request until a
    // surface answers, so this shell — not only the legacy one — must collect the
    // requests; otherwise a 403 blocks every later read on that source forever.
    val challengeHandler = remember(di) {
        runCatching { di.direct.instance<UiChallengeHandler>() }.getOrNull()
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
    val challengeState = challengeHolder?.let { holder ->
        val current by holder.state.collectAsState()
        current
    }

    // Restored navigation is the shell's first frame: no flash of Home before the
    // persisted destination appears. A host without a store keeps the defaults, so
    // mobile/preview callers are unaffected; closing the window flushes the last
    // debounced write.
    val navSession = rememberWorkbenchNavSessionV2(navStore, scope)

    // The v2 shell owns the long-lived background concerns through one coordinator:
    // the reader schedule, the platform refresh bridge (or a fixed interval over the
    // real cycle), the server-notification loop and the inbox OS notification. The
    // legacy `App` uses its own coordinator and is not composed here, so exactly one
    // shell starts each loop.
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
        systemNotificationService,
        backgroundRefreshBridge,
        scope,
    ) {
        ShellBootstrapCoordinator(
            dependencies = ShellBootstrapDependencies(
                readerScheduler = repositories.readerScheduler,
                backgroundRefreshBridge = backgroundRefreshBridge,
                fallbackRefresh = { refreshCycle.refreshOnce() },
                observeInboxSummary = { repositories.inboxRepository.observeSummary() },
                notificationService = systemNotificationService,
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
    // The DI graph binds BookmarkRepositoryImpl, which also implements the paged
    // read. A graph that binds a different implementation must fail loudly here
    // instead of silently serving an approximate page.
    val bookmarkQueryRepository = remember(repositories.bookmarkRepository) {
        repositories.bookmarkRepository as BookmarkQueryRepository
    }
    val libraryDependencies = remember(
        repositories.bookmarkRepository,
        bookmarkQueryRepository,
        repositories.readerRepository,
        repositories.subscriptionRepository,
        clipboard,
        uriHandler,
    ) {
        DomainLibraryDependenciesV2(
            bookmarkRepository = repositories.bookmarkRepository,
            bookmarkQuery = bookmarkQueryRepository,
            articleState = ReaderArticleStateV2(repositories.readerRepository),
            onCopyLink = clipboard::copyText,
            onOpenLink = { link -> runCatching { uriHandler.openUri(link) } },
            subscriptionRepository = repositories.subscriptionRepository,
        )
    }

    // 稍后读: one writer shared by every surface that offers the action, so a target
    // saved from History and one saved from the feed are the same row.
    val readLaterWriter = remember(repositories.readLaterRepository) {
        ReadLaterWriterV2(repositories.readLaterRepository)
    }
    val readLaterDependencies = remember(
        repositories.readLaterRepository,
        repositories.sourceRepository,
        uriHandler,
    ) {
        DomainReadLaterDependenciesV2(
            repository = repositories.readLaterRepository,
            sourceNameFor = { sourceId -> repositories.sourceRepository.getSource(sourceId)?.name },
            onOpenLink = { link -> runCatching { uriHandler.openUri(link) } },
        )
    }
    // The History surface reads the real forum-visit rows and exports through the
    // host's own file service; a host without one falls back to the clipboard.
    val historyDependencies = remember(
        repositories.historyRepository,
        repositories.channelRepository,
        readLaterWriter,
        userDataFileService,
        clipboard,
    ) {
        DomainHistoryDependenciesV2(
            historyRepository = repositories.historyRepository,
            readLaterWriter = readLaterWriter,
            channelRepository = repositories.channelRepository,
            fileService = userDataFileService,
            onCopyText = clipboard::copyText,
        )
    }
    val inboxPagingRepository = remember(repositories.inboxRepository) {
        repositories.inboxRepository as InboxPagingRepository
    }
    // One block filter for every list surface: the reader, the feed, search, social and the
    // inbox all ask this instance, so a rule means the same thing everywhere and the rule table
    // is read once per page load instead of once per adapter.
    val blockFilter = remember(repositories.contentBlockRepository) {
        DomainContentBlockFilterV2(repositories.contentBlockRepository)
    }
    // 屏蔽规则 -> 提示条 / 完全隐藏, observed once at the root and provided downward.
    val blockPreferences by remember(repositories.contentBlockPreferencesRepository) {
        repositories.contentBlockPreferencesRepository.observe()
    }.collectAsState(ContentBlockPreferences.Default)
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
    val inboxDependencies = remember(
        repositories.inboxRepository,
        repositories.sourceRepository,
        inboxPagingRepository,
        repositories.notificationSync,
        repositories.connectorRegistry,
        inboxNoticePort,
        clipboard,
        blockFilter,
    ) {
        DomainInboxDependenciesV2(
            inboxRepository = repositories.inboxRepository,
            sourceRepository = repositories.sourceRepository,
            inboxPaging = inboxPagingRepository,
            notificationSync = repositories.notificationSync,
            registry = repositories.connectorRegistry,
            notice = inboxNoticePort,
            onCopy = clipboard::copyText,
            blockFilter = blockFilter,
        )
    }
    val homeHolder = remember(homeFeed, scope) { WorkbenchHomeStateHolder(homeFeed, scope) }
    DisposableEffect(homeHolder) {
        homeHolder.start()
        onDispose { homeHolder.stop() }
    }
    val homeState by homeHolder.state.collectAsState()

    // One writer for the feed and the reader, so a topic saved in either surface can be
    // unsaved in the other (server bookmark ids are remembered per writer).
    val bookmarkWriter = remember(repositories.bookmarkRepository, repositories.connectorRegistry) {
        PostBookmarkWriterV2(
            bookmarkRepository = repositories.bookmarkRepository,
            registry = repositories.connectorRegistry,
        )
    }
    val feedDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
        repositories.bookmarkRepository,
        repositories.topicRepository,
        repositories.reactionRepository,
        repositories.settingsRepository,
        bookmarkWriter,
        clipboard,
        shareService,
        blockFilter,
    ) {
        DomainFeedDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            onCopy = clipboard::copyText,
            onShare = { title, link -> shareService.shareLink(title, link) },
            // 「不感兴趣」is a server-side dislike: it only succeeds when the source
            // really has a reaction connector, otherwise the row stays visible and
            // the page shows the failure instead of hiding it locally.
            onNotInterested = { item ->
                repositories.reactionRepository.submitNotInterested(
                    sourceId = item.sourceId,
                    topicId = item.id.substringAfter(':'),
                    channelId = null,
                ).map { }
            },
            bookmarkWriter = bookmarkWriter,
            topicRepository = repositories.topicRepository,
            registry = repositories.connectorRegistry,
            blockFilter = blockFilter,
            // View mode, column count and pinned tabs are view preferences, not session
            // state: without the store they reset on every restart.
            settings = repositories.settingsRepository,
        )
    }
    val socialDependencies = remember(
        repositories.socialRepository,
        clipboard,
        shareService,
        uriHandler,
        blockFilter,
    ) {
        DomainSocialDependenciesV2(
            socialRepository = repositories.socialRepository,
            onOpenExternal = { url -> runCatching { uriHandler.openUri(url) } },
            onCopy = clipboard::copyText,
            onShare = { title, link -> shareService.shareLink(title, link) },
            blockFilter = blockFilter,
        )
    }
    val threadDependencies = remember(
        repositories.topicRepository,
        repositories.sourceRepository,
        repositories.postRepository,
        repositories.connectorRegistry,
        repositories.contentBlockRepository,
        repositories.accountRepository,
        bookmarkWriter,
        drafts,
        attachmentPicker,
        clipboard,
        shareService,
    ) {
        DomainThreadDependenciesV2(
            topicRepository = repositories.topicRepository,
            sourceRepository = repositories.sourceRepository,
            postRepository = repositories.postRepository,
            historyRepository = repositories.historyRepository,
            registry = repositories.connectorRegistry,
            bookmarkRepository = repositories.bookmarkRepository,
            bookmarkWriter = bookmarkWriter,
            contentBlockRepository = repositories.contentBlockRepository,
            postDraftRepository = drafts,
            attachmentPicker = attachmentPicker,
            onCopy = clipboard::copyText,
            onShare = { title, link -> shareService.shareLink(title, link) },
            // The reader's own id decides 编辑/删除/楼中楼「自己」标记. Resolving it per
            // source (not once at construction) is what makes a multi-source session
            // correct: the same person has a different id on every site.
            currentUserIdFor = { sourceId ->
                repositories.accountRepository
                    .getCurrentAccount(sourceId)
                    .first()
                    ?.let { account -> account.uid ?: account.id }
            },
        )
    }
    val channelDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
        repositories.settingsRepository,
    ) {
        DomainChannelDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            settings = repositories.settingsRepository,
        )
    }
    val topicHubDependencies = remember(
        repositories.sourceRepository,
        repositories.topicHubRepository,
        repositories.connectorRegistry,
    ) {
        DomainTopicHubDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            topicHubRepository = repositories.topicHubRepository,
            registry = repositories.connectorRegistry,
        )
    }
    val composeDependencies = remember(
        repositories.sourceRepository,
        repositories.postRepository,
        drafts,
        attachmentPicker,
    ) {
        DomainComposeDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            postRepository = repositories.postRepository,
            draftRepository = drafts,
            attachmentPicker = attachmentPicker,
            searchConnectorRegistry = repositories.connectorRegistry,
        )
    }
    val articleDependencies = remember(
        repositories.readerRepository,
        clipboard,
        shareService,
        uriHandler,
    ) {
        DomainArticleDependenciesV2(
            readerRepository = repositories.readerRepository,
            setArticleBookmarked = { articleId, bookmarked ->
                SetArticleBookmarkUseCase(
                    repositories.readerRepository,
                    repositories.bookmarkRepository,
                )(articleId, bookmarked)
            },
            onOpenOriginal = { link -> runCatching { uriHandler.openUri(link) } },
            onShare = { title, link -> shareService.shareLink(title, link) },
            onCopy = clipboard::copyText,
        )
    }
    // The Reader route opens articles through the shell, so the production
    // adapter keeps navigation as a no-op and the host supplies the route.
    val readerDependencies = remember(
        repositories.readerRepository,
        clipboard,
        shareService,
    ) {
        DomainReaderDependenciesV2(
            readerRepository = repositories.readerRepository,
            scheduler = repositories.readerScheduler,
            onShare = { title, link -> shareService.shareLink(title, link) },
            onCopy = clipboard::copyText,
        )
    }
    val searchDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
        repositories.settingsRepository,
        repositories.globalSearchRepository,
        blockFilter,
    ) {
        DomainSearchDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            history = SearchHistoryStoreV2(repositories.settingsRepository),
            globalSearch = repositories.globalSearchRepository,
            blockFilter = blockFilter,
        )
    }
    val profileDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
        repositories.contentBlockRepository,
        repositories.settingsRepository,
        repositories.accountRepository,
        attachmentPicker,
        clipboard,
    ) {
        DomainProfileDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            settingsRepository = repositories.settingsRepository,
            contentBlockRepository = repositories.contentBlockRepository,
            accountRepository = repositories.accountRepository,
            attachmentPicker = attachmentPicker,
            onCopy = clipboard::copyText,
        )
    }
    val accountDependencies = remember(
        repositories.accountRepository,
        repositories.loginRepository,
        repositories.sourceRepository,
    ) {
        DomainAccountDependenciesV2(
            accountRepository = repositories.accountRepository,
            loginRepository = repositories.loginRepository,
            sourceRepository = repositories.sourceRepository,
        )
    }
    // First run: real catalog + one persisted boolean. Null would keep the overlay away.
    val authOnboardingDependencies = remember(
        repositories.settingsRepository,
        repositories.sourceRepository,
        repositories.accountRepository,
    ) {
        DomainAuthOnboardingDependenciesV2(
            settingsRepository = repositories.settingsRepository,
            sourceRepository = repositories.sourceRepository,
            accountRepository = repositories.accountRepository,
        )
    }
    val invitesDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
        clipboard,
    ) {
        DomainInvitesDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            onCopy = clipboard::copyText,
        )
    }
    // 应用广场：能力位 + 已注册连接器由适配器自己检查，所以没有广场的来源连入口
    // 都不出现。桌面端无法把应用限制在沙箱子 frame 里，`embeddedRuntimeSupported`
    // 保持 false，运行页会如实说明并给出"在浏览器中打开"。
    val miniAppDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
    ) {
        DomainMiniAppDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            // 打开某个应用的路由由 shell 注入（它才知道导航栈），这里只负责读取。
            onOpenInBrowser = { url -> runCatching { uriHandler.openUri(url) } },
        )
    }
    // 商城（LD士多）：组合根只为 linux.do 注册了商城连接器，所以 `supported` 在别的
    // 来源上直接为 false；入口还要过 `probe()`，那个由 shell 侧的状态持有者驱动。
    // 支付地址只在打开的那一刻校验（`StorePaymentUrl.parse`），这里不做任何改写。
    val storeDependencies = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
    ) {
        DomainStoreDependenciesV2(
            sourceRepository = repositories.sourceRepository,
            registry = repositories.connectorRegistry,
            onOpenInBrowser = { url -> runCatching { uriHandler.openUri(url) } },
        )
    }

    // Chat dependencies are per selected source; the factory is resolved by the
    // host from the current nav source so switching sources rebuilds both ports.
    val chatPortsFor: (String) -> ChatPortsV2 = remember(
        repositories.sourceRepository,
        repositories.connectorRegistry,
        repositories.accountRepository,
        clipboard,
        attachmentPicker,
    ) {
        { sourceId ->
            val dependencies = DomainChatDependenciesV2(
                sourceId = sourceId,
                sourceRepository = repositories.sourceRepository,
                registry = repositories.connectorRegistry,
                accountRepository = repositories.accountRepository,
                attachmentPicker = attachmentPicker,
                onCopyText = clipboard::copyText,
            )
            ChatPortsV2(list = dependencies, conversation = dependencies)
        }
    }

    val settingsDependencies = remember(
        repositories.appearanceRepository,
        repositories.sourceRepository,
        repositories.settingsRepository,
        repositories.syncRepository,
        repositories.historyRepository,
        drafts,
        clipboard,
        repositories.contentBlockRepository,
        repositories.contentBlockPreferencesRepository,
    ) {
        DomainSettingsDependenciesV2(
            appearanceRepository = repositories.appearanceRepository,
            sourceRepository = repositories.sourceRepository,
            networkSettings = DomainNetworkSettingsV2(
                settingsRepository = repositories.settingsRepository,
                engineHealth = repositories.networkPolicy?.dohHealth(),
            ),
            // 图片来源: the real CdnManager (API mirror list + consent gate) and the
            // persistent consent keys; the port applies a save to the live image loader.
            cdnSettings = repositories.cdnManager?.let { manager ->
                DomainCdnSettingsV2(
                    settingsRepository = repositories.settingsRepository,
                    cdnManager = manager,
                    policyProvider = repositories.cdnPolicy,
                )
            },
            // 网络诊断: the same request log, DoH cache and source health the app uses.
            networkDiagnostics = DomainNetworkDiagnosticsV2(
                policyStore = repositories.networkPolicy,
                operationsRepository = repositories.operationsRepository,
                productActionExecutor = repositories.productActionExecutor,
            ),
            // Settings -> 备份与恢复 / 存储: the same repositories the rest of the app
            // writes through, so an import/restore is immediately visible everywhere.
            syncRepository = repositories.syncRepository,
            historyRepository = repositories.historyRepository,
            draftRepository = drafts,
            onCopyText = clipboard::copyText,
            contentBlockRepository = repositories.contentBlockRepository,
            contentBlockPreferencesRepository = repositories.contentBlockPreferencesRepository,
            settingsRepository = repositories.settingsRepository,
        )
    }
    // One store at the app root: the shell reads its appearance, the Settings
    // route drives the same instance, so theme/density/motion change live.
    val updateDependencies = remember(repositories.updateRepository) {
        repositories.updateRepository?.let { repository ->
            ai.saniou.thread.v2.update.DomainUpdateDependenciesV2(repository)
        }
    }
    val settingsStore = remember(settingsDependencies, scope) {
        SettingsStoreV2(dependencies = settingsDependencies, scope = scope)
    }
    LaunchedEffect(settingsStore) { settingsStore.start() }
    // Closing the port releases the DoH HTTP client opened by a resolution test.
    DisposableEffect(settingsStore) {
        onDispose { settingsStore.stop() }
    }
    val settingsState by settingsStore.state.collectAsState()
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
    val mediaFileService = rememberPlatformMediaFileServiceV2(repositories.networkPolicy)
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
                    homeState = homeState,
                    sources = sources,
                    feedDependencies = feedDependencies,
                    socialDependencies = socialDependencies,
                    threadDependencies = threadDependencies,
                    channelDependencies = channelDependencies,
                    topicHubDependencies = topicHubDependencies,
                    miniAppDependencies = miniAppDependencies,
                    storeDependencies = storeDependencies,
                    composeDependencies = composeDependencies,
                    libraryDependencies = libraryDependencies,
                    historyDependencies = historyDependencies,
                    readLaterDependencies = readLaterDependencies,
                    readLaterCount = readLaterCount,
                    inboxDependencies = inboxDependencies,
                    productActionExecutor = repositories.productActionExecutor,
                    clearCompletedActivities = repositories.activityCenterRepository?.let { center ->
                        { center.clearCompletedActions() }
                    },
                    articleDependencies = articleDependencies,
                    readerDependencies = readerDependencies,
                    searchDependencies = searchDependencies,
                    profileDependencies = profileDependencies,
                    appearance = appearance,
                    settingsDependencies = settingsDependencies,
                    settingsStore = settingsStore,
                    updateDependencies = updateDependencies,
                    accountDependencies = accountDependencies,
                    authOnboarding = authOnboardingDependencies,
                    invitesDependencies = invitesDependencies,
                    chatPortsFor = chatPortsFor,
                    onHomeRefresh = homeHolder::refresh,
                    initialNavState = navSession.initialState,
                    onNavChange = navSession.onNavChange,
                    appEntryController = appEntryController,
                    contentLinks = contentLinks,
                    onOpenExternal = { url -> runCatching { uriHandler.openUri(url) } },
                    // The production graph always installs all four host-level stores; a
                    // test/preview host passes them explicitly or gets the old behaviour.
                    linkPolicy = linkPolicy,
                    clipboardIntake = clipboardIntake,
                    diagnostics = diagnostics,
                    crashHolder = resolvedCrashHolder,
                    challenge = challengeState,
                    onDismissChallenge = { challengeHolder?.dismiss() },
                    onChallengeSuccess = { cookies -> challengeHolder?.complete(cookies) },
                )
            }
        }
    }
}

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
    var inboxQuickPanelOpen by remember { mutableStateOf(false) }
    val inboxQuickStore = remember(inboxDependencies, shellScope) {
        InboxStoreV2(
            dependencies = inboxDependencies,
            scope = shellScope,
            pageSize = InboxQuickPanelSizeV2,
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

        // Feed rows only carry presentation data. Intercept the port so the host can
        // translate a row into a thread route while keeping FeedPageV2 untouched.
        val openFeedItem = rememberUpdatedState<(FeedItemV2) -> Unit> { item ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.thread(item.sourceId, item.threadId()),
                ),
            )
        }
        val wiredFeed = remember(feedDependencies, openFeedItem) {
            object : FeedDependenciesV2 by feedDependencies {
                override fun openItem(item: FeedItemV2) {
                    openFeedItem.value(item)
                }
            }
        }

        // Social rows open the real post route (`social/{source}/{id}`) in the Feed
        // destination; the canonical link travels so an uncached post can still be
        // opened in the browser instead of dead-ending.
        val openSocialPost = rememberUpdatedState<(SocialPostV2) -> Unit> { item ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.socialPost(item.sourceId, item.id, item.canonicalUrl),
                ),
            )
        }
        val wiredSocial = remember(socialDependencies, openSocialPost) {
            object : SocialDependenciesV2 by socialDependencies {
                override fun openItem(item: SocialPostV2) {
                    openSocialPost.value(item)
                }
            }
        }
        // One bus for the timeline and the reading pane: a like/bookmark made in
        // either surface reaches the other, and the host owns the instance so both
        // stores live exactly as long as this workbench does.
        val socialInteractionBus = remember { SocialInteractionBusV2() }

        // Channel topics open in the current destination stack as a thread route;
        // the channel browser itself never fabricates a thread id.
        val openChannelTopic = rememberUpdatedState<(ChannelTopicV2) -> Unit> { topic ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.thread(topic.feed.sourceId, topic.topicId),
                ),
            )
        }
        val openChannelTopicHub = rememberUpdatedState<(ChannelTopicHubV2) -> Unit> { hub ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.topicHub(
                        sourceId = nav.sourceId.takeIf { it.isNotBlank() }
                            ?: firstSourceId.orEmpty(),
                        topicId = hub.id,
                        topicName = hub.name,
                    ),
                ),
            )
        }
        val wiredChannels = remember(
            channelDependencies,
            openChannelTopic,
            openChannelTopicHub,
        ) {
            object : ChannelDependenciesV2 by channelDependencies {
                override fun openThread(topic: ChannelTopicV2) {
                    openChannelTopic.value(topic)
                }

                override fun openTopicHub(hub: ChannelTopicHubV2) {
                    openChannelTopicHub.value(hub)
                }
            }
        }

        // 广场行 → 应用详情路由。`app` 参数就是服务端返回的 appId，页面不再拼路径。
        val openMiniApp = rememberUpdatedState<(String, String) -> Unit> { sourceId, appId ->
            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.miniApp(sourceId, appId)))
        }
        val wiredMiniApps = remember(miniAppDependencies, openMiniApp) {
            object : MiniAppDependenciesV2 by miniAppDependencies {
                override fun openApp(sourceId: String, appId: String) {
                    openMiniApp.value(sourceId, appId)
                }
            }
        }

        // 商城：入口由探测驱动（能力位 + 连接器 + probe）。`Open` 与 `Retry` 都能进
        // 页面，`Retry` 的页面自己会再探测并给出重试；`Hidden` 则完全不出现入口。
        val storeEntry = rememberStoreEntryV2(nav.sourceId, storeDependencies)
        // 商城行 → 商品详情路由。`product` 参数就是服务端返回的商品 id，页面不拼路径。
        val openStoreProduct = rememberUpdatedState<(String, String) -> Unit> { sourceId, productId ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.storeProduct(sourceId, productId),
                    WorkbenchDestination.Feed,
                ),
            )
        }
        val wiredStore = remember(storeDependencies) {
            object : StoreDependenciesV2 by storeDependencies {}
        }

        val openLibraryItem = rememberUpdatedState<(LibraryItemV2) -> Unit> { item ->
            // Only a quote/article row has a real reading destination; a note or
            // link is fully described by its detail sheet (the link opens externally).
            libraryRoute(item)?.let { route -> dispatch(WorkbenchAction.OpenRoute(route)) }
        }
        val wiredLibrary = remember(libraryDependencies, openLibraryItem) {
            object : LibraryDependenciesV2 by libraryDependencies {
                override fun openItem(item: LibraryItemV2) {
                    openLibraryItem.value(item)
                }
            }
        }

        // Library tab rows store an identity, not a route; the host owns the route
        // grammar so a history row and a 稍后读 row open the same thread/article.
        val openHistoryRow = rememberUpdatedState<(HistoryRowV2) -> Unit> { row ->
            historyRoute(row)?.let { route -> dispatch(WorkbenchAction.OpenRoute(route)) }
        }
        val openHistoryChannel = rememberUpdatedState<(HistoryChannelV2) -> Unit> { channel ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.channel(channel.sourceId, channel.channelId),
                ),
            )
        }
        val wiredHistory = remember(historyDependencies, openHistoryRow, openHistoryChannel) {
            historyDependencies?.let { base ->
                object : HistoryDependenciesV2 by base {
                    override fun openRow(row: HistoryRowV2) {
                        openHistoryRow.value(row)
                    }

                    override fun openChannel(channel: HistoryChannelV2) {
                        openHistoryChannel.value(channel)
                    }
                }
            }
        }
        val openReadLaterRow = rememberUpdatedState<(ReadLaterRowV2) -> Unit> { row ->
            readLaterRoute(row)?.let { route -> dispatch(WorkbenchAction.OpenRoute(route)) }
        }
        val wiredReadLater = remember(readLaterDependencies, openReadLaterRow) {
            readLaterDependencies?.let { base ->
                object : ReadLaterDependenciesV2 by base {
                    override fun openRow(row: ReadLaterRowV2) {
                        openReadLaterRow.value(row)
                    }
                }
            }
        }

        // Reader rows only name an article; the host owns the article route and
        // always uses the `feed` source id the article pane expects.
        val openReaderArticle = rememberUpdatedState<(String) -> Unit> { articleId ->
            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.article("feed", articleId)))
        }
        val wiredReader = remember(readerDependencies, openReaderArticle) {
            object : ReaderDependenciesV2 by readerDependencies {
                override fun openArticle(articleId: String) {
                    openReaderArticle.value(articleId)
                }
            }
        }

        val openInboxItem = rememberUpdatedState<(InboxItemV2) -> Unit> { item ->
            val route = inboxRoute(item)
            if (route != null) {
                dispatch(WorkbenchAction.OpenRoute(route))
            } else {
                // No routable reference: the real Inbox detail sheet is the
                // destination. Never synthesize `article(sourceId, notificationId)`.
                dispatch(WorkbenchAction.SelectItem(item.id))
                dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox))
            }
        }
        val wiredInbox = remember(inboxDependencies, openInboxItem) {
            object : InboxDependenciesV2 by inboxDependencies {
                override fun openItem(item: InboxItemV2) {
                    openInboxItem.value(item)
                }
            }
        }

        // Chat ports are resolved for the selected source. The list row only names
        // a channel/PM topic; the host owns the route grammar.
        val chatSourceId = nav.sourceId.takeIf { it.isNotBlank() } ?: firstSourceId.orEmpty()
        val chatSource = sources.firstOrNull { it.id == chatSourceId }
        val chatPorts = remember(chatSourceId, chatPortsFor) { chatPortsFor(chatSourceId) }
        val chatInitialState = remember(chatSourceId, chatSource) {
            ChatListStateV2(
                sourceId = chatSourceId,
                sourceName = chatSource?.name.orEmpty(),
                accent = chatSource?.accent ?: ThreadSourceV2.Discourse,
                privateMessagesSupported =
                    chatSource?.capabilities?.supportsPrivateMessages == true,
            )
        }
        val chatSupported = chatSource?.capabilities?.supportsChat == true

        // Leaving Chat via the source switcher must not strand the user on a
        // destination the new source does not advertise.
        LaunchedEffect(chatSupported, nav.destination, chatSource?.id) {
            if (chatSource != null &&
                !chatSupported &&
                nav.destination == WorkbenchDestination.Chat
            ) {
                nav = reduceWorkbenchNav(
                    nav,
                    WorkbenchAction.SelectDestination(WorkbenchDestination.Home),
                    widthClass,
                )
            }
        }

        val openChatChannel = rememberUpdatedState<(ChatChannelV2) -> Unit> { channel ->
            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.chat(channel.id)))
        }
        val openChatPrivateMessage = rememberUpdatedState<(ChatPrivateMessageV2) -> Unit> { message ->
            dispatch(
                WorkbenchAction.OpenRoute(
                    WorkbenchRoutes.privateMessageThread(message.sourceId, message.topicId),
                ),
            )
        }
        val wiredChatList = remember(
            chatPorts.list,
            openChatChannel,
            openChatPrivateMessage,
        ) {
            object : ChatListDependenciesV2 by chatPorts.list {
                override fun openChannel(channel: ChatChannelV2) {
                    openChatChannel.value(channel)
                }

                override fun openPrivateMessage(message: ChatPrivateMessageV2) {
                    openChatPrivateMessage.value(message)
                }
            }
        }

        // Search hits only carry ids; the host owns the route grammar. Thread post
        // authors use the same user route once their click callback is wired below.
        val wiredSearch = remember(searchDependencies) {
            object : SearchDependenciesV2 by searchDependencies {
                override fun openThread(sourceId: String, topicId: String) {
                    dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.thread(sourceId, topicId)))
                }

                override fun openUser(sourceId: String, userId: String) {
                    dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.user(sourceId, userId)))
                }

                override fun openChannel(sourceId: String, channelId: String) {
                    dispatch(
                        WorkbenchAction.OpenRoute(WorkbenchRoutes.channel(sourceId, channelId)),
                    )
                }

                /**
                 * 「跳转到 No.x」 uses the same thread route and `floor` argument the
                 * thread page already honours, so the landing precision is whatever the
                 * source declared in its `JumpCapability` — never a client-side guess.
                 */
                override fun openFloor(sourceId: String, topicId: String, floor: Long) {
                    dispatch(
                        WorkbenchAction.OpenRoute(
                            WorkbenchRoutes.thread(sourceId, topicId, floor = floor),
                        ),
                    )
                }
            }
        }

        // Profile topic/action rows only carry ids; the host owns the thread route.
        val openProfileTopic = rememberUpdatedState<(String, String) -> Unit> { sourceId, topicId ->
            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.thread(sourceId, topicId)))
        }
        // Follower/following rows open another profile through the same route grammar.
        val openProfileUser = rememberUpdatedState<(String, String) -> Unit> { sourceId, userId ->
            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.user(sourceId, userId)))
        }
        val wiredProfile = remember(profileDependencies, openProfileTopic, openProfileUser) {
            object : ProfileDependenciesV2 by profileDependencies {
                override fun openThread(sourceId: String, topicId: String) {
                    openProfileTopic.value(sourceId, topicId)
                }

                override fun openUser(sourceId: String, userId: String) {
                    openProfileUser.value(sourceId, userId)
                }
            }
        }

        val chrome = remember(
            nav,
            sources,
            strings,
            homeState.refreshing,
            accountState,
            storeEntry,
        ) {
            buildChrome(
                nav = nav,
                sources = sources,
                strings = strings,
                refreshing = homeState.refreshing,
                account = accountState?.workbenchAccount(nav.sourceId),
                storeEntry = storeEntry,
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

        Box(Modifier.fillMaxSize()) {
            // The render-failure boundary wraps the whole workbench area — shell,
            // challenge overlay, link confirm, clipboard offer, perf overlay — because
            // all of them compose against the same page state. The app-level account
            // sheet below stays outside it, so 重试 is reachable from a crashed shell.
            // A host without a holder composes the shell directly.
            val boundary = crashHolder
            val shellContent: @Composable () -> Unit = {
                WorkbenchShell(
                    state = nav,
                    chrome = chrome,
                    strings = strings,
                    // 导航布局 / 顺序 / 快捷键: the same persisted object the Settings
                    // page writes, read on every composition so the rail, bottom bar,
                    // palette and dispatcher change together.
                    navLayout = appearance.navLayout,
                    navOrder = appearance.navOrder,
                    shortcutOverrides = appearance.shortcutOverrides,
                    themeMode = appearance.themeMode,
                    density = appearance.density,
                    // The one store drives the whole shell, so a font-scale step repaints
                    // the shell in the same frame the stepper's optimistic state lands.
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                    readingMeasure = ReadingMeasureV2.of(
                        maxWidthDp = appearance.readerWidthDp,
                        lineHeightMultiplier = appearance.readerLineHeight,
                    ),
                    onAction = ::dispatch,
                    onRefresh = onHomeRefresh,
                    onCompose = ::openCompose,
                    onSearchSubmit = { query ->
                        // Leave the overlay and push the real Search route with the query;
                        // SearchScreenV2 reads the `q` argument and starts the connector read.
                        dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.search(query)))
                    },
                    onAccount = { command ->
                        openAccount(
                            if (command == WorkbenchAccountCommand.SignOut) {
                                AccountFocusV2.SignOut
                            } else {
                                AccountFocusV2.Accounts
                            },
                        )
                    },
                    // The shell has no account affordance in its phone chrome and hides
                    // the rail avatar when no account exists. The list header slot is the
                    // existing extension point for one 44dp entry in both cases.
                    listHeaderActions = {
                        InboxBellV2(
                            unread = chrome.unreadCounts[WorkbenchDestination.Inbox] ?: 0,
                            onClick = { inboxQuickPanelOpen = !inboxQuickPanelOpen },
                        )
                        val account = accountState?.chromeAccountFor(nav.sourceId)
                        if (accountState != null &&
                            (widthClass == ThreadWidthClassV2.Phone || account == null)
                        ) {
                            ThreadIconButton(
                                contentDescription = account?.let { "${strings.account}: ${it.displayName}" }
                                ?: strings.account,
                                onClick = { openAccount(AccountFocusV2.Accounts) },
                                size = ThreadIconButtonSizeV2.Regular,
                            ) {
                                if (account != null) {
                                    ThreadAvatar(
                                        name = account.displayName,
                                        size = ThreadAvatarSizeV2.Xs,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AccountCircle,
                                        contentDescription = null,
                                    )
                                }
                            }
                        }
                    },
                    toastHost = toastHost,
                    // Only a host with a diagnostics store gets the 帧诊断 menu item.
                    diagnostics = diagnostics?.let { store ->
                        ShellDiagnosticsMenuV2(
                            enabled = diagnosticsState?.perfOverlayEnabled == true,
                            onToggle = store::togglePerfOverlay,
                        )
                    },
                    showListHeader = nav.destination !in setOf(
                        WorkbenchDestination.Feed,
                        WorkbenchDestination.Library,
                        WorkbenchDestination.Inbox,
                    ),
                    showReadingHeader = nav.topRoute.name != WorkbenchRoutes.Thread &&
                    nav.topRoute.name != WorkbenchRoutes.Article &&
                    nav.topRoute.name != WorkbenchRoutes.Reader &&
                    nav.topRoute.name != WorkbenchRoutes.Search &&
                    nav.topRoute.name != WorkbenchRoutes.User &&
                    nav.topRoute.name != WorkbenchRoutes.Chat &&
                    nav.topRoute.name != WorkbenchRoutes.Social &&
                    nav.topRoute.name != WorkbenchRoutes.SocialPost &&
                    nav.topRoute.name != WorkbenchRoutes.History &&
                    nav.topRoute.name != WorkbenchRoutes.ReadLater &&
                    nav.topRoute.name != WorkbenchRoutes.TopicHub &&
                    nav.topRoute.name != WorkbenchRoutes.MiniApps &&
                    nav.topRoute.name != WorkbenchRoutes.MiniApp &&
                    // 商城页自带标题栏与返回，再套一层阅读头会出现两个返回按钮。
                    nav.topRoute.name != WorkbenchRoutes.Store &&
                    nav.topRoute.name != WorkbenchRoutes.StoreProduct,
                    list = {
                        when (nav.destination) {
                            WorkbenchDestination.Home -> WorkbenchHomePage(
                                state = homeState,
                                strings = strings,
                                onContinue = { item ->
                                    dispatch(
                                        WorkbenchAction.OpenRoute(
                                            WorkbenchRoutes.thread(item.sourceId, item.id),
                                        ),
                                    )
                                },
                                onUnreadSource = { item ->
                                    dispatch(WorkbenchAction.SelectSource(item.sourceId))
                                    dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Channels))
                                },
                                onActivity = { item -> openActivityDeepLink(item, ::dispatch) },
                                onActivityAction = { request ->
                                    if (productActionExecutor == null) {
                                        toastHost.show("当前配置不支持执行该操作")
                                    } else {
                                        shellScope.launch {
                                            productActionExecutor.execute(request).onFailure { error ->
                                                toastHost.show(error.message ?: "操作失败")
                                            }
                                        }
                                    }
                                },
                                onClearCompletedActivities = {
                                    val clear = clearCompletedActivities
                                    if (clear == null) {
                                        toastHost.show("当前配置没有活动中心")
                                    } else {
                                        shellScope.launch {
                                            runCatching { clear() }
                                            .onFailure { toastHost.show(it.message ?: "清理失败") }
                                        }
                                    }
                                },
                                onDiscover = { item ->
                                    dispatch(WorkbenchAction.SelectSource(item.id))
                                    dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Channels))
                                },
                                onCompose = ::openCompose,
                                onAddSource = { dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
                                onRefresh = onHomeRefresh,
                            )

                            WorkbenchDestination.Channels -> ChannelScreenV2(
                                dependencies = wiredChannels,
                                sourceId = nav.sourceId.takeIf { it.isNotBlank() } ?: firstSourceId,
                            )

                            WorkbenchDestination.Feed -> if (socialScope) {
                                SocialScreenV2(
                                    dependencies = wiredSocial,
                                    interactionBus = socialInteractionBus,
                                    onBack = { dispatch(WorkbenchAction.Back) },
                                )
                            } else {
                                FeedScreenV2(
                                    dependencies = wiredFeed,
                                    onOpenSocial = {
                                        dispatch(
                                            WorkbenchAction.OpenRoute(WorkbenchRoutes.social),
                                        )
                                    },
                                )
                            }

                            // The Library destination renders its own tab strip; the shell
                            // top route names the tab (`library` = 收藏, `history`, `read-later`).
                            WorkbenchDestination.Library -> LibraryDestinationV2(
                                section = librarySection,
                                onSelectSection = { section ->
                                    dispatch(
                                        WorkbenchAction.OpenRoute(
                                            route = when (section) {
                                                LibrarySectionV2.Saved -> WorkbenchRoutes.root(
                                                    WorkbenchDestination.Library,
                                                )

                                                LibrarySectionV2.History -> WorkbenchRoutes.history
                                                LibrarySectionV2.ReadLater -> WorkbenchRoutes.readLater
                                            },
                                            destination = WorkbenchDestination.Library,
                                        ),
                                    )
                                },
                                saved = {
                                    LibraryPaneV2(
                                        dependencies = wiredLibrary,
                                        refreshToken = nav.topRoute,
                                        onOpenReader = {
                                            dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.reader))
                                        },
                                    )
                                },
                                history = wiredHistory?.let { dependencies ->
                                    {
                                        HistoryPaneV2(
                                            dependencies = dependencies,
                                            refreshToken = nav.topRoute,
                                        )
                                    }
                                },
                                readLater = wiredReadLater?.let { dependencies ->
                                    {
                                        ReadLaterPaneV2(
                                            dependencies = dependencies,
                                            refreshToken = nav.topRoute,
                                        )
                                    }
                                },
                            )
                            WorkbenchDestination.Inbox -> InboxPaneV2(
                                dependencies = wiredInbox,
                                refreshToken = nav.topRoute,
                                // A quick-panel row without a routable reference asks the
                                // Inbox to open its real detail sheet instead of a fabricated
                                // article route.
                                selectedItemId = nav.selectedForDestination,
                                onSelectionConsumed = {
                                    dispatch(WorkbenchAction.SelectItem(null))
                                },
                            )
                            WorkbenchDestination.Chat -> ChatListScreenV2(
                                dependencies = wiredChatList,
                                initialState = chatInitialState,
                            )
                        }
                    },
                    reading = {
                        val route = nav.topRoute
                        when (route.name) {
                            WorkbenchRoutes.SocialPost -> SocialPostRoutePane(
                                route = route,
                                dependencies = wiredSocial,
                                interactionBus = socialInteractionBus,
                                onBack = { dispatch(WorkbenchAction.Back) },
                            )

                            // Phone geometry hides the list pane behind the reading slot, so
                            // the timeline itself is the reading content for that route.
                            WorkbenchRoutes.Social -> if (widthClass == ThreadWidthClassV2.Phone) {
                                SocialScreenV2(
                                    dependencies = wiredSocial,
                                    interactionBus = socialInteractionBus,
                                    onBack = { dispatch(WorkbenchAction.Back) },
                                )
                            } else {
                                SocialReadingEmpty()
                            }

                            WorkbenchRoutes.Thread -> ThreadRoutePane(
                                route = route,
                                sources = sources,
                                dependencies = threadDependencies,
                                onBack = { dispatch(WorkbenchAction.Back) },
                                onOpenAuthor = { sourceId, authorId ->
                                    if (authorId.isNotBlank()) {
                                        dispatch(
                                            WorkbenchAction.OpenRoute(
                                                WorkbenchRoutes.user(sourceId, authorId),
                                            ),
                                        )
                                    }
                                },
                                onOpenTopic = { sourceId, topicId ->
                                    if (topicId.isNotBlank()) {
                                        dispatch(
                                            WorkbenchAction.OpenRoute(
                                                WorkbenchRoutes.thread(sourceId, topicId),
                                            ),
                                        )
                                    }
                                },
                            )

                            WorkbenchRoutes.Settings -> if (settingsDependencies != null) {
                                SettingsScreenV2(
                                    dependencies = settingsDependencies,
                                    store = settingsStore,
                                    // Invites are a self-account feature: only offer the
                                    // entry when this source has a signed-in account.
                                    invites = invitesDependencies,
                                    update = updateDependencies,
                                    inviteSourceId = nav.sourceId.takeIf { id ->
                                        id.isNotBlank() &&
                                        accountState?.currentAccounts?.any { it.sourceId == id } == true
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                V2PendingPage(strings.settingsTitle)
                            }
                            WorkbenchRoutes.Compose -> ComposeScreenV2(
                                dependencies = composeDependencies,
                                modifier = Modifier.fillMaxSize(),
                                initialSourceId = nav.sourceId.takeIf { it.isNotBlank() },
                                initialChannelId = route.arguments["channel"],
                                backGuard = composeBackGuard,
                                onClose = ::finishCompose,
                            )
                            // A channel link opens the board itself; the list pane already
                            // shows the catalog, so the pane renders the topic list only.
                            WorkbenchRoutes.Channel -> ChannelScreenV2(
                                dependencies = wiredChannels,
                                sourceId = route.arguments["source"]?.takeIf { it.isNotBlank() }
                                    ?: nav.sourceId.takeIf { it.isNotBlank() }
                                    ?: firstSourceId,
                                initialChannelId = route.arguments["channel"],
                                onBack = { dispatch(WorkbenchAction.Back) },
                                topicsOnly = true,
                            )
                            WorkbenchRoutes.TopicHub -> TopicHubRoutePane(
                                route = route,
                                dependencies = topicHubDependencies,
                                onBack = { dispatch(WorkbenchAction.Back) },
                            )
                            WorkbenchRoutes.Chat -> ChatConversationRoutePane(
                                route = route,
                                source = chatSource,
                                dependencies = chatPorts.conversation,
                                onBack = { dispatch(WorkbenchAction.Back) },
                            )
                            WorkbenchRoutes.User -> ProfileRoutePane(
                                route = route,
                                dependencies = wiredProfile,
                                onBack = { dispatch(WorkbenchAction.Back) },
                            )
                            WorkbenchRoutes.Search -> SearchScreenV2(
                                dependencies = wiredSearch,
                                modifier = Modifier.fillMaxSize(),
                                initialQuery = route.arguments["q"].orEmpty(),
                                onBack = { dispatch(WorkbenchAction.Back) },
                            )

                            WorkbenchRoutes.Article -> ArticleRoutePane(
                                route = route,
                                dependencies = articleDependencies,
                                onBack = { dispatch(WorkbenchAction.Back) },
                                onOpenRelated = { summary ->
                                    dispatch(
                                        WorkbenchAction.OpenRoute(
                                            WorkbenchRoutes.article(summary.sourceId, summary.id),
                                        ),
                                    )
                                },
                            )

                            // 应用广场 / 单个应用。之前只有命令面板入口与可恢复的路由，
                            // 阅读窗格里却落到 `V2PendingPage` —— 一个打开后什么都不做的入口。
                            WorkbenchRoutes.MiniApps, WorkbenchRoutes.MiniApp ->
                                MiniAppRoutePaneV2(
                                    sourceId = route.arguments["source"]
                                        ?.takeIf { it.isNotBlank() }
                                        ?: nav.sourceId.takeIf { it.isNotBlank() }
                                        ?: firstSourceId.orEmpty(),
                                    appId = route.arguments["app"],
                                    dependencies = wiredMiniApps,
                                    modifier = Modifier.fillMaxSize(),
                                    onBack = { dispatch(WorkbenchAction.Back) },
                                )

                            // 商城：首页与商品详情共用一个宿主，因为它们是同一份数据的两种视图；
                            // 拆开会让"返回"落在一个不存在的中转页上。入口在命令面板与⋯菜单里，
                            // 但路由本身可被恢复，所以这里必须能直接渲染它。
                            WorkbenchRoutes.Store, WorkbenchRoutes.StoreProduct ->
                                StoreRoutePaneV2(
                                    sourceId = route.arguments["source"]
                                        ?.takeIf { it.isNotBlank() }
                                        ?: nav.sourceId.takeIf { it.isNotBlank() }
                                        ?: firstSourceId.orEmpty(),
                                    productId = route.arguments[WorkbenchRoutes.PRODUCT_ARG],
                                    dependencies = wiredStore,
                                    onBack = { dispatch(WorkbenchAction.Back) },
                                    onOpenProduct = { productId ->
                                        openStoreProduct.value(
                                            route.arguments["source"]
                                                ?.takeIf { it.isNotBlank() }
                                                ?: nav.sourceId,
                                            productId,
                                        )
                                    },
                                )

                            WorkbenchRoutes.Reader -> ReaderScreenV2(
                                dependencies = wiredReader,
                                modifier = Modifier.fillMaxSize(),
                                onBack = { dispatch(WorkbenchAction.Back) },
                            )

                            // The in-app browser is a real destination: Back returns to
                            // what the user was reading, and its URL survives a restart
                            // (see WorkbenchNavCodecV2's restorable arguments).
                            WorkbenchRoutes.Browser -> BrowserPageV2(
                                initialUrl = route.arguments[WorkbenchRoutes.URL_ARG].orEmpty(),
                                onOpenExternal = { url -> openExternal(url) },
                                modifier = Modifier.fillMaxSize(),
                            )

                            // Library tabs live in the list pane; the reading pane has no
                            // target of its own and says so instead of a pending page.
                            WorkbenchRoutes.History, WorkbenchRoutes.ReadLater ->
                                LibrarySectionReadingHintV2(librarySection)

                            else -> V2PendingPage(strings.readingEmptyTitle)
                        }
                    },
                )
                // Above the shell and below the sheets: a challenge can arrive while any page
                // is open, and answering it is what resumes the suspended request.
                ThreadChallengeOverlayV2(
                    challenge = challenge,
                    onDismiss = onDismissChallenge,
                    onSuccess = onChallengeSuccess,
                )
                // App-level surfaces (link confirm, clipboard offer, in-app browser
                // hand-off, frame diagnostics) live in their own file so this one does
                // not grow with them.
                AppLevelOverlaysV2(
                    linkPolicy = linkPolicy,
                    clipboardIntake = clipboardIntake,
                    clipboardState = clipboardState,
                    diagnosticsState = diagnosticsState,
                    onOpenInBrowser = { url ->
                        dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.browser(url)))
                        Unit
                    },
                    onOpenExternal = { url -> openExternal(url) },
                )
                ReadLaterBubbleV2(
                    count = readLaterCount,
                    // The Library destination owns the queue page; the bubble is for the
                    // rest of the app, and never for the page it points at.
                    visible = nav.destination != WorkbenchDestination.Library,
                    onClick = {
                        dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Library))
                        dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.readLater))
                    },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
            if (boundary != null) {
                CrashBoundaryV2(holder = boundary) { shellContent() }
            } else {
                shellContent()
            }
        }

        // The sheet/login are app-level overlays, not routes: they stack above the
        // shell and disappear from composition when closed (disposing the WebView).
        val accountStoreSnapshot = resolvedAccountStore
        val accountSnapshot = accountState
        if (accountStoreSnapshot != null &&
            accountSnapshot != null &&
            accountSnapshot.mode != AccountSheetModeV2.Closed
        ) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    when (accountSnapshot.mode) {
                        AccountSheetModeV2.List -> AccountSheetV2(
                            state = accountSnapshot,
                            onEvent = accountStoreSnapshot::dispatch,
                        )

                        AccountSheetModeV2.Login -> AccountLoginHostV2(
                            state = accountSnapshot,
                            onEvent = accountStoreSnapshot::dispatch,
                        )

                        AccountSheetModeV2.Closed -> Unit
                    }
                }
            }
        }

        // First run: blocking until guest/login is chosen; the shell keeps composing underneath.
        if (onboardingStore != null && onboardingState?.visible == true) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    AuthOnboardingSheetV2(
                        state = onboardingState,
                        onEvent = onboardingStore::dispatch,
                    )
                }
            }
        }

        // Credentials the server refused, visible without opening the overlay.
        val onboardingAccountStore = resolvedAccountStore
        val onboardingAccountState = accountState
        if (onboardingAccountStore != null &&
            onboardingAccountState != null &&
            onboardingAccountState.mode == AccountSheetModeV2.Closed &&
            onboardingAccountState.expiredAccounts.isNotEmpty()
        ) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        AuthSessionExpiryBannerV2(
                            expiries = onboardingAccountState.expiredAccounts.mapNotNull { account ->
                                val owner = onboardingAccountState.source(account.sourceId)
                                    ?: return@mapNotNull null
                                AuthSessionExpiryV2(
                                    accountId = account.id,
                                    sourceId = account.sourceId,
                                    sourceName = owner.name,
                                    accountName = account.displayName,
                                    message = onboardingAccountState.expiryMessage(account.id),
                                )
                            },
                            onReauthenticate = {
                                onboardingAccountStore.dispatch(
                                    AccountEventV2.RequestReauthenticate(it.accountId),
                                )
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }

        // The quick panel is an app-level overlay with its own focus and Esc handler,
        // so the shell never sees Esc while it is open.
        if (inboxQuickPanelOpen) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    InboxQuickPanelV2(
                        state = inboxQuickState,
                        onEvent = inboxQuickStore::dispatch,
                        onDismiss = { inboxQuickPanelOpen = false },
                        onViewAll = {
                            inboxQuickPanelOpen = false
                            dispatch(
                                WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox),
                            )
                        },
                        onOpenItem = { item ->
                            inboxQuickPanelOpen = false
                            val route = inboxRoute(item)
                            if (route != null) {
                                dispatch(WorkbenchAction.OpenRoute(route))
                            } else {
                                dispatch(WorkbenchAction.SelectItem(item.id))
                                dispatch(
                                    WorkbenchAction.SelectDestination(
                                        WorkbenchDestination.Inbox,
                                    ),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun SocialPostRoutePane(
    route: WorkbenchRoute,
    dependencies: SocialDependenciesV2,
    interactionBus: SocialInteractionBusV2,
    onBack: () -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val postId = route.arguments["post"].orEmpty()
    SocialPostScreenV2(
        sourceId = sourceId,
        postId = postId,
        dependencies = dependencies,
        link = route.arguments["link"],
        interactionBus = interactionBus,
        onBack = onBack,
    )
}

/** Desktop reading pane for the social timeline: pick a post, nothing else. */
@Composable
private fun SocialReadingEmpty() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "社交",
            body = "从左侧选择一条动态查看详情。",
        )
    }
}

@Composable
private fun TopicHubRoutePane(
    route: WorkbenchRoute,
    dependencies: TopicHubDependenciesV2,
    onBack: () -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val topicId = route.arguments["topic"].orEmpty()
    ai.saniou.thread.v2.TopicHubScreenV2(
        sourceId = sourceId,
        topicId = topicId,
        topicName = route.arguments["name"].orEmpty(),
        dependencies = dependencies,
        onBack = onBack,
    )
}

@Composable
private fun ThreadRoutePane(
    route: WorkbenchRoute,
    sources: List<ThreadV2Source>,
    dependencies: ThreadDependenciesV2,
    onBack: () -> Unit,
    onOpenAuthor: (sourceId: String, authorId: String) -> Unit,
    /** 相关话题: the host owns the route grammar, the page only reports the topic id. */
    onOpenTopic: (sourceId: String, topicId: String) -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val threadId = route.arguments["thread"].orEmpty()
    val privateMessage = route.arguments[WorkbenchRoutes.PM_ARG] == "1"
    val floor = route.arguments[WorkbenchRoutes.FLOOR_ARG]?.toLongOrNull()
    val postId = route.arguments[WorkbenchRoutes.POST_ARG]
    val poOnly = route.arguments[WorkbenchRoutes.PO_ARG] == "1"
    val reverse = route.arguments[WorkbenchRoutes.REVERSE_ARG] == "1"
    val bookmarkId = route.arguments[WorkbenchRoutes.BOOKMARK_ARG]
    val bookmarkFloor = route.arguments[WorkbenchRoutes.BOOKMARK_FLOOR_ARG]?.toLongOrNull()
    val source = sources.firstOrNull { it.id == sourceId }
    val initialState = remember(
        sourceId, threadId, source, privateMessage, floor, postId, poOnly, reverse,
        bookmarkId, bookmarkFloor,
    ) {
        threadInitialStateV2(
            topicId = threadId,
            sourceId = sourceId,
            sourceName = source?.name ?: sourceId,
            accent = source?.accent ?: SourceIdentityTableV2.accentFor(sourceId),
            capabilities = source?.capabilities ?: SourceCapabilities.Default,
            variant = ThreadVariantV2.Discussion,
            privateMessage = privateMessage,
            floor = floor,
            postId = postId,
            poOnly = poOnly,
            reverse = reverse,
            bookmarkId = bookmarkId,
            bookmarkFloor = bookmarkFloor,
        )
    }
    // ThreadScreenV2 keys its store on the topic id only; key the whole pane so the
    // same topic id under a different source still gets a fresh read.
    key(sourceId, threadId, privateMessage) {
        ThreadScreenV2(
            initialState = initialState,
            dependencies = dependencies,
            onBack = onBack,
            onAuthorClick = { authorId -> onOpenAuthor(sourceId, authorId) },
            onOpenTopic = { topicId -> onOpenTopic(sourceId, topicId) },
        )
    }
}

/** Chat conversation route: the page owns its 56dp header, so the shell chrome is hidden. */
@Composable
private fun ChatConversationRoutePane(
    route: WorkbenchRoute,
    source: ThreadV2Source?,
    dependencies: ChatConversationDependenciesV2,
    onBack: () -> Unit,
) {
    val channelId = route.arguments["channel"].orEmpty()
    if (channelId.isBlank()) {
        V2PendingPage(WorkbenchStrings.Default.chat)
        return
    }
    ChatConversationScreenV2(
        sourceId = source?.id.orEmpty(),
        channelId = channelId,
        dependencies = dependencies,
        sourceName = source?.name.orEmpty(),
        onBack = onBack,
    )
}

/** Profile reading route: the page owns its own 56 header, so the shell chrome is hidden. */
@Composable
private fun ProfileRoutePane(
    route: WorkbenchRoute,
    dependencies: ProfileDependenciesV2,
    onBack: () -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val userId = route.arguments["user"].orEmpty()
    if (sourceId.isBlank() || userId.isBlank()) {
        V2PendingPage(WorkbenchStrings.Default.userProfile)
        return
    }
    key(sourceId, userId) {
        ProfileScreenV2(
            sourceId = sourceId,
            userId = userId,
            dependencies = dependencies,
            onBack = onBack,
        )
    }
}

/** Article reading route: the page owns its own 56 header, so the shell chrome is hidden. */
@Composable
private fun ArticleRoutePane(
    route: WorkbenchRoute,
    dependencies: ArticleDependenciesV2,
    onBack: () -> Unit,
    onOpenRelated: (ArticleSummaryV2) -> Unit,
) {
    val articleId = route.arguments["article"]
    if (articleId.isNullOrBlank()) {
        V2PendingPage(WorkbenchStrings.Default.readingEmptyTitle)
        return
    }
    key(articleId) {
        ArticleScreenV2(
            initialState = remember(articleId) { ArticleStateV2(articleId = articleId) },
            dependencies = dependencies,
            onBack = onBack,
            onOpenRelated = onOpenRelated,
        )
    }
}

/** Library owns its store so switching destinations keeps filters and scroll semantics. */
@Composable
private fun LibraryPaneV2(
    dependencies: LibraryDependenciesV2,
    refreshToken: WorkbenchRoute,
    onOpenReader: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) {
        LibraryStoreV2(
            dependencies = dependencies,
            scope = scope,
            // The header only offers cloud sync when the host bound a real
            // subscription set; the initial state carries that fact.
            initialState = LibraryStateV2(syncAvailable = dependencies.syncAvailable),
        )
    }
    LaunchedEffect(store) { store.start() }
    // Returning from an article keeps this pane composed; the route token is the
    // cue to re-read the database so an article unbookmarked in the reader no
    // longer shows a Library row.
    LaunchedEffect(refreshToken) { store.refresh() }
    WorkbenchRefreshEffectV2(store) { store.refresh() }
    val state by store.state.collectAsState()
    LibraryPageV2(
        state = state,
        onEvent = store::dispatch,
        onOpenReader = onOpenReader,
    )
}

/** Inbox pages through the repository; it stops when the pane leaves. */
@Composable
private fun InboxPaneV2(
    dependencies: InboxDependenciesV2,
    refreshToken: WorkbenchRoute,
    selectedItemId: String?,
    onSelectionConsumed: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) { InboxStoreV2(dependencies, scope) }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    // Reading a notification's content can change its read state elsewhere; the
    // route token re-reads the first page when the pane becomes active again.
    LaunchedEffect(refreshToken) { store.refresh() }
    WorkbenchRefreshEffectV2(store) { store.refresh() }
    val state by store.state.collectAsState()
    // Detail handoff from the quick panel: open the real sheet once the row is in
    // the loaded window, then clear the shell selection so a later visit does not
    // re-open it.
    LaunchedEffect(selectedItemId, state.items) {
        val id = selectedItemId ?: return@LaunchedEffect
        if (state.item(id) != null) {
            store.dispatch(InboxEventV2.ItemClicked(id))
            onSelectionConsumed()
        }
    }
    InboxPageV2(state = state, onEvent = store::dispatch)
}

/**
 * Thread when the bookmark points at a topic, article when it points at a reader
 * article. Note/link/image/media rows have no reading route — null means the
 * detail sheet is the destination instead of a fabricated article id.
 */
private fun libraryRoute(item: LibraryItemV2): WorkbenchRoute? = when {
    // A floor bookmark names a post inside a topic: the route carries the floor
    // (and the post as a fallback) so the reader lands on it instead of the OP.
    item.topicId != null && item.topicSourceId != null -> WorkbenchRoutes.thread(
        sourceId = item.topicSourceId,
        threadId = item.topicId,
        postId = item.postId,
        floor = item.floor,
        bookmarkId = item.id,
        bookmarkFloor = (item.bookmark as? Bookmark.Quote)?.floor,
    )

    item.articleId != null -> WorkbenchRoutes.article("feed", item.articleId)
    else -> null
}

/**
 * Real destination of an activity row, taken from the repository's own deep link.
 * A draft that the v2 composer cannot restore (TOPIC target) is not offered as
 * openable by [WorkbenchActivityItem.canOpen].
 */
private fun openActivityDeepLink(
    item: WorkbenchActivityItem,
    dispatch: (WorkbenchAction) -> Unit,
) {
    if (!item.canOpen) return
    val link = item.deepLink ?: return
    val sourceId = link.sourceId
    when (link.destination) {
        WorkspaceDestination.FORUM -> {
            if (sourceId != null) dispatch(WorkbenchAction.SelectSource(sourceId))
            val draftKey = link.draftKey
            if (draftKey != null) {
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.compose(
                            draftKey.targetId.takeIf {
                                draftKey.targetKind == PostDraftTargetKind.CHANNEL
                            },
                        ),
                    ),
                )
            } else {
                dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Channels))
            }
        }

        WorkspaceDestination.READER -> dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.reader))
        WorkspaceDestination.FEED -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Feed),
        )

        WorkspaceDestination.SEARCH -> dispatch(
            WorkbenchAction.OpenRoute(WorkbenchRoutes.search()),
        )

        WorkspaceDestination.BOOKMARKS -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Library),
        )

        WorkspaceDestination.INBOX -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox),
        )

        WorkspaceDestination.HISTORY -> dispatch(
            WorkbenchAction.OpenRoute(
                route = WorkbenchRoutes.history,
                destination = WorkbenchDestination.Library,
            ),
        )

        WorkspaceDestination.ACTIVITY -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Home),
        )

        // v2 has no separate operations screen; source health/actions live in Settings.
        WorkspaceDestination.OPERATIONS,
        WorkspaceDestination.SETTINGS,
        -> dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
    }
}

/** Route from the event's content reference; null means the detail sheet is the target. */
private fun inboxRoute(item: InboxItemV2): WorkbenchRoute? {
    val reference = item.event.reference
    return when (reference?.kind) {
        ContentReferenceKind.TOPIC ->
            WorkbenchRoutes.thread(reference.sourceId ?: item.sourceId, reference.id)

        ContentReferenceKind.COMMENT -> WorkbenchRoutes.thread(
            reference.sourceId ?: item.sourceId,
            reference.parentId ?: reference.id,
        )

        ContentReferenceKind.ARTICLE ->
            WorkbenchRoutes.article(reference.sourceId ?: item.sourceId, reference.id)

        // No fabricated article id and no source-specific notification page exists
        // in the v2 route grammar: the caller opens the Inbox detail sheet instead.
        else -> null
    }
}

/** Honest route placeholder: no fake rows and no claim that the feature is complete. */
@Composable
private fun V2PendingPage(title: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = title,
            body = PendingBody,
        )
    }
}

/** Stable default so `remember(chatPortsFor)` never churns when Chat is not wired. */
private val EmptyChatPortsFor: (String) -> ChatPortsV2 = { ChatPortsV2() }

private const val PendingBody =
    "该路由仍在迁移到 Thread 2.0，暂未接入真实数据；当前只保留导航与返回。"

private fun buildChrome(
    nav: WorkbenchNavState,
    sources: List<ThreadV2Source>,
    strings: WorkbenchStrings,
    refreshing: Boolean,
    account: WorkbenchAccount? = null,
    storeEntry: StoreEntryV2 = StoreEntryV2.Hidden,
): WorkbenchChrome {
    val selected = sources.firstOrNull { it.id == nav.sourceId } ?: sources.firstOrNull()
    val unreadTotal = sources.sumOf { it.unread }
    val listTitle = when (nav.destination) {
        WorkbenchDestination.Home -> strings.home
        WorkbenchDestination.Channels -> strings.channels
        WorkbenchDestination.Feed -> strings.feed
        WorkbenchDestination.Library -> strings.library
        WorkbenchDestination.Inbox -> strings.inbox
        WorkbenchDestination.Chat -> strings.chat
    }
    val breadcrumb = when (nav.topRoute.name) {
        WorkbenchRoutes.Thread -> breadcrumbFor(selected, strings.threadPlaceholder)
        WorkbenchRoutes.Settings -> breadcrumbFor(selected, strings.settingsTitle)
        WorkbenchRoutes.Compose -> breadcrumbFor(selected, strings.composeHint)
        WorkbenchRoutes.Channel -> breadcrumbFor(selected, strings.channelPlaceholder)
        WorkbenchRoutes.Article -> breadcrumbFor(selected, strings.threadPlaceholder)
        WorkbenchRoutes.Reader -> breadcrumbFor(selected, "订阅")
        WorkbenchRoutes.Search -> breadcrumbFor(selected, strings.search)
        WorkbenchRoutes.User -> breadcrumbFor(selected, strings.userProfile)
        WorkbenchRoutes.Chat -> breadcrumbFor(selected, strings.chat)
        WorkbenchRoutes.Browser -> breadcrumbFor(selected, "内置浏览器")
        WorkbenchRoutes.MiniApps -> breadcrumbFor(selected, "应用广场")
        WorkbenchRoutes.MiniApp -> breadcrumbFor(selected, "应用")
        WorkbenchRoutes.Store -> breadcrumbFor(selected, "商城")
        WorkbenchRoutes.StoreProduct -> breadcrumbFor(selected, "商品")
        else -> emptyList()
    }
    return WorkbenchChrome(
        sourceId = selected?.id.orEmpty(),
        sourceName = selected?.name ?: strings.sources,
        sourceKind = selected?.accent ?: ThreadSourceV2.Feed,
        sources = sources.map { source ->
            WorkbenchSource(
                id = source.id,
                name = source.name,
                kind = source.accent,
                unread = source.unread,
            )
        },
        account = account,
        status = WorkbenchStatus(WorkbenchStatusKind.Ok),
        chatSupported = selected?.capabilities?.supportsChat == true,
        miniAppsSupported = selected?.capabilities?.supportsMiniApps == true,
        storeEntry = storeEntry,
        listTitle = listTitle,
        breadcrumb = breadcrumb,
        unreadCounts = if (unreadTotal > 0) {
            mapOf(
                WorkbenchDestination.Channels to unreadTotal,
                WorkbenchDestination.Feed to unreadTotal,
                WorkbenchDestination.Inbox to unreadTotal,
            )
        } else {
            emptyMap()
        },
        refreshing = refreshing,
    )
}

/**
 * The chrome avatar shows a real stored account: the current account of the
 * viewed source, or any current account when this source is signed out. The
 * detail line names the account's own source, so the avatar never claims the
 * viewed source is logged in.
 */
private fun AccountStateV2.workbenchAccount(sourceId: String): WorkbenchAccount? {
    val account = chromeAccountFor(sourceId) ?: return null
    return WorkbenchAccount(
        name = account.displayName,
        detail = source(account.sourceId)?.name,
    )
}

/**
 * The account the chrome avatar represents: this source's current account, any
 * other account stored for this source, then another source's current account.
 * Never a synthesized row — when the account map is empty this returns null.
 */
private fun AccountStateV2.chromeAccountFor(sourceId: String): AccountV2? =
    currentAccountFor(sourceId) ?: accountsFor(sourceId).firstOrNull() ?: currentAccounts.firstOrNull()

private fun breadcrumbFor(
    source: ThreadV2Source?,
    last: String,
): List<ThreadBreadcrumbSegmentV2> = if (source == null) {
    listOf(ThreadBreadcrumbSegmentV2(last))
} else {
    listOf(
        ThreadBreadcrumbSegmentV2(source.name, source = source.accent),
        ThreadBreadcrumbSegmentV2(last),
    )
}

/** `FeedItemV2.id` is `"<sourceId>:<topicId>"` in the production adapter. */
private fun FeedItemV2.threadId(): String {
    val prefix = "$sourceId:"
    return if (id.startsWith(prefix)) id.removePrefix(prefix) else id
}

/** Reads the catalog + unread counts once and keeps them live for the shell chrome. */
@Composable
private fun rememberThreadV2Sources(
    sourceRepository: SourceRepository,
    inboxRepository: InboxRepository,
): List<ThreadV2Source> {
    val state = produceState(
        initialValue = emptyList<ThreadV2Source>(),
        sourceRepository,
        inboxRepository,
    ) {
        combine(
            sourceRepository.observeAvailableSources(),
            inboxRepository.observeSummary(),
        ) { sources, summary ->
            val unread = summary.sourceCounts.associate { count -> count.sourceId to count.unread }
            sources.map { source -> source.toThreadV2Source(unread[source.id] ?: 0) }
        }.catch { /* keep the last catalog on a transient repository error */ }
            .collect { value = it }
    }
    return state.value
}

private fun ShareService?.shareLink(title: String, link: String) {
    val text = listOf(title, link).filter { it.isNotBlank() }.joinToString("\n")
    if (text.isNotBlank()) {
        this?.shareText(text, title.ifBlank { null })
    }
}
