package ai.saniou.thread.feature.app

import ai.saniou.thread.domain.usecase.reader.SetArticleBookmarkUseCase
import ai.saniou.thread.feature.chat.ChatPorts
import ai.saniou.thread.feature.settings.SettingsDependencies
import ai.saniou.thread.feature.settings.SettingsStore
import ai.saniou.thread.feature.wiring.DomainAccountDependencies
import ai.saniou.thread.feature.wiring.DomainArticleDependencies
import ai.saniou.thread.feature.wiring.DomainAuthOnboardingDependencies
import ai.saniou.thread.feature.wiring.DomainCdnSettings
import ai.saniou.thread.feature.wiring.DomainChannelDependencies
import ai.saniou.thread.feature.wiring.DomainChatDependencies
import ai.saniou.thread.feature.wiring.DomainComposeDependencies
import ai.saniou.thread.feature.wiring.DomainFeedDependencies
import ai.saniou.thread.feature.wiring.DomainHistoryDependencies
import ai.saniou.thread.feature.wiring.DomainInboxDependencies
import ai.saniou.thread.feature.wiring.DomainInvitesDependencies
import ai.saniou.thread.feature.wiring.DomainLibraryDependencies
import ai.saniou.thread.feature.wiring.DomainMiniAppDependencies
import ai.saniou.thread.feature.wiring.DomainNetworkDiagnostics
import ai.saniou.thread.feature.wiring.DomainNetworkSettings
import ai.saniou.thread.feature.wiring.DomainProfileDependencies
import ai.saniou.thread.feature.wiring.DomainReadLaterDependencies
import ai.saniou.thread.feature.wiring.DomainReaderDependencies
import ai.saniou.thread.feature.wiring.DomainSearchDependencies
import ai.saniou.thread.feature.wiring.DomainSettingsDependencies
import ai.saniou.thread.feature.wiring.DomainSocialDependencies
import ai.saniou.thread.feature.wiring.DomainStoreDependencies
import ai.saniou.thread.feature.wiring.DomainThreadDependencies
import ai.saniou.thread.feature.wiring.DomainTopicHubDependencies
import ai.saniou.thread.feature.wiring.ReaderArticleState
import ai.saniou.thread.feature.wiring.SearchHistoryStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.first


/**
 * The surface wiring: one adapter per destination, plus the settings/update stores.
 *
 * Read after [ThreadCoreDependencies]; the `remember` keys are exactly the ones the
 * app body used, so an adapter is still created once per key change and never twice.
 */

