package ai.saniou.thread.v2.app

import ai.saniou.thread.domain.usecase.reader.SetArticleBookmarkUseCase
import ai.saniou.thread.v2.chat.ChatPortsV2
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SettingsStoreV2
import ai.saniou.thread.v2.wiring.DomainAccountDependenciesV2
import ai.saniou.thread.v2.wiring.DomainArticleDependenciesV2
import ai.saniou.thread.v2.wiring.DomainAuthOnboardingDependenciesV2
import ai.saniou.thread.v2.wiring.DomainCdnSettingsV2
import ai.saniou.thread.v2.wiring.DomainChannelDependenciesV2
import ai.saniou.thread.v2.wiring.DomainChatDependenciesV2
import ai.saniou.thread.v2.wiring.DomainComposeDependenciesV2
import ai.saniou.thread.v2.wiring.DomainFeedDependenciesV2
import ai.saniou.thread.v2.wiring.DomainHistoryDependenciesV2
import ai.saniou.thread.v2.wiring.DomainInboxDependenciesV2
import ai.saniou.thread.v2.wiring.DomainInvitesDependenciesV2
import ai.saniou.thread.v2.wiring.DomainLibraryDependenciesV2
import ai.saniou.thread.v2.wiring.DomainMiniAppDependenciesV2
import ai.saniou.thread.v2.wiring.DomainNetworkDiagnosticsV2
import ai.saniou.thread.v2.wiring.DomainNetworkSettingsV2
import ai.saniou.thread.v2.wiring.DomainProfileDependenciesV2
import ai.saniou.thread.v2.wiring.DomainReadLaterDependenciesV2
import ai.saniou.thread.v2.wiring.DomainReaderDependenciesV2
import ai.saniou.thread.v2.wiring.DomainSearchDependenciesV2
import ai.saniou.thread.v2.wiring.DomainSettingsDependenciesV2
import ai.saniou.thread.v2.wiring.DomainSocialDependenciesV2
import ai.saniou.thread.v2.wiring.DomainStoreDependenciesV2
import ai.saniou.thread.v2.wiring.DomainThreadDependenciesV2
import ai.saniou.thread.v2.wiring.DomainTopicHubDependenciesV2
import ai.saniou.thread.v2.wiring.ReaderArticleStateV2
import ai.saniou.thread.v2.wiring.SearchHistoryStoreV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.first


/**
 * The surface wiring: one adapter per destination, plus the settings/update stores.
 *
 * Read after [ThreadV2CoreDependencies]; the `remember` keys are exactly the ones the
 * app body used, so an adapter is still created once per key change and never twice.
 */

