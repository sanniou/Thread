package ai.saniou.thread.data.repository

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.source.nmb.remote.NmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.CdnPath
import ai.saniou.thread.data.source.nmb.remote.dto.CookieListResponse
import ai.saniou.thread.data.source.nmb.remote.dto.Feed
import ai.saniou.thread.data.source.nmb.remote.dto.ForumCategory
import ai.saniou.thread.data.source.nmb.remote.dto.ForumThread
import ai.saniou.thread.data.source.nmb.remote.dto.LastPost
import ai.saniou.thread.data.source.nmb.remote.dto.LoginRequest
import ai.saniou.thread.data.source.nmb.remote.dto.LoginResponse
import ai.saniou.thread.data.source.nmb.remote.dto.NmbNotice
import ai.saniou.thread.data.source.nmb.remote.dto.NmbReference
import ai.saniou.thread.data.source.nmb.remote.dto.Thread
import ai.saniou.thread.data.source.nmb.remote.dto.TimeLine
import ai.saniou.thread.data.source.nmb.remote.dto.UserSessionResponse
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.ReactionConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.SourceCatalog
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.network.SaniouResult
import androidx.paging.PagingData
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.http.content.PartData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Proxy
import kotlin.time.Instant

internal class TestDb : AutoCloseable {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    val database: Database

    init {
        Database.Schema.synchronous().create(driver)
        database = createDatabase(driver)
    }

    /** Raw statement for test-only mutations the production queries do not expose. */
    fun execute(sql: String) {
        driver.execute(identifier = null, sql = sql, parameters = 0)
    }

    override fun close() = driver.close()
}

internal class TestSourceCatalog(
    descriptors: List<SourceDescriptor> = emptyList(),
    sources: List<Source> = emptyList(),
) : SourceCatalog {
    private val mutableDescriptors = MutableStateFlow(descriptors)
    private val sourceMap = sources.associateBy(Source::id)
    override val descriptors: StateFlow<List<SourceDescriptor>> = mutableDescriptors
    override val availableSources: StateFlow<List<Source>> = MutableStateFlow(sources)

    override fun supports(type: ai.saniou.thread.domain.model.source.SourceType): Boolean = true
    override suspend fun upsert(descriptor: SourceDescriptor) {
        mutableDescriptors.value = mutableDescriptors.value.filterNot { it.id == descriptor.id } + descriptor
    }

    override suspend fun setEnabled(sourceId: String, enabled: Boolean) {
        mutableDescriptors.value = mutableDescriptors.value.map {
            if (it.id == sourceId) it.copy(enabled = enabled) else it
        }
    }

    override suspend fun remove(sourceId: String) {
        mutableDescriptors.value = mutableDescriptors.value.filterNot { it.id == sourceId }
    }

    override fun source(sourceId: String): Source? = sourceMap[sourceId]
    override fun search(sourceId: String): ForumSearchConnector? = null
    override fun userContent(sourceId: String): UserContentConnector? = null
    override fun posting(sourceId: String): PostingConnector? = null
    override fun login(sourceId: String): LoginConnector? = null
    override fun subComments(sourceId: String): SubCommentConnector? = null
    override fun reactions(sourceId: String): ReactionConnector? = null
    override fun userRelation(sourceId: String): UserRelationConnector? = null
    override fun forumDetail(sourceId: String): ForumDetailConnector? = null
    override fun topicHub(sourceId: String): TopicHubConnector? = null
    override fun report(sourceId: String): ReportConnector? = null
}

