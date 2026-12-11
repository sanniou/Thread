package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.cache.CacheStrategy
import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.mapper.NMB_REPLIES_PER_PAGE
import ai.saniou.thread.data.mapper.nmbThreadPageCount
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.mapper.toMetadata
import ai.saniou.thread.data.model.CommentKey
import ai.saniou.thread.data.model.TopicKey
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.nmb.remote.NmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.*
import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.forum.Image
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.model.forum.*
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.network.SaniouResult
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime


const val NMBSourceId = "nmb"
const val NMBSourceName = "A岛"

/**
 * 服务端在每一页 `Replies` 的首位固定插入一条 Tips 哨兵（`id = 9999999`），
 * 越过末尾的页是“只有哨兵”。它不是真实回复，必须在展示与分页判定前无条件过滤。
 */
internal const val NMB_TIPS_SENTINEL_ID = 9999999L

class NmbSource(
    private val nmbXdApi: NmbXdApi,
    private val db: Database,
    private val settingsRepository: SettingsRepository,
    private val cdnManager: CdnManager,
) : Source, ForumSearchConnector, UserContentConnector {
    override val id: String = NMBSourceId
    override val sourceId: String = id
    override val name: String = NMBSourceName

    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsSearch = true,
        supportsTopicCreation = true,
        supportsReplies = true,
        supportsAttachments = true,
        supportsUserContent = true,
        supportsLogin = true,
        commentPageSize = 19,
        supportsPagination = true,
        hasPoOnly = true,
        // 跳页 is a real page jump (`GET thread?id&page`); a reply has no floor, so this is
        // `hasPageJump`, not `hasJumpPage`.
        hasPageJump = true,
        // A岛 names the author by `user_hash`: `name` is an optional alias whose blank
        // default is 无名氏, and the payload has no avatar field at all.
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        usesPlaceholderSentinels = true,
        // A targeted reply is expressed as `>>No.<id>` in the body (lightdao
        // `thread.dart:782`), so the composer labels the target by that reference and the
        // posting connector writes it as the body prefix.
        quotesByReference = true,
        // The posting form sends the boolean `water` field and the optional `name` field.
        supportsWatermark = true,
        supportsAnonymousAuthor = true,
        // A岛/lightdao 的正文支持 `[a,b]` 骰子语法，由服务端解析；贴吧/ Discourse 不解析。
        supportsDice = true,
        // 正文按 A岛 的方括号语法解析（`[h]…[/h]`、`[a,b]`），不是 Markdown。
        composerMarkup = ComposerMarkup.Bbcode,
        // NMB has no bookmark or vote endpoint at all; saves are local-only, so the
        // reader shows 收藏 only because the composition root wires the local store.
        supportsBookmarks = true,
        // A岛没有搜索接口：参考客户端（lightdao / 官方 App）只有 `showf/timeline/thread/feed`，
        // 唯一像搜索的是 Google CSE 网页搜索，不是 A岛 能力。所以 `remote = false`，
        // `local = true`：命中来自本机缓存（SQLite LIKE），UI 必须标 本地缓存。
        // 排序/过滤/用户/吧/标签都不存在，全部保持 false。
        search = SearchCapabilities(
            remote = false,
            local = true,
            semantic = false,
            sorts = setOf(SearchSort.Relevance),
            defaultSort = SearchSort.Relevance,
            pagedResults = true,
        ),
    )

    override fun topicUrl(topicId: String): String = "https://nmb.ai/thread/$topicId"

    override val trendSource by lazy { NmbTrendSource(this) }

    private val pagingFamily: PagingFamily = PagingFamily.of(id, SourceType.NMB)

    private val searchAdapter: NmbSearchAdapter by lazy { NmbSearchAdapter(db, pagingFamily) }

    override suspend fun getSearchPage(
        query: String,
        typeFilter: SearchTypeFilter?,
        request: PageRequest,
    ): Result<Page<Topic>> = runCatching {
        searchAdapter.searchTopicsPage(query, SearchSpec(typeFilter = typeFilter), request).topics
    }

    /**
     * 本地缓存检索的一页（v2 搜索面板的 本地 模式走这里）。
     *
     * 这是**本机 SQLite LIKE**，不是服务端搜索；返回的 totalItems 是本地命中条数。
     */
    fun searchTopicsLocal(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = runCatching {
        searchAdapter.searchTopicsPage(query, spec, request)
    }

    /** 本地缓存回复命中。 */
    fun searchCommentsLocal(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<Page<Comment>> = runCatching {
        searchAdapter.searchCommentsPage(query, spec, request)
    }

    /**
     * 每个频道最近服务过的页：`fid -> (页码, 该页首页 id)`。
     *
     * `showf` 越过末尾会重复最后一页且没有页码元数据，下一页请求拿到同一页时只能靠
     * 与上一页比对首页 id 才能发现“已经到尽头”。这里只记住最近一次，内存量恒定。
     */
    private val lastChannelPage = mutableMapOf<Long, Pair<Int, String>>()

    override fun pagingProfile(surface: String): PagingProfile = pagingFamily.profile(surface)

    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "A岛匿名版 - 饼干导入",
        description = "请输入您在 A岛匿名版 获取的饼干 (Cookie)，通常是一串随机字符。",
        fields = listOf(
            LoginField(
                key = "cookie",
                label = "饼干 (Cookie)",
                hint = "例如：H4k...z9a",
                isMultiline = true,
                isSecret = true,
            )
        )
    )

    override val isInitialized: Flow<Boolean> =
        settingsRepository.observeValue<Boolean>("nmb_initialized")
            .map { it == true }

    override fun observeChannels(): Flow<List<Channel>> {
        val channelFlow =
            db.channelQueries.getChannelsBySource(id).asFlow().mapToList(Dispatchers.Default)
        val timelinesFlow =
            db.timeLineQueries.getAllTimeLines().asFlow().mapToList(Dispatchers.Default)
        val categoriesFlow = db.channelQueries.getChannelCategoriesBySource(id).asFlow()
            .mapToList(Dispatchers.Default)

        return kotlinx.coroutines.flow.combine(
            channelFlow,
            timelinesFlow,
            categoriesFlow
        ) { channelFromDb, timelines, categoriesList ->
            val categories = categoriesList.associateBy { it.id }
            val channels = channelFromDb.map { channel ->
                channel.toDomain(db.channelQueries).copy(
                    groupName = categories[channel.fGroup]?.name ?: "未知分类"
                )
            }
            buildList {
                addAll(channels)
                addAll(timelines.map { it.toDomain() })
            }
        }
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun fetchChannels(): Result<Unit> {
        // 1. Check cache policy
        val needUpdate = CacheStrategy.shouldFetch(
            db = db,
            keyType = RemoteKeyType.FORUM_CATEGORY.name,
            keyId = RemoteKeyType.FORUM_CATEGORY.name,
            expiration = 1.days
        )

        if (!needUpdate) {
            return Result.success(Unit)
        }

        // 2. Fetch from remote and update database
        val remoteResult = fetchAndStoreRemoteForums()
        if (remoteResult.isFailure) {
            return Result.failure(remoteResult.exceptionOrNull()!!)
        }

        CacheStrategy.updateLastFetchTime(
            db = db,
            keyType = RemoteKeyType.FORUM_CATEGORY.name,
            keyId = RemoteKeyType.FORUM_CATEGORY.name
        )
        return Result.success(Unit)
    }

    private suspend fun fetchAndStoreRemoteForums(): Result<Unit> {
        // Fetch forums
        when (val forumListResponse = nmbXdApi.getForumList()) {
            is SaniouResult.Success -> {
                val forumCategories = forumListResponse.data.map { category ->
                    category.copy(forums = category.forums.filter { it.id > 0 })
                }
                forumCategories.forEach { forumCategory ->
                    db.channelQueries.insertChannelCategory(forumCategory.toTable())
                    forumCategory.forums.forEach { forumDetail ->
                        db.channelQueries.insertChannel(forumDetail.toTable())
                    }
                }
            }

            is SaniouResult.Error -> return Result.failure(forumListResponse.ex)
        }

        // Fetch timelines
        when (val timelineListResponse = nmbXdApi.getTimelineList()) {
            is SaniouResult.Success -> {
                timelineListResponse.data.forEach { timeLine ->
                    db.timeLineQueries.insertTimeLine(timeLine.toTable())
                }
            }

            is SaniouResult.Error -> return Result.failure(timelineListResponse.ex)
        }
        return Result.success(Unit)
    }

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> {
        // NMB 用一基页码：cursor 为 null 表示第 1 页，否则就是 "2"、"3" 这样的页码。
        val page = cursor?.toIntOrNull() ?: 1
        val (fid, timelineId) = parseNmbChannelId(channelId)
            ?: return Result.failure(IllegalArgumentException("Invalid NMB channel ID"))
        val timeline = isTimeline || timelineId

        return try {
            val walk = fetchChannelTopicsWalk(channelId, fid, page, timeline)
            Result.success(
                PagedResult(
                    data = walk.topics,
                    prevCursor = if (page > 1) (page - 1).toString() else null,
                    nextCursor = if (walk.hasMore) (page + 1).toString() else null,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 一页令牌。指纹必须限定到 surface 实例（channel / thread / po），
     * 否则 `channel A` 的令牌会被 `channel B` 当成自己的页码接受。
     */
    private fun pageTokens(
        surface: String,
        request: PageRequest,
        vararg scope: Pair<String, Any?>,
    ): NumberedPageTokens =
        NumberedPageTokens(pagingFamily, surface, pagingQueryFingerprint(request, *scope))

    override suspend fun getChannelTopicsPage(
        channelId: String,
        request: PageRequest,
        isTimeline: Boolean,
    ): Result<Page<Topic>> {
        val (fid, timelineId) = parseNmbChannelId(channelId)
            ?: return Result.failure(IllegalArgumentException("Invalid NMB channel ID"))
        return runCatching {
            // NMB 的 page 是一基；页码基准只在适配器里换算。
            val tokens = pageTokens(PagingSurfaces.CHANNEL, request, "channel" to channelId)
            val page = tokens.nativePageOf(request)
            val walk = fetchChannelTopicsWalk(channelId, fid, page, isTimeline || timelineId)
            // NMB 不给 total：`hasMore` 只由适配器能确认的信号决定（时间线的
            // `max_page` 上限、`showf` 重复页 = 列表尽头）。空页与重复页都不伪造 next。
            tokens.page(walk.topics, page, hasMore = walk.hasMore)
        }
    }

    /**
     * 一次频道列表请求的结果，以及适配器对“后面还有没有”的判断。
     *
     * [hasMore] 为 false 时 [topics] 也可能非空：`showf` 越过末尾会重复最后一页，
     * 那些行属于已经看过的内容，不能当作下一页数据。
     */
    private class ChannelPageWalk(val topics: List<Topic>, val hasMore: Boolean)

    /**
     * 取一页频道列表，并判定是否还有下一页。
     *
     * 实测（`docs/reference/api-probe-nmb-live.md` §2、§3）：
     * - `timeline` 超过服务端声明的 `max_page` 会原样重复最后一页，且响应不带页码元数据，
     *   只能用手头存着的 `TimeLine.maxPage` 钳制；
     * - `showf` 没有上限字段，越过末尾同样重复最后一页，唯一的结尾信号是“这一页不是新数据”。
     *   这里与同一次翻阅的上一页比首页 id：相同就说明服务端在重复最后一页，本页不当作新数据。
     */
    private suspend fun fetchChannelTopicsWalk(
        channelId: String,
        fid: Long,
        page: Int,
        isTimeline: Boolean,
    ): ChannelPageWalk {
        if (isTimeline && page > timelineMaxPage(fid)) {
            return ChannelPageWalk(emptyList(), hasMore = false)
        }
        val topics = fetchChannelTopics(channelId, fid, page, isTimeline)
        if (topics.isEmpty()) return ChannelPageWalk(emptyList(), hasMore = false)
        val repeated = isRepeatOfPreviousPage(fid, page, topics)
        lastChannelPage[fid] = page to topics.first().id
        return if (repeated) ChannelPageWalk(emptyList(), hasMore = false) else ChannelPageWalk(topics, true)
    }

    /**
     * 时间线服务端声明的页数上限；本地还没有这个时间线的行时退化为无上限
     * （宁可多一次请求，也不要凭空截断列表）。
     */
    private fun timelineMaxPage(fid: Long): Long =
        db.timeLineQueries.getTimeLineById(fid).executeAsOneOrNull()?.maxPage ?: Long.MAX_VALUE

    /**
     * 本页是否只是服务端重发了上一页：只比较与上一页首页 id。
     *
     * 只在本地记住“刚刚服务过的页”的首页 id，不为此多发一次请求。
     */
    private fun isRepeatOfPreviousPage(
        fid: Long,
        page: Int,
        topics: List<Topic>,
    ): Boolean {
        val previous = lastChannelPage[fid] ?: return false
        return previous.first == page - 1 && previous.second == topics.first().id
    }

    private suspend fun fetchChannelTopics(
        channelId: String,
        fid: Long,
        page: Int,
        isTimeline: Boolean,
    ): List<Topic> {
        val response = if (isTimeline) {
            nmbXdApi.timeline(fid, page.toLong())
        } else {
            nmbXdApi.showf(fid, page.toLong())
        }
        val channelName = channelNameOf(channelId)
        return when (response) {
            is SaniouResult.Success -> response.data.map {
                // Keep the catalog id the page was read through, so a topic opened from a
                // timeline points back at the timeline and not the same-numbered board.
                it.toDomain(cdnManager.currentCdnUrl.value, channelId, channelName)
            }

            is SaniouResult.Error -> throw response.ex as? Exception
                ?: RuntimeException(response.ex.message, response.ex)
        }
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> {
        return try {
            val tid = threadId.toLongOrNull()
                ?: return Result.failure(IllegalArgumentException("Invalid NMB thread ID"))

            val response = nmbXdApi.thread(tid, page.toLong())
            if (response is SaniouResult.Success) {
                val topic = response.data.toDomain(cdnManager.currentCdnUrl.value)
                Result.success(topic.copy(channelName = channelNameOf(topic.channelId)))
            } else {
                Result.failure((response as SaniouResult.Error).ex)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getTopicMetadata(threadId: String, page: Int): Result<TopicMetadata> {
        return getTopicDetail(threadId, page).map { topic ->
            topic.toMetadata().copy(
                totalPages = nmbThreadPageCount(topic.commentCount)
            )
        }
    }

    /**
     * The board/timeline name for a catalog id, read from the same tables the catalog uses.
     *
     * NMB topic payloads carry `fid` but no name; leaving `channelName` empty made every
     * subscription/search card render a dangling `nmb · `.
     */
    private suspend fun channelNameOf(channelId: String): String {
        val (fid, timeline) = parseNmbChannelId(channelId) ?: return ""
        return if (timeline) {
            db.timeLineQueries.getTimeLineById(fid).executeAsOneOrNull()
                ?.displayName?.takeIf(String::isNotBlank)
                ?: db.timeLineQueries.getTimeLineById(fid).executeAsOneOrNull()?.name.orEmpty()
        } else {
            db.channelQueries.getChannel(id = fid.toString(), sourceId = id)
                .executeAsOneOrNull()?.name.orEmpty()
        }
    }

    override fun getChannel(channelId: String): Flow<Channel?> {
        val (fid, timeline) = parseNmbChannelId(channelId) ?: return flowOf(null)
        if (timeline) {
            return db.timeLineQueries.getTimeLineById(fid)
                .asFlow()
                .mapToOneOrNull(Dispatchers.Default)
                .map { it?.toDomain() }
        }
        return db.channelQueries.getChannel(id = channelId, sourceId = id)
            .asFlow()
            .mapToOneOrNull(Dispatchers.Default)
            .map { it?.toDomain(db.channelQueries) }
    }

    suspend fun updateThreadLastAccessTime(threadId: Long, time: Long) {
        db.topicQueries.updateTopicLastAccessTime(time, id, threadId.toString())
    }

    suspend fun updateThreadLastReadReplyId(threadId: Long, replyId: String) {
        db.topicQueries.updateTopicLastReadCommentId(replyId, id, threadId.toString())
    }

    fun observeIsSubscribed(subscriptionKey: String, threadId: Long): Flow<Boolean> {
        return db.subscriptionQueries.isSubscribed(subscriptionKey, id, threadId.toString())
            .asFlow()
            .mapToOne(Dispatchers.Default)
    }

    @OptIn(ExperimentalTime::class)
    suspend fun addSubscription(subscriptionKey: String, thread: Thread) {
        db.subscriptionQueries.insertSubscription(
            subscriptionKey = subscriptionKey,
            sourceId = id,
            topicId = thread.id.toString(),
            page = 1L,
            subscriptionTime = Clock.System.now().toEpochMilliseconds(),
            isLocal = 1L
        )
    }

    suspend fun deleteSubscription(subscriptionKey: String, threadId: Long) {
        db.subscriptionQueries.deleteSubscription(subscriptionKey, id, threadId.toString())
    }

    suspend fun getSortedAccounts(): List<Account> {
        return db.accountQueries.getSortedAccounts().asFlow().mapToList(Dispatchers.Default).first()
            .toDomain()
    }

    @OptIn(ExperimentalTime::class)
    suspend fun insertAccount(alias: String, cookie: String) {
        val now = Clock.System.now().toEpochMilliseconds()
        val count =
            db.accountQueries.countAccounts().asFlow().mapToList(Dispatchers.Default).first().size
        db.accountQueries.insertAccount(
            id = cookie,
            source_id = "nmb",
            account = cookie,
            uid = null,
            alias = alias,
            avatar = null,
            extra_data = null,
            sort = count.toLong(),
            is_current = 0L,
            createdAt = now,
            lastUsedAt = now
        )
    }

    data class TrendAnchor(
        val page: Int,
        val start: String,
        val end: String,
        val count: Int,
    )

    suspend fun getTrendAnchor(): TrendAnchor? {
        return db.keyValueQueries.getKeyValue("trend_anchor")
            .executeAsOneOrNull()
            ?.content
            ?.split("|")
            ?.let {
                if (it.size >= 3) {
                    val page = it[0].toInt()
                    val start = it[1]
                    val end = it[2]
                    // 兼容旧数据，默认 19 (满页)
                    val count = if (it.size >= 4) it[3].toInt() else 19
                    TrendAnchor(page, start, end, count)
                } else null
            }
    }

    suspend fun setTrendAnchor(page: Int, startNow: String, endNow: String, count: Int) {
        db.keyValueQueries.insertKeyValue("trend_anchor", "$page|$startNow|$endNow|$count")
    }

    /**
     * 获取引用的回复内容
     */
    suspend fun getReference(refId: Long): Reply? {
        return try {
            val response = nmbXdApi.ref(refId)
            if (response is SaniouResult.Success) {
                val reference = response.data
                // 将 NmbReference 转换为 Reply
                Reply(
                    id = reference.id,
                    fid = 0, // 引用 API 不返回 fid
                    replyCount = 0, // 引用 API 不返回回复数量
                    img = reference.img,
                    ext = reference.ext,
                    now = reference.now,
                    userHash = reference.userHash,
                    name = reference.name,
                    title = reference.title,
                    content = reference.content,
                    sage = reference.sage,
                    admin = 0, // 引用 API 不返回 admin
                    hide = reference.hide
                )
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }


    
    override suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> {
        val tid = threadId.toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid NMB thread ID"))
        return runCatching {
            val tokens = pageTokens(
                PagingSurfaces.COMMENTS,
                request,
                "thread" to threadId,
                "po" to isPoOnly,
            )
            val page = tokens.nativePageOf(request)
            val thread = fetchThread(tid, page, isPoOnly)
            // Replies only: the OP comes from the topic header, and page 1 carrying it made
            // the first page 20 rows against the profile's 19.
            val comments = buildComments(
                threadId = threadId,
                thread = thread,
                page = page,
                includeOriginal = false,
            )
            // NMB 没有分页 total，但串本身声明了总回复数（参考客户端 lightdao 用
            // `ceil(replyCount / 19)` 算页数）。`po` 端点由服务端过滤，过滤后的总数
            // 与 `replyCount` 不是同一份事实，所以只在不过滤时声称。`items` 现在只含
            // 回复，与 `replyCount` 是同一份事实；页数也是同一份事实，不是 post id。
            val pageCount = nmbThreadPageCount(thread.replyCount).takeIf { !isPoOnly }
            tokens.page(
                items = comments,
                nativePage = page,
                hasMore = hasNextCommentPage(thread, page, isPoOnly),
                totalItems = thread.replyCount.takeIf { !isPoOnly && it > 0 },
                totalPages = pageCount?.toLong(),
            )
        }
    }

    override suspend fun jump(
        threadId: String,
        request: JumpRequest,
        isPoOnly: Boolean,
    ): Result<Page<Comment>> {
        val tid = threadId.toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid NMB thread ID"))
        return runCatching {
            if (request.target != JumpTarget.PAGE) {
                throw UnsupportedOperationException(
                    "$name 只支持 PAGE 跳转（声明精度：${pagingFamily.jumpCapability(PagingSurfaces.COMMENTS).accuracy}）"
                )
            }
            // 跳页替换当前页，但页码本身是双向的：page>1 必须带 previous，page<最后一页
            // 必须带 next，否则跳转后页脚会误以为已经到底、也不给“上一页”。令牌与普通
            // 页切片使用同一个查询指纹，上一页请求才能被后续加载接受。
            val page = request.value.toInt()
            val thread = fetchThread(tid, page, isPoOnly)
            val comments = buildComments(threadId, thread, page)
            val tokens = pageTokens(
                PagingSurfaces.COMMENTS,
                PageRequest(
                    anchor = PageAnchor.Start,
                    limit = pagingProfile(PagingSurfaces.COMMENTS).pageSize,
                    queryFingerprint = pagingQueryFingerprint(
                        "thread" to threadId,
                        "po" to isPoOnly,
                        "reverse" to false,
                    ),
                ),
                "thread" to threadId,
                "po" to isPoOnly,
            )
            val pageCount = nmbThreadPageCount(thread.replyCount)
                .takeIf { !isPoOnly }
            val result = tokens.page(
                items = comments,
                nativePage = page,
                hasMore = hasNextCommentPage(thread, page, isPoOnly),
                totalItems = thread.replyCount.takeIf { !isPoOnly && it > 0 },
                totalPages = pageCount?.toLong(),
            )
            // A requested page past the end has no "previous page" in the real paging: the
            // jump was exact, but the results are empty and the reader is not at page 998.
            if (pageCount != null && page > pageCount) result.copy(previous = null) else result
        }
    }

    /**
     * 串是否还有下一页：用**同一响应**里的 `ReplyCount` 判断，而不是“这一页的列表非空”。
     *
     * 服务端每一页都带一条 Tips 哨兵（`id = 9999999`），越过末尾的页是“只有哨兵”，
     * 所以原始列表永远不会为空；而短尾页（2 条回复）也非空。只有条数能回答这个问题：
     * `nativePage * 19 < replyCount`。
     *
     * `po` 端点由服务端过滤后返回，`ReplyCount` 仍是整串的条数，与过滤后的列表不是同一份
     * 事实；调用方（`isPoOnly`）因此退回“本页是否还有真实回复”的保守判断——宁可多请求
     * 一次空页，也不丢数据。
     */
    private fun hasNextCommentPage(thread: Thread, page: Int, isPoOnly: Boolean): Boolean =
        if (isPoOnly) {
            thread.replies.any { it.id != NMB_TIPS_SENTINEL_ID }
        } else {
            page * NMB_REPLIES_PER_PAGE < thread.replyCount
        }

    private suspend fun fetchThread(tid: Long, page: Int, isPoOnly: Boolean): Thread {
        val response = if (isPoOnly) {
            nmbXdApi.po(tid, page.toLong())
        } else {
            nmbXdApi.thread(tid, page.toLong())
        }
        return when (response) {
            is SaniouResult.Success -> response.data
            is SaniouResult.Error -> throw response.ex as? Exception
                ?: RuntimeException(response.ex.message, response.ex)
        }
    }

    /**
     * NMB replies on one page.
     *
     * [includeOriginal] keeps the legacy shape (page 1 = OP + replies) for the old pager; the
     * token path passes `false`, because the OP is rendered from the topic header and mixing it
     * in makes page 1 20 rows while every other page is 19.
     *
     * NMB has **no floor**. Its own client labels a reply with its post id (`No.<id>`,
     * lightdao `reply_item.dart:165`, `thread.dart:782`), but that id is an identity, not an
     * ordinal: putting it in [Comment.floor] made the `#N` gutter clip `#699`, made the rail
     * read 69,920,996 as a floor total, and made a quote/page jump arithmetic on a post id.
     * It now travels in [Comment.postLabel]; [Comment.floor] stays 0 ("no ordinal").
     */
    private fun buildComments(
        threadId: String,
        thread: Thread,
        page: Int,
        includeOriginal: Boolean = true,
    ): List<Comment> = buildList {
        if (includeOriginal && page == 1) {
            // 主楼在 NMB 的线程页里是一条回复，保持与 legacy `getTopicComments` 一致的形状。
            add(thread.toDomainComment(sourceId = id, cdnUrl = cdnManager.currentCdnUrl.value))
        }
        addAll(
            thread.replies
                .filter { it.id != NMB_TIPS_SENTINEL_ID }
                .map { reply ->
                    reply.toDomain(
                        topicId = threadId,
                        cdnUrl = cdnManager.currentCdnUrl.value,
                        // The id is the only identity the payload carries, and the reference
                        // prints exactly this number. A page-derived sequence would disagree
                        // with the site the moment a reply is deleted or a `po` page is used.
                        floor = 0L,
                        opUserHash = thread.userHash,
                        postLabel = "No.${reply.id}",
                    )
                },
        )
    }

    suspend fun getTrendThread(page: Int): Result<Thread> {
        return try {
            when (val response = nmbXdApi.getTrendThread(page = page.toLong())) {
                is SaniouResult.Success -> {
                    val thread = response.data
                    // 保存到数据库
                    db.topicQueries.transaction {
                        val topic = thread.toTable(id, page = page.toLong())
                        db.topicQueries.upsertTopic(topic)
                        // 保存 Topic 图片
                        saveNmbImage(
                            db = db,
                            cdnManager = cdnManager,
                            sourceId = id,
                            parentId = thread.id.toString(),
                            parentType = ImageType.Topic,
                            img = thread.img,
                            ext = thread.ext
                        )

                        // 将 Thread (主楼) 作为 Comment 存入
                        db.commentQueries.upsertComment(
                            thread.toCommentEntity(sourceId = id)
                        )
                        // 保存 Comment 图片
                        saveNmbImage(
                            db = db,
                            cdnManager = cdnManager,
                            sourceId = id,
                            parentId = thread.id.toString(),
                            parentType = ImageType.Comment,
                            img = thread.img,
                            ext = thread.ext
                        )

                        thread.replies.forEach { reply ->
                            db.commentQueries.upsertComment(
                                reply.toTableReply(
                                    sourceId = id,
                                    threadId = thread.id,
                                    page = page.toLong()
                                )
                            )
                            // 保存 Comment 图片
                            saveNmbImage(
                                db = db,
                                cdnManager = cdnManager,
                                sourceId = id,
                                parentId = reply.id.toString(),
                                parentType = ImageType.Comment,
                                img = reply.img,
                                ext = reply.ext
                            )
                        }
                    }
                    Result.success(thread)
                }

                is SaniouResult.Error -> Result.failure(response.ex)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 根据日期获取 Trend 回复
     * @param targetDate 目标日期
     * @return 目标日期的第一个回复（通常是当天的 Trend 发布内容）
     */
    suspend fun getTrendReplyByDate(targetDate: kotlinx.datetime.LocalDate): Result<ThreadReply?> {
        val anchor = getTrendAnchor()
        var predictedPage = 0

        // 1. 尝试通过 Anchor 预测页面
        if (anchor != null) {
            try {
                val (cachedPage, cachedStart, cachedEnd, cachedCount) = anchor
                val startDate =
                    ai.saniou.corecommon.utils.DateParser.parseDateFromNowString(cachedStart)
                val endDate =
                    ai.saniou.corecommon.utils.DateParser.parseDateFromNowString(cachedEnd)

                if (startDate != null && endDate != null) {
                    if (targetDate in startDate..endDate) {
                        predictedPage = cachedPage
                    } else if (targetDate > endDate) {
                        // 目标日期 > 缓存结束日期 (需要往后翻)
                        if (cachedCount < 19) {
                            // 若缓存页未满，必定在当前页(可能刚更新)或下一页，优先查当前页
                            predictedPage = cachedPage
                        } else {
                            // 缓存页已满，估算页码偏移
                            val daysDiff = endDate.daysUntil(targetDate)
                            // 粗略估算：假设每天1条，每页19条。
                            val pageOffset = (daysDiff / 19).coerceAtLeast(1)
                            predictedPage = cachedPage + pageOffset
                        }
                    } else { // targetDate < startDate
                        // 往前找
                        val daysDiff = targetDate.daysUntil(startDate)
                        val pageOffset = (daysDiff / 19).coerceAtLeast(1)
                        predictedPage = (cachedPage - pageOffset).coerceAtLeast(1)
                    }
                }
            } catch (e: Exception) {
                // 预测失败，忽略
            }
        }

        // 2. 如果没有预测或预测页面无效，获取最后一页作为起点 (通常查Trend都是查最近的)
        if (predictedPage <= 0) {
            val firstPageThread = getTrendThread(page = 1).getOrElse { return Result.failure(it) }
            val replyCount = firstPageThread.replyCount
            val lastPage = nmbThreadPageCount(replyCount)
            predictedPage = lastPage
        }

        // 3. 搜索循环 (最多尝试 3 次跳页，解决预测偏差)
        var currentPage = predictedPage
        var steps = 0
        val maxSteps = 3

        while (steps < maxSteps) {
            val threadResult = getTrendThread(currentPage)
            val thread = threadResult.getOrElse { return Result.failure(it) }
            val replies = thread.replies

            if (replies.isEmpty()) {
                // 如果当前页为空，停止搜索 (可能是页码超出)
                return Result.success(null)
            }

            // 更新 Anchor
            val firstNow = replies.first().now
            val lastNow = replies.last().now
            setTrendAnchor(currentPage, firstNow, lastNow, replies.size)

            val pageStart =
                ai.saniou.corecommon.utils.DateParser.parseDateFromNowString(firstNow)
            val pageEnd =
                ai.saniou.corecommon.utils.DateParser.parseDateFromNowString(lastNow)

            if (pageStart == null || pageEnd == null) {
                return Result.failure(IllegalStateException("Date parsing failed for page $currentPage"))
            }

            // 检查命中
            if (targetDate in pageStart..pageEnd) {
                val targetReply = replies.find {
                    ai.saniou.corecommon.utils.DateParser.parseDateFromNowString(it.now) == targetDate
                }
                return Result.success(targetReply)
            }

            // 未命中，决定方向
            if (targetDate > pageEnd) {
                // 目标在未来
                if (replies.size < 19) {
                    // 当前页未满且目标更晚 -> 目标尚未生成
                    return Result.success(null)
                }
                currentPage++
            } else {
                // 目标在过去 (targetDate < pageStart)
                if (currentPage <= 1) {
                    return Result.success(null)
                }
                currentPage--
            }
            steps++
        }

        return Result.success(null)
    }

    suspend fun getLocalLatestReply(threadId: Long): Comment? {
        return db.commentQueries.getLastFiveComments(id, threadId.toString())
            .executeAsList()
            .maxByOrNull { it.id.toLong() }
            ?.toDomain(db.imageQueries, db.commentQueries)
    }

    suspend fun getLocalReplyByDate(
        threadId: Long,
        targetDate: kotlinx.datetime.LocalDate,
    ): Comment? {
        val startOfDay =
            targetDate.atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
        val endOfDay = targetDate.plus(1, kotlinx.datetime.DateTimeUnit.DAY)
            .atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()

        return db.commentQueries.getCommentByTopicIdAndDateRange(
            sourceId = id,
            topicId = threadId.toString(),
            start = startOfDay,
            end = endOfDay
        ).executeAsOneOrNull()?.toDomain(db.imageQueries, db.commentQueries)
    }

    override fun searchTopics(query: String): Flow<PagingData<Topic>> {
        return Pager(
            config = threadPagingConfig(),
            pagingSourceFactory = {
                QueryPagingSource(
                    transacter = db.topicQueries,
                    context = Dispatchers.Default,
                    countQuery = db.topicQueries.countSearchTopics(query),
                    queryProvider = { limit, offset ->
                        db.topicQueries.searchTopics(query, limit, offset)
                    }
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { entity ->
                entity.toDomain(db.commentQueries, db.imageQueries).copy(
                    sourceUrl = topicUrl(entity.id),
                )
            }
        }
    }

    override fun searchComments(query: String): Flow<PagingData<Comment>> {
        return Pager(
            config = threadPagingConfig(),
            pagingSourceFactory = {
                QueryPagingSource(
                    transacter = db.commentQueries,
                    context = Dispatchers.Default,
                    countQuery = db.commentQueries.countSearchComments(query),
                    queryProvider = { limit, offset ->
                        db.commentQueries.searchComments(query, limit, offset)
                    }
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain(db.imageQueries, db.commentQueries) }
        }
    }

    /**
     * 本地缓存搜索的接口实现（`ForumSearchConnector.searchLocal`）。
     *
     * 与 [searchTopics] 的 `PagingSource` 不同，这条路径返回带令牌的一页，供 v2 搜索的
     * 本地模式使用；两者读同一组 SQL，所以结果一致，只是翻页契约不同。
     */
    /** 令牌分页的本地搜索页（v2 搜索面板）：命中来自缓存行，UI 会标注「本地缓存」。 */
    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = runCatching {
        searchAdapter.searchPage(query, spec, request)
    }

    override suspend fun searchLocal(
        query: String,
        typeFilter: SearchTypeFilter?,
        request: PageRequest,
    ): Result<Page<Topic>> = runCatching {
        searchAdapter.searchTopicsPage(query, SearchSpec(typeFilter = typeFilter), request).topics
    }

    override fun getUserTopics(userId: String): Flow<PagingData<Topic>> {
        return Pager(
            config = threadPagingConfig(),
            pagingSourceFactory = {
                QueryPagingSource(
                    transacter = db.topicQueries,
                    context = Dispatchers.Default,
                    countQuery = db.topicQueries.countTopicsByUserHash(id, userId),
                    queryProvider = { limit, offset ->
                        db.topicQueries.getTopicsByUserHashOffset(id, userId, limit, offset)
                    }
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { entity ->
                entity.toDomain(db.commentQueries, db.imageQueries).copy(
                    sourceUrl = topicUrl(entity.id),
                )
            }
        }
    }

    override fun getUserComments(userId: String): Flow<PagingData<Comment>> {
        return Pager(
            config = threadPagingConfig(),
            pagingSourceFactory = {
                QueryPagingSource(
                    transacter = db.commentQueries,
                    context = Dispatchers.Default,
                    countQuery = db.commentQueries.countCommentsByUserHashNoTopic(id, userId),
                    queryProvider = { limit, offset ->
                        db.commentQueries.getCommentsByUserHashOffset(id, userId, limit, offset)
                    }
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain(db.imageQueries, db.commentQueries) }
        }
    }
}

internal suspend fun saveNmbImage(
    db: Database,
    cdnManager: CdnManager,
    sourceId: String,
    parentId: String,
    parentType: ImageType,
    img: String?,
    ext: String?,
) {
    if (!img.isNullOrEmpty() && !ext.isNullOrEmpty()) {
        val originalUrl = cdnManager.buildImageUrl(img, ext, false)
        val thumbUrl = cdnManager.buildImageUrl(img, ext, true)
        val path = "$img$ext"
        db.imageQueries.upsertImage(
            Image(
                id = path, // Using relative path as ID
                sourceId = sourceId,
                parentId = parentId,
                parentType = parentType,
                originalUrl = originalUrl,
                thumbnailUrl = thumbUrl,
                name = null,
                extension = ext,
                path = path,
                width = null,
                height = null,
                sortOrder = 0
            )
        )
    }
}
