package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.ChatBookmarkIdStore
import ai.saniou.thread.data.cache.SourceCache
import ai.saniou.thread.data.cache.SqliteChatBookmarkIdStore
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseChatAiApi
import ai.saniou.thread.data.source.runtime.RuntimeSourceFactory
import ai.saniou.thread.data.source.runtime.RuntimeSourceRegistration
import ai.saniou.thread.data.source.store.StoreConnectorImpl
import ai.saniou.thread.data.source.store.StoreEndpoints
import ai.saniou.thread.data.source.store.createStoreApi
import ai.saniou.thread.data.source.store.isLinuxDoForumBase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.network.ChallengeHandler
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.CloudflareProtectionPlugin
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.cookie.CookieStore
import ai.saniou.thread.network.installCookieAuth
import ai.saniou.thread.network.installDynamicHeader

class DiscourseSourceFactory(
    private val cache: SourceCache,
    private val database: Database,
    private val settingsRepository: SettingsRepository,
    private val accountRepository: AccountRepository,
    private val cookieStore: CookieStore,
    private val challengeHandler: ChallengeHandler?,
    private val networkPolicy: NetworkPolicyProvider? = null,
) : RuntimeSourceFactory {
    override val type: SourceType = SourceType.DISCOURSE

    override fun create(descriptor: SourceDescriptor): RuntimeSourceRegistration {
        require(descriptor.type == type)
        val connection = DiscourseConnectionConfig(
            sourceId = descriptor.id,
            displayName = descriptor.displayName,
            baseUrl = descriptor.baseUrl.orEmpty().ensureTrailingSlash(),
            developmentApiKey = descriptor.options[OPTION_DEVELOPMENT_API_KEY]?.takeIf(String::isNotBlank),
            sourceType = descriptor.type,
        )
        val credentials = DiscourseCredentialProvider(
            sourceId = descriptor.id,
            developmentApiKey = connection.developmentApiKey,
            accountRepository = accountRepository,
        )
        val ktorfit = SaniouKtorfit(
            baseUrl = connection.baseUrl,
            networkPolicy = networkPolicy,
            sourceId = connection.sourceId,
        ) {
            installCookieAuth { cookieStore.getCookie(connection.sourceId) }
            installDynamicHeader("User-Api-Key") { credentials.apiKey }
            challengeHandler?.let { handler ->
                install(CloudflareProtectionPlugin) {
                    this.challengeHandler = handler
                    sourceId = connection.sourceId
                }
            }
        }
        val api = ktorfit.createDiscourseApi()
        val chatAi = ktorfit.createDiscourseChatAiApi()
        val connectorContext = DiscourseConnectorContext(
            api = api,
            sourceId = connection.sourceId,
            sourceName = connection.displayName,
            baseUrl = connection.baseUrl.trimEnd('/'),
            chatAi = chatAi,
            httpClient = ktorfit.httpClient,
            categoryNames = {
                cache.getChannels(connection.sourceId).associate { it.id to it.name }
            },
        )
        val streamingUploader = DiscourseStreamingUploader(
            client = ktorfit.httpClient,
            baseUrl = connection.baseUrl,
        )
        val feed = DiscourseFeedConnector(connectorContext)
        // One MessageBus client per source: `presence/update` and the poll must share the id,
        // otherwise the reader appears twice in the typing roster.
        val live = DiscourseTopicLiveConnector(connectorContext)
        // 商城是 linux.do 自己的站点：只有这一个 host 才建独立客户端与连接器。
        // 它不带论坛 cookie / CSRF（商城有自己的 Bearer 会话，而这里只声明匿名可读部分）。
        val storeClient = if (isLinuxDoForumBase(connection.baseUrl)) {
            SaniouKtorfit(
                baseUrl = StoreEndpoints.API_BASE,
                networkPolicy = networkPolicy,
                sourceId = connection.sourceId,
            )
        } else {
            null
        }
        val store = storeClient?.let { client ->
            StoreConnectorImpl(
                api = client.createStoreApi(),
                sourceId = connection.sourceId,
                sourceType = descriptor.type,
            )
        }
        val source = DiscourseSource(
            api = api,
            cache = cache,
            db = database,
            settingsRepository = settingsRepository,
            feedConnector = feed,
            connection = connection,
        )
        return RuntimeSourceRegistration(
            source = source,
            search = source,
            userContent = source,
            posting = DiscoursePostingConnector(
                source = source,
                api = api,
                streamingUploader = streamingUploader,
            ),
            login = DiscourseLoginConnector(
                source = source,
                credentialProvider = credentials,
                api = api,
                baseUrl = connection.baseUrl.trimEnd('/'),
            ),
            feed = feed,
            topicStream = DiscourseTopicStreamConnector(connectorContext),
            pollVoting = DiscoursePollVotingConnector(connectorContext),
            postReactions = DiscoursePostReactionConnector(connectorContext),
            solved = DiscourseSolvedConnector(connectorContext),
            topicTracking = DiscourseTopicTrackingConnector(connectorContext),
            notifications = DiscourseNotificationConnector(connectorContext),
            channelNotifyLevel = DiscourseCategoryNotifyConnector(connectorContext),
            bookmarks = DiscourseBookmarkConnector(connectorContext),
            userProfile = DiscourseUserProfileConnector(
                context = connectorContext,
                family = PagingFamily.of(connection.sourceId, connection.sourceType),
            ),
            userRelation = DiscourseUserRelationConnector(connectorContext),
            invites = DiscourseInviteConnector(connectorContext),
            drafts = DiscourseDraftConnector(connectorContext),
            postActions = DiscoursePostActionConnector(connectorContext),
            postVoting = DiscoursePostVotingConnector(connectorContext),
            topicVote = DiscourseTopicVoteConnector(connectorContext),
            uploads = DiscourseUploadConnector(connectorContext),
            chat = DiscourseChatConnector(
                context = connectorContext,
                streamingUploader = streamingUploader,
                chatBookmarkIdStore = SqliteChatBookmarkIdStore(database),
            ),
            privateMessages = DiscoursePrivateMessageConnector(connectorContext),
            boosts = DiscourseBoostConnector(
                context = connectorContext,
                family = PagingFamily.of(connection.sourceId, connection.sourceType),
            ),
            assign = DiscourseAssignConnector(connectorContext),
            policy = DiscoursePolicyConnector(connectorContext),
            nestedThread = DiscourseNestedThreadConnector(connectorContext, descriptor.type),
            topicSearch = DiscourseTopicSearchConnector(connectorContext, descriptor.type),
            postRevisions = DiscoursePostRevisionConnector(connectorContext),
            topicSummary = DiscourseTopicSummaryConnector(
                context = connectorContext,
                live = live,
            ),
            topicLive = live,
            store = store,
            // 标签通知级别与当前账号是否员工，供标签页与悄悄话开关使用。
            tag = DiscourseTagConnector(connectorContext),
            miniApps = DiscourseMiniAppConnector(
                context = connectorContext,
                sourceType = descriptor.type,
                // Signed in ⇒ the app's production channel; signed out ⇒ public. The
                // connector owns the choice so a page never guesses the login state.
                isAuthenticated = { !credentials.apiKey.isNullOrBlank() },
            ),
            dispose = {
                credentials.close()
                ktorfit.httpClient.close()
                storeClient?.httpClient?.close()
            },
        )
    }

    companion object {
        const val OPTION_DEVELOPMENT_API_KEY = "developmentApiKey"
    }
}

private fun String.ensureTrailingSlash(): String = trim().trimEnd('/') + "/"