internal class TestSource(
    override val id: String,
    override val name: String = id,
    capabilitiesValue: SourceCapabilities = SourceCapabilities(),
    private val topicDetail: (String) -> Result<Topic> = {
        Result.failure(UnsupportedOperationException("no topic fixture"))
    },
    private val feedPage: (String?) -> Result<PagedResult<Topic>> = {
        Result.failure(UnsupportedOperationException("no feed fixture"))
    },
    private val channels: List<Channel> = emptyList(),
    private val channelById: (String) -> Channel? = { null },
    private val fetchChannels: () -> Result<Unit> = { Result.success(Unit) },
    private val feedFlow: (FeedType) -> Flow<PagingData<Topic>> = { emptyFlow() },
    private val topicCommentsPage: (String?) -> Result<PagedResult<Comment>> = {
        Result.failure(UnsupportedOperationException("no comment fixture"))
    },
    private val pagingProfileValue: (String) -> PagingProfile? = { null },
    private val tokenCommentsPage: (PageRequest) -> Result<Page<Comment>> = {
        Result.failure(UnsupportedOperationException("no token comment fixture"))
    },
    private val tokenFeedPage: (FeedRequest) -> Result<Page<Topic>> = {
        Result.failure(UnsupportedOperationException("no token feed fixture"))
    },
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = capabilitiesValue
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")
    var topicDetailCalls = 0
    var fetchChannelsCalls = 0
    var feedFlowCalls = 0
    var topicCommentsCalls = 0
    val tokenCommentRequests = mutableListOf<PageRequest>()

    override fun observeChannels(): Flow<List<Channel>> = flowOf(channels)
    override suspend fun fetchChannels(): Result<Unit> {
        fetchChannelsCalls += 1
        return fetchChannels.invoke()
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> {
        topicDetailCalls += 1
        return topicDetail(threadId)
    }

    override suspend fun getFeedPageByCursor(cursor: String?): Result<PagedResult<Topic>> = feedPage(cursor)
    override fun pagingProfile(surface: String): PagingProfile? = pagingProfileValue(surface)

    /** Every token feed read, so a test can assert what the repository forwarded. */
    val tokenFeedRequests = mutableListOf<FeedRequest>()
    val tokenFeedPageRequests = mutableListOf<PageRequest>()

    override suspend fun getFeedPage(
        request: PageRequest,
        feedRequest: FeedRequest,
    ): Result<Page<Topic>> {
        tokenFeedRequests += feedRequest
        tokenFeedPageRequests += request
        return tokenFeedPage(feedRequest)
    }

    override suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> {
        tokenCommentRequests += request
        return tokenCommentsPage(request)
    }

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(channelById(channelId))
    override fun topicUrl(topicId: String): String = "https://forum.test/t/$topicId"

    override fun getFeedFlow(feedType: FeedType): Flow<PagingData<Topic>> {
        feedFlowCalls += 1
        return feedFlow(feedType)
    }
}

internal class NoopAccountRepository : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

/**
 * Minimal in-memory NMB API double for repositories that only need a couple of endpoints.
 * Unimplemented endpoints fail loudly so a test never silently reaches the network.
 */
internal class FakeNmbXdApi(
    var onAddFeed: (String, Long) -> String = { uuid, tid -> "订阅大成功→_→" },
    var onDelFeed: (String, Long) -> String = { _, _ -> "取消订阅成功!" },
    var onNotice: () -> SaniouResult<NmbNotice> = {
        SaniouResult.Success(NmbNotice(content = "公告内容", date = 1L, enable = true))
    },
    var onRefHtml: (Long) -> String = { error("FakeNmbXdApi.refHtml is not configured") },
    var onPostThread: (List<PartData>) -> String = { _ ->
        error("FakeNmbXdApi.postThread is not configured")
    },
    var onPostReply: (List<PartData>) -> String = { _ ->
        error("FakeNmbXdApi.postReply is not configured")
    },
    var onLastPost: () -> SaniouResult<LastPost> = {
        throw IllegalStateException("FakeNmbXdApi.getLastPost is not configured")
    },
    var onFeed: (String, Long) -> SaniouResult<List<Feed>> = { _, _ -> SaniouResult.Success(emptyList()) },
) : NmbXdApi {
    val feedCalls = mutableListOf<Pair<String, Long>>()
    val addFeedCalls = mutableListOf<Pair<String, Long>>()
    val delFeedCalls = mutableListOf<Pair<String, Long>>()
    val refHtmlCalls = mutableListOf<Long>()
    val refHtmlUrls = mutableListOf<String>()
    val postThreadCalls = mutableListOf<List<PartData>>()
    val postReplyCalls = mutableListOf<List<PartData>>()
    var lastPostCalls = 0
    var noticeCalls = 0

    override suspend fun addFeed(uuid: String, tid: Long): String {
        addFeedCalls += uuid to tid
        return onAddFeed(uuid, tid)
    }

    override suspend fun delFeed(uuid: String, tid: Long): String {
        delFeedCalls += uuid to tid
        return onDelFeed(uuid, tid)
    }

    override suspend fun notice(): SaniouResult<NmbNotice> {
        noticeCalls += 1
        return onNotice()
    }

    override suspend fun getCdnPath(): SaniouResult<List<CdnPath>> = unsupported()
    override suspend fun backupUrl(): String = unsupported()
    override suspend fun getForumList(): SaniouResult<List<ForumCategory>> = unsupported()
    override suspend fun getTimelineList(): SaniouResult<List<TimeLine>> = unsupported()
    override suspend fun showf(id: Long, page: Long): SaniouResult<List<ForumThread>> = unsupported()
    override suspend fun timeline(id: Long, page: Long): SaniouResult<List<ForumThread>> = unsupported()
    override suspend fun thread(id: Long, page: Long): SaniouResult<Thread> = unsupported()
    override suspend fun po(id: Long, page: Long): SaniouResult<Thread> = unsupported()
    override suspend fun getTrendThread(id: Long, page: Long): SaniouResult<Thread> = unsupported()
    override suspend fun ref(id: Long): SaniouResult<NmbReference> = unsupported()
    override suspend fun refHtml(url: String, id: Long): String {
        refHtmlCalls += id
        refHtmlUrls += url
        return onRefHtml(id)
    }
    override suspend fun postThread(body: MultiPartFormDataContent): String {
        postThreadCalls += body.recordedParts()
        return onPostThread(body.recordedParts())
    }

    override suspend fun postReply(body: MultiPartFormDataContent): String {
        postReplyCalls += body.recordedParts()
        return onPostReply(body.recordedParts())
    }
    override suspend fun feed(uuid: String, page: Long): SaniouResult<List<Feed>> {
        feedCalls += uuid to page
        return onFeed(uuid, page)
    }
    override suspend fun getLastPost(): SaniouResult<LastPost> {
        lastPostCalls += 1
        return onLastPost()
    }
    override suspend fun greetImage(): String = unsupported()
    override suspend fun getVerifyImage(): String = unsupported()
    override suspend fun login(request: LoginRequest): LoginResponse = unsupported()
    override suspend fun getCookiesList(): CookieListResponse = unsupported()
    override suspend fun getSessionProbe(
        cookie: String,
        requestedWith: String,
        accept: String,
    ): SaniouResult<UserSessionResponse> = unsupported()
    override suspend fun applyNewCookie(): String = unsupported()
    override suspend fun register(
        email: String,
        password: String,
        passwordConfirm: String,
        verify: String,
    ): String = unsupported()
    override suspend fun resetPassword(email: String, verify: String): String = unsupported()

    private fun <T> unsupported(): T = error("FakeNmbXdApi does not implement this endpoint")
}

/**
 * The parts of a built multipart body.
 *
 * `MultiPartFormDataContent.parts` carries Ktor's `@InternalAPI` marker because it is not meant for
 * production code; a test double only needs to record what the connector built, so the opt-in is
 * confined to this one helper instead of leaking into every override.
 */
@OptIn(io.ktor.utils.io.InternalAPI::class)
internal fun MultiPartFormDataContent.recordedParts(): List<PartData> = parts

internal inline fun <reified T> unimplementedProxy(): T {
    val type = T::class.java
    return type.cast(
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            error("Unexpected call to ${type.simpleName}.${method.name}")
        },
    )
}

internal fun testInstant(millis: Long): Instant = Instant.fromEpochMilliseconds(millis)

internal class ImmediateRefreshCoordinator : RefreshCoordinator {
    override val states: StateFlow<Map<String, RefreshTaskState>> = MutableStateFlow(emptyMap())

    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> = operation()

    override fun clear(key: String) = Unit
}