@Composable
internal fun rememberThreadV2SurfaceDependencies(
    host: ThreadV2HostPorts,
    core: ThreadV2CoreDependencies,
): ThreadV2SurfaceDependencies {
    val libraryDependencies = remember(
            core.repositories.bookmarkRepository,
            core.bookmarkQueryRepository,
            core.repositories.readerRepository,
            core.repositories.subscriptionRepository,
            host.clipboard,
            host.uriHandler,
        ) {
            DomainLibraryDependenciesV2(
                bookmarkRepository = core.repositories.bookmarkRepository,
                bookmarkQuery = core.bookmarkQueryRepository,
                articleState = ReaderArticleStateV2(core.repositories.readerRepository),
                onCopyLink = host.clipboard::copyText,
                onOpenLink = { link -> runCatching { host.uriHandler.openUri(link) } },
                subscriptionRepository = core.repositories.subscriptionRepository,
            )
        }

    val readLaterDependencies = remember(
            core.repositories.readLaterRepository,
            core.repositories.sourceRepository,
            host.uriHandler,
        ) {
            DomainReadLaterDependenciesV2(
                repository = core.repositories.readLaterRepository,
                sourceNameFor = { sourceId -> core.repositories.sourceRepository.getSource(sourceId)?.name },
                onOpenLink = { link -> runCatching { host.uriHandler.openUri(link) } },
            )
        }

    val historyDependencies = remember(
            core.repositories.historyRepository,
            core.repositories.channelRepository,
            core.readLaterWriter,
            host.userDataFileService,
            host.clipboard,
        ) {
            DomainHistoryDependenciesV2(
                historyRepository = core.repositories.historyRepository,
                readLaterWriter = core.readLaterWriter,
                channelRepository = core.repositories.channelRepository,
                fileService = host.userDataFileService,
                onCopyText = host.clipboard::copyText,
            )
        }

    val inboxDependencies = remember(
            core.repositories.inboxRepository,
            core.repositories.sourceRepository,
            core.inboxPagingRepository,
            core.repositories.notificationSync,
            core.repositories.connectorRegistry,
            core.inboxNoticePort,
            host.clipboard,
            core.blockFilter,
        ) {
            DomainInboxDependenciesV2(
                inboxRepository = core.repositories.inboxRepository,
                sourceRepository = core.repositories.sourceRepository,
                inboxPaging = core.inboxPagingRepository,
                notificationSync = core.repositories.notificationSync,
                registry = core.repositories.connectorRegistry,
                notice = core.inboxNoticePort,
                onCopy = host.clipboard::copyText,
                blockFilter = core.blockFilter,
            )
        }

    val feedDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            core.repositories.bookmarkRepository,
            core.repositories.topicRepository,
            core.repositories.reactionRepository,
            core.repositories.settingsRepository,
            core.bookmarkWriter,
            host.clipboard,
            host.shareService,
            core.blockFilter,
        ) {
            DomainFeedDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                onCopy = host.clipboard::copyText,
                onShare = { title, link -> host.shareService.shareLink(title, link) },
                // 「不感兴趣」is a server-side dislike: it only succeeds when the source
                // really has a reaction connector, otherwise the row stays visible and
                // the page shows the failure instead of hiding it locally.
                onNotInterested = { item ->
                    core.repositories.reactionRepository.submitNotInterested(
                        sourceId = item.sourceId,
                        topicId = item.id.substringAfter(':'),
                        channelId = null,
                    ).map { }
                },
                bookmarkWriter = core.bookmarkWriter,
                topicRepository = core.repositories.topicRepository,
                registry = core.repositories.connectorRegistry,
                blockFilter = core.blockFilter,
                // View mode, column count and pinned tabs are view preferences, not session
                // state: without the store they reset on every restart.
                settings = core.repositories.settingsRepository,
            )
        }

    val socialDependencies = remember(
            core.repositories.socialRepository,
            host.clipboard,
            host.shareService,
            host.uriHandler,
            core.blockFilter,
        ) {
            DomainSocialDependenciesV2(
                socialRepository = core.repositories.socialRepository,
                onOpenExternal = { url -> runCatching { host.uriHandler.openUri(url) } },
                onCopy = host.clipboard::copyText,
                onShare = { title, link -> host.shareService.shareLink(title, link) },
                blockFilter = core.blockFilter,
            )
        }

    val threadDependencies = remember(
            core.repositories.topicRepository,
            core.repositories.sourceRepository,
            core.repositories.postRepository,
            core.repositories.connectorRegistry,
            core.repositories.contentBlockRepository,
            core.repositories.accountRepository,
            core.bookmarkWriter,
            core.drafts,
            host.attachmentPicker,
            host.clipboard,
            host.shareService,
        ) {
            DomainThreadDependenciesV2(
                topicRepository = core.repositories.topicRepository,
                sourceRepository = core.repositories.sourceRepository,
                postRepository = core.repositories.postRepository,
                historyRepository = core.repositories.historyRepository,
                registry = core.repositories.connectorRegistry,
                bookmarkRepository = core.repositories.bookmarkRepository,
                bookmarkWriter = core.bookmarkWriter,
                contentBlockRepository = core.repositories.contentBlockRepository,
                postDraftRepository = core.drafts,
                attachmentPicker = host.attachmentPicker,
                onCopy = host.clipboard::copyText,
                onShare = { title, link -> host.shareService.shareLink(title, link) },
                // The reader's own id decides 编辑/删除/楼中楼「自己」标记. Resolving it per
                // source (not once at construction) is what makes a multi-source session
                // correct: the same person has a different id on every site.
                currentUserIdFor = { sourceId ->
                    core.repositories.accountRepository
                        .getCurrentAccount(sourceId)
                        .first()
                        ?.let { account -> account.uid ?: account.id }
                },
            )
        }

    val channelDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            core.repositories.settingsRepository,
        ) {
            DomainChannelDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                settings = core.repositories.settingsRepository,
                onShare = { title, link -> host.shareService.shareLink(title, link) },
            )
        }

    val topicHubDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.topicHubRepository,
            core.repositories.connectorRegistry,
        ) {
            DomainTopicHubDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                topicHubRepository = core.repositories.topicHubRepository,
                registry = core.repositories.connectorRegistry,
            )
        }

    val composeDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.postRepository,
            core.drafts,
            host.attachmentPicker,
        ) {
            DomainComposeDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                postRepository = core.repositories.postRepository,
                draftRepository = core.drafts,
                attachmentPicker = host.attachmentPicker,
                searchConnectorRegistry = core.repositories.connectorRegistry,
            )
        }

    val articleDependencies = remember(
            core.repositories.readerRepository,
            host.clipboard,
            host.shareService,
            host.uriHandler,
        ) {
            DomainArticleDependenciesV2(
                readerRepository = core.repositories.readerRepository,
                setArticleBookmarked = { articleId, bookmarked ->
                    SetArticleBookmarkUseCase(
                        core.repositories.readerRepository,
                        core.repositories.bookmarkRepository,
                    )(articleId, bookmarked)
                },
                // No `runCatching` here: the adapter folds the throw into a reported failure,
                // and swallowing it here would make a browser that never opened look opened.
                onOpenOriginal = { link -> host.uriHandler.openUri(link) },
                onShare = { title, link -> host.shareService.shareLink(title, link) },
                onCopy = host.clipboard::copyText,
            )
        }

    val readerDependencies = remember(
            core.repositories.readerRepository,
            host.clipboard,
            host.shareService,
        ) {
            DomainReaderDependenciesV2(
                readerRepository = core.repositories.readerRepository,
                scheduler = core.repositories.readerScheduler,
                onShare = { title, link -> host.shareService.shareLink(title, link) },
                onCopy = host.clipboard::copyText,
            )
        }

    val searchDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            core.repositories.settingsRepository,
            core.repositories.globalSearchRepository,
            core.blockFilter,
        ) {
            DomainSearchDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                history = SearchHistoryStoreV2(core.repositories.settingsRepository),
                globalSearch = core.repositories.globalSearchRepository,
                blockFilter = core.blockFilter,
            )
        }

    val profileDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            core.repositories.contentBlockRepository,
            core.repositories.settingsRepository,
            core.repositories.accountRepository,
            host.attachmentPicker,
            host.clipboard,
        ) {
            DomainProfileDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                settingsRepository = core.repositories.settingsRepository,
                contentBlockRepository = core.repositories.contentBlockRepository,
                accountRepository = core.repositories.accountRepository,
                attachmentPicker = host.attachmentPicker,
                onCopy = host.clipboard::copyText,
            )
        }

    val accountDependencies = remember(
            core.repositories.accountRepository,
            core.repositories.loginRepository,
            core.repositories.sourceRepository,
        ) {
            DomainAccountDependenciesV2(
                accountRepository = core.repositories.accountRepository,
                loginRepository = core.repositories.loginRepository,
                sourceRepository = core.repositories.sourceRepository,
            )
        }

    val authOnboardingDependencies = remember(
            core.repositories.settingsRepository,
            core.repositories.sourceRepository,
            core.repositories.accountRepository,
        ) {
            DomainAuthOnboardingDependenciesV2(
                settingsRepository = core.repositories.settingsRepository,
                sourceRepository = core.repositories.sourceRepository,
                accountRepository = core.repositories.accountRepository,
            )
        }

    val invitesDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            host.clipboard,
        ) {
            DomainInvitesDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                onCopy = host.clipboard::copyText,
            )
        }

    val miniAppDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
        ) {
            DomainMiniAppDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                // 打开某个应用的路由由 shell 注入（它才知道导航栈），这里只负责读取。
                onOpenInBrowser = { url -> runCatching { host.uriHandler.openUri(url) } },
            )
        }

    val storeDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
        ) {
            DomainStoreDependenciesV2(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                onOpenInBrowser = { url -> runCatching { host.uriHandler.openUri(url) } },
            )
        }

    val chatPortsFor: (String) -> ChatPortsV2 = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            core.repositories.accountRepository,
            host.clipboard,
            host.attachmentPicker,
        ) {
            { sourceId ->
                val dependencies = DomainChatDependenciesV2(
                    sourceId = sourceId,
                    sourceRepository = core.repositories.sourceRepository,
                    registry = core.repositories.connectorRegistry,
                    accountRepository = core.repositories.accountRepository,
                    attachmentPicker = host.attachmentPicker,
                    onCopyText = host.clipboard::copyText,
                )
                ChatPortsV2(list = dependencies, conversation = dependencies)
            }
        }

    return ThreadV2SurfaceDependencies(
        libraryDependencies = libraryDependencies,
        readLaterDependencies = readLaterDependencies,
        historyDependencies = historyDependencies,
        inboxDependencies = inboxDependencies,
        feedDependencies = feedDependencies,
        socialDependencies = socialDependencies,
        threadDependencies = threadDependencies,
        channelDependencies = channelDependencies,
        topicHubDependencies = topicHubDependencies,
        composeDependencies = composeDependencies,
        articleDependencies = articleDependencies,
        readerDependencies = readerDependencies,
        searchDependencies = searchDependencies,
        profileDependencies = profileDependencies,
        accountDependencies = accountDependencies,
        authOnboardingDependencies = authOnboardingDependencies,
        invitesDependencies = invitesDependencies,
        miniAppDependencies = miniAppDependencies,
        storeDependencies = storeDependencies,
        chatPortsFor = chatPortsFor,
    )
}

