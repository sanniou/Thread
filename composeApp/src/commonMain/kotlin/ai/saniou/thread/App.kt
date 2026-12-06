package ai.saniou.thread

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.feature.feed.di.feedModule
import ai.saniou.forum.di.forumFeatureModule
import ai.saniou.forum.workflow.image.imagePreviewModule
import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.reader.di.readerModule
import ai.saniou.thread.app.AppPlatformServices
import ai.saniou.thread.app.AppShell
import ai.saniou.thread.app.AppShellServices
import ai.saniou.thread.app.AppStateHolder
import ai.saniou.thread.app.ChallengeDependencies
import ai.saniou.thread.app.ChallengeStateHolder
import ai.saniou.thread.app.ShellAmbientDependencies
import ai.saniou.thread.app.ShellAmbientStateHolder
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.app.WorkspaceSessionDependencies
import ai.saniou.thread.app.WorkspaceSessionStateHolder
import ai.saniou.thread.data.di.dataModule
import ai.saniou.thread.data.source.tieba.TiebaInboxSync
import ai.saniou.thread.data.source.tieba.TiebaUserLikeForumSync
import ai.saniou.thread.db.Database
import ai.saniou.thread.di.appModule
import ai.saniou.thread.domain.di.domainModule
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.activity.ObserveActivityCenterUseCase
import ai.saniou.thread.domain.usecase.operations.BuildProductCommandsUseCase
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.domain.usecase.workspace.ValidateRestorableContentUseCase
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import org.jetbrains.compose.resources.getString
import org.kodein.di.DI
import org.kodein.di.bindConstant
import org.kodein.di.bindSingleton
import org.kodein.di.compose.withDI
import org.kodein.di.direct
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_543fab9d19
import thread.composeapp.generated.resources.s_abe10f8a12
import thread.composeapp.generated.resources.s_cd0aecbcd0
import org.kodein.di.instance

fun createAppDi(databaseOverride: Database? = null) = DI {
    import(domainModule)
    import(dataModule)
    import(readerModule)
    import(feedModule)
    import(imagePreviewModule)
    import(forumFeatureModule)
    import(appModule)
    // The update checker needs the installed version, which is the same constant the About
    // page shows (guarded against gradle.properties drift by SettingsBuildInfoV2Test).
    bindConstant<String>(tag = "appVersion") {
        ai.saniou.thread.v2.settings.ThreadBuildInfoV2.VERSION
    }
    if (databaseOverride != null) {
        bindSingleton<Database>(overrides = true) { databaseOverride }
    }
}

/**
 * Legacy re-export: detail routes moved to [ai.saniou.thread.app.Routes] with the
 * rest of the shell, but feature modules already import them from this package.
 * Remove once those imports are migrated in the same wave that touches them.
 */
typealias FeedTopicRoute = ai.saniou.thread.app.FeedTopicRoute

typealias ForumUserRoute = ai.saniou.thread.app.ForumUserRoute

/**
 * Public entry point. It only builds the DI graph, wires the composition-scoped
 * services and delegates everything else to the shell.
 */
