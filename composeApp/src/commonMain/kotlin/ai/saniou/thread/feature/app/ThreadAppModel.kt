package ai.saniou.thread.feature.app

import ai.saniou.coreui.components.theme.ThreadSource as DesignThreadSource
import ai.saniou.thread.data.network.SettingsNetworkPolicyStore
import ai.saniou.thread.data.source.tieba.TiebaInboxSync
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ChannelRepository
import ai.saniou.thread.domain.repository.ChannelUnreadRepository
import ai.saniou.thread.domain.repository.ContentBlockPreferencesRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.NoChannelUnreadRepository
import ai.saniou.thread.domain.repository.NotificationPreferencesRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.ReactionRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.domain.repository.ReferenceRepository
import ai.saniou.thread.domain.repository.SearchHistoryRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.repository.UpdateRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.usecase.notice.GetNoticeUseCase
import ai.saniou.thread.domain.usecase.notice.MarkNoticeAsReadUseCase
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import org.kodein.di.DI
import org.kodein.di.direct
import org.kodein.di.instance


/**
 * The app-level presentation model and the DI resolution behind it.
 *
 * [ThreadSource] is the one shape the shell chrome, the thread page and the
 * command palette agree on; [ThreadRepositories] is the single place the
 * composition root pulls repositories out of the graph, including the optional
 * bindings that a test/preview graph may not have.
 */

/**
 * One source as the app needs it: presentation identity plus the capabilities
 * used to build a thread dialect before the first repository read.
 */
@Immutable
data class ThreadSource(
    val id: String,
    val name: String,
    val accent: DesignThreadSource,
    val unread: Int = 0,
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
)

internal fun Source.toThreadSource(unread: Int = 0): ThreadSource = ThreadSource(
    id = id,
    name = name,
    accent = SourceIdentityTable.accentFor(id),
    unread = unread,
    capabilities = capabilities,
)

internal class ThreadRepositories(
    val sourceRepository: SourceRepository,
    val accountRepository: AccountRepository,
    val loginRepository: LoginRepository,
    val appearanceRepository: AppearanceRepository,
    /** Per-category notification switches; null only in a graph without the binding. */
    val notificationPreferencesRepository: NotificationPreferencesRepository?,
    val inboxRepository: InboxRepository,
    val historyRepository: HistoryRepository,
    val channelRepository: ChannelRepository,
    /**
     * Real per-channel unread totals from the local topic cache; the only source of the
     * rail's 版块 badge. A graph that cannot count them binds [NoChannelUnreadRepository],
     * which reports nothing rather than inventing a count.
     */
    val channelUnreadRepository: ChannelUnreadRepository,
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
    /** 本机搜索词历史；搜索空态的 热门搜索 只读它。 */
    val searchHistoryRepository: SearchHistoryRepository,
    /**
     * 第三方服务 consent; the very object [ConsentTransportGate] consults.
     *
     * Required, not optional: the transport gate is installed in every graph, so a graph
     * without a repository is a wiring bug rather than a feature switch.
     */
    val consentRepository: ai.saniou.thread.domain.repository.ConsentRepository,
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
    /** NMB's `GET /Home/Forum/ref`; null on graphs without the binding. */
    val referenceRepository: ReferenceRepository?,
    /** NMB HTTP API, used by the account sheet's site-cookie import; optional. */
    val nmbXdApi: ai.saniou.thread.data.source.nmb.remote.NmbXdApi?,
)

internal fun resolveThreadRepositories(di: DI): ThreadRepositories = ThreadRepositories(
    sourceRepository = di.direct.instance(),
    accountRepository = di.direct.instance(),
    loginRepository = di.direct.instance(),
    appearanceRepository = di.direct.instance(),
    notificationPreferencesRepository = runCatching {
        di.direct.instance<NotificationPreferencesRepository>()
    }.getOrNull(),
    inboxRepository = di.direct.instance(),
    historyRepository = di.direct.instance(),
    channelRepository = di.direct.instance(),
    channelUnreadRepository = runCatching { di.direct.instance<ChannelUnreadRepository>() }
        .getOrDefault(NoChannelUnreadRepository),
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
    searchHistoryRepository = di.direct.instance(),
    consentRepository = di.direct.instance(),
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
    referenceRepository = runCatching { di.direct.instance<ReferenceRepository>() }.getOrNull(),
    nmbXdApi = runCatching {
        di.direct.instance<ai.saniou.thread.data.source.nmb.remote.NmbXdApi>()
    }.getOrNull(),
)

@Composable
internal fun rememberThreadSources(
    sourceRepository: SourceRepository,
    inboxRepository: InboxRepository,
): List<ThreadSource> {
    val state = produceState(
        initialValue = emptyList<ThreadSource>(),
        sourceRepository,
        inboxRepository,
    ) {
        combine(
            sourceRepository.observeAvailableSources(),
            inboxRepository.observeSummary(),
        ) { sources, summary ->
            val unread = summary.sourceCounts.associate { count -> count.sourceId to count.unread }
            sources.map { source -> source.toThreadSource(unread[source.id] ?: 0) }
        }.catch { /* keep the last catalog on a transient repository error */ }
            .collect { value = it }
    }
    return state.value
}