@Composable
internal fun rememberThreadV2SettingsPorts(
    host: ThreadV2HostPorts,
    core: ThreadV2CoreDependencies,
): SettingsDependenciesV2 {
    val settingsDependencies = remember(
            core.repositories.appearanceRepository,
            core.repositories.sourceRepository,
            core.repositories.settingsRepository,
            core.repositories.syncRepository,
            core.repositories.historyRepository,
            core.drafts,
            host.clipboard,
            core.repositories.contentBlockRepository,
            core.repositories.contentBlockPreferencesRepository,
        ) {
            DomainSettingsDependenciesV2(
                appearanceRepository = core.repositories.appearanceRepository,
                sourceRepository = core.repositories.sourceRepository,
                networkSettings = DomainNetworkSettingsV2(
                    settingsRepository = core.repositories.settingsRepository,
                    engineHealth = core.repositories.networkPolicy?.dohHealth(),
                ),
                // 图片来源: the real CdnManager (API mirror list + consent gate) and the
                // persistent consent keys; the port applies a save to the live image loader.
                cdnSettings = core.repositories.cdnManager?.let { manager ->
                    DomainCdnSettingsV2(
                        settingsRepository = core.repositories.settingsRepository,
                        cdnManager = manager,
                        policyProvider = core.repositories.cdnPolicy,
                    )
                },
                // 网络诊断: the same request log, DoH cache and source health the app uses.
                networkDiagnostics = DomainNetworkDiagnosticsV2(
                    policyStore = core.repositories.networkPolicy,
                    operationsRepository = core.repositories.operationsRepository,
                    productActionExecutor = core.repositories.productActionExecutor,
                ),
                // Settings -> 备份与恢复 / 存储: the same core.repositories the rest of the app
                // writes through, so an import/restore is immediately visible everywhere.
                syncRepository = core.repositories.syncRepository,
                historyRepository = core.repositories.historyRepository,
                draftRepository = core.drafts,
                onCopyText = host.clipboard::copyText,
                contentBlockRepository = core.repositories.contentBlockRepository,
                contentBlockPreferencesRepository = core.repositories.contentBlockPreferencesRepository,
                settingsRepository = core.repositories.settingsRepository,
                // 第三方服务: the same repository the transport gate consults, so revoking
                // here stops the request instead of only repainting a row.
                consentRepository = core.repositories.consentRepository,
            )
        }

    return settingsDependencies
}

@Composable
internal fun rememberThreadV2SettingsDependencies(
    host: ThreadV2HostPorts,
    core: ThreadV2CoreDependencies,
    settingsDependencies: SettingsDependenciesV2,
): ThreadV2SettingsDependencies {
    val updateDependencies = remember(core.repositories.updateRepository) {
            core.repositories.updateRepository?.let { repository ->
                ai.saniou.thread.v2.update.DomainUpdateDependenciesV2(
                    repository = repository,
                    // 复制下载链接 writes through the real clipboard; a refusing clipboard
                    // reaches the sheet as a failure instead of a fabricated 已复制.
                    onCopy = host.clipboard::copyText,
                )
            }
        }

    val settingsStore = remember(settingsDependencies, host.scope) {
            SettingsStoreV2(dependencies = settingsDependencies, scope = host.scope)
        }

    LaunchedEffect(settingsStore) { settingsStore.start() }

    DisposableEffect(settingsStore) {
            onDispose { settingsStore.stop() }
        }

    return ThreadV2SettingsDependencies(
        updateDependencies = updateDependencies,
        settingsStore = settingsStore,
    )
}