@Composable
internal fun rememberThreadSurfaceDependencies(
    host: ThreadHostPorts,
    core: ThreadCoreDependencies,
): ThreadSurfaceDependencies {
    val libraryDependencies = remember(
            core.repositories.bookmarkRepository,
            core.bookmarkQueryRepository,
            core.repositories.readerRepository,
            core.repositories.subscriptionRepository,
            host.clipboard,
            host.uriHandler,
        ) {
            DomainLibraryDependencies(
                bookmarkRepository = core.repositories.bookmarkRepository,
                bookmarkQuery = core.bookmarkQueryRepository,
                articleState = ReaderArticleState(core.repositories.readerRepository),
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
            DomainReadLaterDependencies(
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
            DomainHistoryDependencies(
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
            DomainInboxDependencies(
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
            DomainFeedDependencies(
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
            DomainSocialDependencies(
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
            DomainThreadDependencies(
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
                referenceRepository = core.repositories.referenceRepository,
                subscriptionRepository = core.repositories.subscriptionRepository,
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
            core.repositories.contentBlockRepository,
        ) {
            DomainChannelDependencies(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                settings = core.repositories.settingsRepository,
                onShare = { title, link -> host.shareService.shareLink(title, link) },
                blockFilter = core.blockFilter,
            )
        }

    val topicHubDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.topicHubRepository,
            core.repositories.connectorRegistry,
        ) {
            DomainTopicHubDependencies(
                sourceRepository = core.repositories.sourceRepository,
                topicHubRepository = core.repositories.topicHubRepository,
                registry = core.repositories.connectorRegistry,
            )
        }

    val composeDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.postRepository,
            core.repositories.connectorRegistry,
            core.drafts,
            host.attachmentPicker,
        ) {
            DomainComposeDependencies(
                sourceRepository = core.repositories.sourceRepository,
                postRepository = core.repositories.postRepository,
                draftRepository = core.drafts,
                attachmentPicker = host.attachmentPicker,
                searchConnectorRegistry = core.repositories.connectorRegistry,
                draftConnectorRegistry = core.repositories.connectorRegistry,
            )
        }

    val articleDependencies = remember(
            core.repositories.readerRepository,
            host.clipboard,
            host.shareService,
            host.uriHandler,
        ) {
            DomainArticleDependencies(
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
            DomainReaderDependencies(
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
            DomainSearchDependencies(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                history = SearchHistoryStore(core.repositories.settingsRepository),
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
            DomainProfileDependencies(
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
            core.repositories.nmbXdApi,
        ) {
            DomainAccountDependencies(
                accountRepository = core.repositories.accountRepository,
                loginRepository = core.repositories.loginRepository,
                sourceRepository = core.repositories.sourceRepository,
                nmbXdApi = core.repositories.nmbXdApi,
            )
        }

    val authOnboardingDependencies = remember(
            core.repositories.settingsRepository,
            core.repositories.sourceRepository,
            core.repositories.accountRepository,
        ) {
            DomainAuthOnboardingDependencies(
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
            DomainInvitesDependencies(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                onCopy = host.clipboard::copyText,
            )
        }

    val miniAppDependencies = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
        ) {
            DomainMiniAppDependencies(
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
            DomainStoreDependencies(
                sourceRepository = core.repositories.sourceRepository,
                registry = core.repositories.connectorRegistry,
                onOpenInBrowser = { url -> runCatching { host.uriHandler.openUri(url) } },
            )
        }

    val chatPortsFor: (String) -> ChatPorts = remember(
            core.repositories.sourceRepository,
            core.repositories.connectorRegistry,
            core.repositories.accountRepository,
            host.clipboard,
            host.attachmentPicker,
        ) {
            { sourceId ->
                val dependencies = DomainChatDependencies(
                    sourceId = sourceId,
                    sourceRepository = core.repositories.sourceRepository,
                    registry = core.repositories.connectorRegistry,
                    accountRepository = core.repositories.accountRepository,
                    attachmentPicker = host.attachmentPicker,
                    onCopyText = host.clipboard::copyText,
                )
                ChatPorts(list = dependencies, conversation = dependencies)
            }
        }

    return ThreadSurfaceDependencies(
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
internal fun rememberThreadSettingsPorts(
    host: ThreadHostPorts,
    core: ThreadCoreDependencies,
): SettingsDependencies {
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
            DomainSettingsDependencies(
                appearanceRepository = core.repositories.appearanceRepository,
                sourceRepository = core.repositories.sourceRepository,
                networkSettings = DomainNetworkSettings(
                    settingsRepository = core.repositories.settingsRepository,
                    engineHealth = core.repositories.networkPolicy?.dohHealth(),
                ),
                // 图片来源: the real CdnManager (API mirror list + consent gate) and the
                // persistent consent keys; the port applies a save to the live image loader.
                cdnSettings = core.repositories.cdnManager?.let { manager ->
                    DomainCdnSettings(
                        settingsRepository = core.repositories.settingsRepository,
                        cdnManager = manager,
                        policyProvider = core.repositories.cdnPolicy,
                    )
                },
                // 网络诊断: the same request log, DoH cache and source health the app uses.
                networkDiagnostics = DomainNetworkDiagnostics(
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
internal fun rememberThreadSettingsDependencies(
    host: ThreadHostPorts,
    core: ThreadCoreDependencies,
    settingsDependencies: SettingsDependencies,
): ThreadSettingsDependencies {
    val updateDependencies = remember(core.repositories.updateRepository) {
            core.repositories.updateRepository?.let { repository ->
                ai.saniou.thread.feature.update.DomainUpdateDependencies(
                    repository = repository,
                    // 复制下载链接 writes through the real clipboard; a refusing clipboard
                    // reaches the sheet as a failure instead of a fabricated 已复制.
                    onCopy = host.clipboard::copyText,
                )
            }
        }

    val settingsStore = remember(settingsDependencies, host.scope) {
            SettingsStore(dependencies = settingsDependencies, scope = host.scope)
        }

    LaunchedEffect(settingsStore) { settingsStore.start() }

    DisposableEffect(settingsStore) {
            onDispose { settingsStore.stop() }
        }

    return ThreadSettingsDependencies(
        updateDependencies = updateDependencies,
        settingsStore = settingsStore,
    )
}