@Composable
fun App(
    attachmentPicker: AttachmentPicker? = null,
    appEntryController: AppEntryController? = null,
    shareService: ShareService? = null,
    userDataFileService: UserDataFileService? = null,
    systemNotificationService: SystemNotificationService? = null,
    backgroundRefreshBridge: BackgroundRefreshBridge? = null,
) {
    val di = remember { createAppDi() }
    withDI(di) {
        val settingsRepository: SettingsRepository by di.instance()
        val workspaceSessionRepository: WorkspaceSessionRepository by di.instance()
        val appearanceRepository: AppearanceRepository by di.instance()
        val challengeHandler: UiChallengeHandler by di.instance()
        val inboxRepository: InboxRepository by di.instance()
        val socialRepository: SocialRepository by di.instance()
        val tiebaInboxSync: TiebaInboxSync by di.instance()
        val tiebaUserLikeForumSync: TiebaUserLikeForumSync by di.instance()
        val readerScheduler: ReaderRefreshScheduler by di.instance()
        val observeActivityCenter: ObserveActivityCenterUseCase by di.instance()
        val searchLocalContent: SearchLocalContentUseCase by di.instance()
        val validateRestorableContent: ValidateRestorableContentUseCase by di.instance()
        val executeProductAction: ExecuteProductActionUseCase by di.instance()
        val buildProductCommands: BuildProductCommandsUseCase by di.instance()
        val contentLinkRepository: ContentLinkRepository by di.instance()

        val scope = rememberCoroutineScope()
        val resolvedEntryController = remember(appEntryController) {
            appEntryController ?: AppEntryController()
        }
        val platform = remember(
            resolvedEntryController,
            attachmentPicker,
            shareService,
            userDataFileService,
            systemNotificationService,
            backgroundRefreshBridge,
        ) {
            AppPlatformServices(
                attachmentPicker = attachmentPicker,
                appEntryController = resolvedEntryController,
                shareService = shareService,
                userDataFileService = userDataFileService,
                systemNotificationService = systemNotificationService,
                backgroundRefreshBridge = backgroundRefreshBridge,
            )
        }
        val shellServices = remember(platform) {
            AppShellServices(
                platform = platform,
                searchLocalContent = searchLocalContent,
                validateRestorableContent = validateRestorableContent,
                buildProductCommands = buildProductCommands,
                executeProductAction = executeProductAction,
                contentLinkRepository = contentLinkRepository,
            )
        }
        val sessionHolder = remember(di, scope) {
            WorkspaceSessionStateHolder(
                dependencies = WorkspaceSessionDependencies(
                    sessions = workspaceSessionRepository,
                    observeForumSourceId = { settingsRepository.observeValue<String>("current_source_id") },
                ),
                scope = scope,
            )
        }
        val challengeHolder = remember(di, scope) {
            ChallengeStateHolder(
                dependencies = ChallengeDependencies(
                    challengeEvents = challengeHandler.challengeEvents,
                    forwardResult = { sourceId, success, cookies ->
                        challengeHandler.onChallengeResult(sourceId, success, cookies)
                    },
                ),
                scope = scope,
            )
        }
        val ambientHolder = remember(di, scope) {
            ShellAmbientStateHolder(
                dependencies = ShellAmbientDependencies(
                    observeAppearance = { appearanceRepository.observe() },
                    observeActivity = { observeActivityCenter() },
                ),
                scope = scope,
            )
        }
        val bootstrapCoordinator = remember(di, scope) {
            ShellBootstrapCoordinator(
                dependencies = ShellBootstrapDependencies(
                    readerScheduler = readerScheduler,
                    backgroundRefreshBridge = backgroundRefreshBridge,
                    fallbackRefresh = {
                        readerScheduler.refreshDueNow()
                        socialRepository.refresh(direction = CursorDirection.NEWER)
                        tiebaInboxSync.refresh(maxPages = 1)
                        tiebaUserLikeForumSync.syncCurrentUserFavorites()
                    },
                    observeInboxSummary = { inboxRepository.observeSummary() },
                    notificationService = systemNotificationService,
                    notificationTexts = ShellNotificationTextResolver { text ->
                        when (text) {
                            ShellNotificationText.InboxTitle -> getString(Res.string.s_cd0aecbcd0)
                            ShellNotificationText.SingleUnread -> getString(Res.string.s_543fab9d19)
                            is ShellNotificationText.MultipleUnread ->
                                getString(Res.string.s_abe10f8a12, text.delta)
                        }
                    },
                ),
                scope = scope,
            )
        }
        val stateHolder = remember(di, scope, sessionHolder, challengeHolder, ambientHolder, bootstrapCoordinator) {
            AppStateHolder(
                sessionHolder = sessionHolder,
                challengeHolder = challengeHolder,
                ambientHolder = ambientHolder,
                bootstrapCoordinator = bootstrapCoordinator,
                scope = scope,
            )
        }
        DisposableEffect(stateHolder) {
            stateHolder.start()
            onDispose { stateHolder.stop() }
        }
        val state by stateHolder.state.collectAsState()
        AppShell(
            state = state,
            services = shellServices,
            onEvent = stateHolder::handle,
        )
    }
}
