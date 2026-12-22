package ai.saniou.thread.data.source.tieba

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.AppHybridTiebaApi
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.SubCommentConnector
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequest
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequestData
import com.huanchengfly.tieba.post.api.models.protos.pbFloor.PbFloorRequest
import com.huanchengfly.tieba.post.api.models.protos.pbFloor.PbFloorRequestData
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageRequest
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageRequestData
import io.ktor.http.encodeURLQueryComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class TiebaSource(
    private val officialProtobufTiebaApiV11: OfficialProtobufTiebaApi,
    private val officialProtobufTiebaApiV12: OfficialProtobufTiebaApi,
    private val database: Database,
    private val tiebaParameterProvider: TiebaParameterProvider,
    private val miniTiebaApi: MiniTiebaApi,
    /**
     * Hybrid search endpoints (`mo/q/search/thread|user|forum`).
     *
     * A lambda, not an instance: the hybrid Ktorfit client is a separate singleton with its
     * own cookie/param plugins, and constructing it eagerly in every test that only needs
     * paging would be wasted work. It is only resolved when a search actually runs.
     */
    private val hybridSearchApi: () -> AppHybridTiebaApi = {
        error("TiebaSource.hybridSearchApi is not wired in this graph")
    },
) : Source, SubCommentConnector {
    override val id: String = TiebaMapper.SOURCE_ID
    override val sourceId: String get() = id
    override val name: String = TiebaMapper.SOURCE_NAME
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsUserContent = true,
        supportsLogin = true,
        supportsSearch = true,
        supportsTopicCreation = true,
        supportsReplies = true,
        supportsAttachments = true,
        commentPageSize = 30,
        supportsPagination = true,
        hasSubComments = true,
        // Sub-posts agree through the same `opAgree` call with `obj_type=2`; the reference
        // client's SubPostsViewModel sends exactly that.
        supportsNestedReplyActions = true,
        hasUpvote = true,
        hasDownvote = true,
        hasPoOnly = true,
        hasJumpPage = true,
        supportsChannelSign = true,
        supportsForumRules = true,
        // `frsPage` takes the forum's own `sort_type` and essence `cid`/`is_good`; the first
        // page returns `good_classify` and `sign_in_info` as a side payload.
        supportsChannelSort = true,
        // `getBawuInfo` (cmd=301007) returns the forum's real staff team.
        supportsChannelRoster = true,
        // 投票只读：`thread.poll_info` / `origin_thread_info.poll_info` 是真实负载，
        // 但没有任何已验证的"投票"请求（TiebaLite 未实现，官方 addPollPost 也未在
        // 本仓库里验证过），所以 supportsPollVoting 保持 false。
        hasPoll = true,
        supportsUserFollow = true,
        supportsProfileEdit = true,
        supportsSearchSuggestions = true,
        supportsForumDetail = true,
        supportsTopicHub = true,
        supportsChannelFollow = true,
        supportsReport = true,
        // The reader saves through the local bookmark store, which mirrors a Tieba topic
        // save to the official addstore/rmstore endpoints (TiebaThreadStoreSync).
        supportsBookmarks = true,
        // Like/unlike is a post action (opAgree with obj_type 3 for the thread, 1 for a
        // floor). Author-side deletion reuses `bawu/delthread|delpost` with the
        // `delete_my_thread=1` / `delete_my_post=1` flag (reference `ThreadPage.kt:786,798`);
        // `recoverPost` stays unsupported because Tieba has no restore endpoint.
        supportsPostActions = true,
        supportsPostDeletion = true,
        // No author edit endpoint exists on the official JSON/protobuf clients, so 编辑
        // stays hidden instead of calling something that would fail.
        supportsPostEditing = false,
        // Tieba's own composer grammar renders `#(name)` as an inline emoticon image; no
        // other source parses that token, so only this one advertises it.
        supportsEmoticonTokens = true,
        // Official `addPost` carries `name_show` (anonymous author) and the image upload
        // carries `pic_water_type`; both are real multipart fields the connector sends.
        supportsWatermark = true,
        // The same upload form carries `saveOrigin`; TiebaLite exposes it as 原图 per post.
        supportsOriginalImage = true,
        supportsAnonymousAuthor = true,
        // The official client owns the account and warns before a third-party post.
        requiresPostWarning = true,
        supportsNotInterested = true,
        // 贴吧搜索的真实形状：混合端点 `mo/q/search/thread` 可翻页（`pn`/`rn`/`data.has_more`），
        // 排序只有 `st` 三档，过滤只有 `tt` 两档；用户/吧命中是单页端点，只在首页附带。
        // 语义搜索、标签、日期、`in:title` 在贴吧没有对应参数，一律为 false。
        search = SearchCapabilities(
            remote = true,
            // 命中只来自服务端；缓存命中不是"搜索结果"，不提供本地模式。
            local = false,
            semantic = false,
            sorts = setOf(SearchSort.Relevance, SearchSort.Latest, SearchSort.Oldest),
            defaultSort = SearchSort.Relevance,
            // `fname` 是全站搜索里唯一的过滤参数（吧内搜索）；其余轴由吧内端点承担。
            channelScope = true,
            userResults = true,
            channelResults = true,
            userEnrichment = true,
            mentionValidation = false,
            inChannelSearch = true,
            pagedResults = true,
        ),
    )

    override fun topicUrl(topicId: String): String = "https://tieba.baidu.com/p/$topicId"

    private val pagingFamily: PagingFamily = PagingFamily.of(id, SourceType.TIEBA)

    /** 只在真正搜索时构造混合 API；分页/详情路径不付这份开销。 */
    private val searchAdapter: TiebaSearchAdapter by lazy {
        TiebaSearchAdapter(hybridSearchApi(), miniTiebaApi, pagingFamily)
    }

    override fun pagingProfile(surface: String): PagingProfile = pagingFamily.profile(surface)

    override suspend fun getSearchPage(
        query: String,
        typeFilter: SearchTypeFilter?,
        request: PageRequest,
    ): Result<Page<Topic>> = runCatching {
        searchAdapter.searchPage(
            query = query,
            spec = SearchSpec(typeFilter = typeFilter),
            request = request,
        ).topics
    }

    /**
     * 带排序/过滤的一页搜索（v2 搜索面板走这里）。
     *
     * [SearchSpec] 参与令牌指纹，所以换排序或加过滤后旧令牌会被拒绝（过期），
     * 而不是悄悄把“相关度第 2 页”当成“最新第 2 页”。
     */
    suspend fun searchTopicsPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = runCatching {
        searchAdapter.searchPage(query, spec, request)
    }

    /** 吧内搜索的一页（`c/s/searchpost`，带 `total_count`/`total_page`）。 */
    suspend fun searchChannelPage(
        channelId: String,
        channelName: String,
        query: String,
        request: PageRequest,
    ): Result<Page<Topic>> = runCatching {
        searchAdapter.searchChannelPage(channelId, channelName, query, request)
    }

    override val trendSource by lazy {
        TiebaTrendSource(
            officialProtobufTiebaApiV11,
            tiebaParameterProvider
        )
    }

    override val loginStrategy: LoginStrategy = LoginStrategy.WebView(
        url = "https://wappass.baidu.com/passport/?login",
        cookieDomain = "https://baidu.com/",
        targetCookieKeys = listOf("BDUSS", "STOKEN")
    )

    override fun observeChannels(): Flow<List<Channel>> {
        return database.channelQueries.getChannelsBySource(id)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { entities ->
                entities.map { it.toDomain(database.channelQueries) }
            }
    }

    override suspend fun fetchChannels(): Result<Unit> = runCatching {
        // 参考 TiebaLite `forumRecommendNewFlow(sortType = 1)`：只发 `common` 会让
        // proto3 的四个字段全部为 0，服务端把 `like_forum = 0` 当成“不返回关注列表”，
        // 频道抽屉因此是空的。四个值必须显式给全。
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendRequest(
                com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendRequestData(
                    common = TiebaProtoBuilder.buildCommonRequest(
                        tiebaParameterProvider,
                        ClientVersion.TIEBA_V11
                    ),
                    like_forum = 1,
                    recommend = 1,
                    // 1 = 按等级排序（参考客户端 `HomeViewModel` 的默认 sortType）。
                    sort_type = 1,
                    topic = 0,
                )
            ),
            clientVersion = ClientVersion.TIEBA_V11,
            parameterProvider = tiebaParameterProvider
        )

        val response = officialProtobufTiebaApiV11.forumRecommendFlow(body)

        if (response.error?.error_code != 0) {
            throw Exception("Failed to fetch channels: ${response.error?.error_msg} (Code: ${response.error?.error_code})")
        }

        val channels = TiebaMapper.mapForumRecommendResponseToChannels(response)

        database.transaction {
            channels.forEach { channel ->
                database.channelQueries.insertChannel(
                    TiebaMapper.mapChannelToEntity(channel)
                )
            }
        }
    }

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> {
        val page = cursor?.toIntOrNull() ?: 1
        return runCatching {
            // Legacy 游标（页码字符串）语义仍是"这一页的第几个 pn"；但"是否还有下一个"
            // 不再用"本页非空"推断——满页不是证据（最后一页也可能满）。`frsPage` 的
            // `data.page.has_more` / `has_prev` 才是服务端声明，缺 `data.page` 时该页
            // 只有一页可用（不再凭空发下一页）。
            val result = fetchForumTopicsPage(channelId, page, loadTypeFor(page))
            PagedResult(
                data = result.topics,
                prevCursor = if (result.hasPrevious == true && page > 1) {
                    (page - 1).toString()
                } else {
                    null
                },
                nextCursor = if (result.hasMore == true) (page + 1).toString() else null,
            )
        }
    }

    /**
     * `frsPage.load_type`：1 = 首屏/刷新，2 = 加载更多。参考客户端（`ForumThreadListViewModel`）
     * 从“这是第几页/是否刷新”推导，从不发 0。
     */
    private fun loadTypeFor(page: Int): Int = if (page <= 1) FRS_LOAD_TYPE_FIRST else FRS_LOAD_TYPE_MORE

    /** 从请求锚点推导 `load_type`，不新增调用方参数。 */
    private fun loadTypeForAnchor(request: PageRequest): Int =
        when (val anchor = request.anchor) {
            PageAnchor.Start -> FRS_LOAD_TYPE_FIRST
            is PageAnchor.Index -> if (anchor.page <= 1) FRS_LOAD_TYPE_FIRST else FRS_LOAD_TYPE_MORE
            is PageAnchor.After, is PageAnchor.Before -> FRS_LOAD_TYPE_MORE
        }

    /**
     * 一页令牌。指纹必须限定到 surface 实例（channel / thread / po / reverse），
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
    ): Result<Page<Topic>> = runCatching {
        // Tieba 的 `pn` 是一基；页码基准只在适配器里换算。
        val tokens = pageTokens(PagingSurfaces.CHANNEL, request, "channel" to channelId)
        val page = tokens.nativePageOf(request)
        val result = fetchForumTopicsPage(channelId, page, loadTypeForAnchor(request))
        // 参考客户端（TiebaLite ForumThreadListViewModel）读 `data.page.has_more`，并且把
        // 缺失的 `data.page` 当作错误：`frsPage` 不给 total_page，满页不是证据
        // （最后一页也可能是满的），所以 `total` 保持 null。
        val hasMore = result.hasMore
            ?: throw IllegalStateException("Tieba frsPage response is missing data.page")
        tokens.page(
            items = result.topics,
            nativePage = page,
            hasMore = hasMore,
            // `frsPage` reports `has_prev` in the same `Page` message as `has_more`; using the
            // server's answer stops the list from offering a 上一页 the server would refuse.
            hasPrevious = result.hasPrevious,
        )
    }

    /**
     * 一页 `frsPage`：`hasMore` 为 null 表示响应里没有 `data.page`（只有 legacy 允许）；
     * `hasPrevious` 是服务端自己的 `page.has_prev`（null 表示这次响应没说）。
     */
    private data class ForumTopicsPage(
        val topics: List<Topic>,
        val hasMore: Boolean?,
        val hasPrevious: Boolean? = null,
    )

    private suspend fun fetchForumTopicsPage(
        channelId: String,
        page: Int,
        loadType: Int,
    ): ForumTopicsPage {
        val channel = database.channelQueries.getChannel(TiebaMapper.SOURCE_ID, channelId)
            .executeAsOneOrNull()

        val forumName = channel?.name ?: channelId

        // 与参考 `frsPage`（audit §3.2）对齐的字段：`rn_need`、`st_type`、`with_group`、
        // `load_type`。`rn` 保持 30、`kw` 保持未编码——两者是已知可用、未经线上验证的
        // 有意分歧，记录在 `docs/reference/api-audit-tieba.md` §6 与
        // `docs/architecture/paging-contract.md`。
        val request = FrsPageRequest(
            FrsPageRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V12
                ),
                kw = forumName,
                pn = page,
                rn = TIEBA_PAGE_SIZE,
                rn_need = TIEBA_PAGE_SIZE,
                st_type = FRS_ST_TYPE,
                with_group = 1,
                sort_type = 0,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080,
                load_type = loadType,
                q_type = 2,
                app_pos = TiebaProtoBuilder.buildAppPosInfo(),
                ad_param = TiebaProtoBuilder.buildAdParam()
            )
        )

        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = tiebaParameterProvider
        )

        val response =
            officialProtobufTiebaApiV12.frsPageFlow(body, forumName.encodeURLQueryComponent())


        if (response.error?.error_code != 0) {
            throw Exception("Tieba Error: ${response.error?.error_msg} (Code: ${response.error?.error_code})")
        }

        val topics = TiebaMapper.mapFrsPageResponseToTopics(response, forumName, forumName)
        // `page.has_more == 1` 是唯一的“还有更多”信号；缺 `data.page` 时交给调用方决定
        // （legacy 沿用“非空即继续”，令牌分页则拒绝）。
        val serverPage = response.data_?.page
        return ForumTopicsPage(
            topics = topics,
            hasMore = serverPage?.let { it.has_more == 1 },
            hasPrevious = serverPage?.let { it.has_prev == 1 },
        )
    }


    
    override suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> = runCatching {
        // `pbPage` 的 `pn` 是零基（参考客户端首页直接传 pn=0）；页码基准只在适配器里换算。
        val tokens = pageTokens(
            PagingSurfaces.COMMENTS,
            request,
            "thread" to threadId,
            "po" to isPoOnly,
            "reverse" to isReverse,
        )
        val page = tokens.nativePageOf(request)
        val result = fetchTopicCommentsPage(threadId, page, isPoOnly, isReverse)
        // `pbPage.page.new_total_page`/`total_page` 是服务端声明的总**页数**，不是条数：
        // 它只用来回答“还有几页”，不得当成回复条数。
        tokens.page(
            items = result.comments,
            nativePage = page,
            hasMore = result.hasMore,
            totalPages = result.totalPage?.toLong(),
            // The reader's 上一页 button must follow the server: `pbPage` answers `has_prev`,
            // and a page-2 window with `has_prev=0` (a po-only or reverse read) has no
            // backwards page to serve even though its ordinal is past the base.
            hasPrevious = result.hasPrevious,
        )
    }

    private data class CommentPageResult(
        val comments: List<Comment>,
        val hasMore: Boolean,
        val totalPage: Int?,
        /** The server's own `page.has_prev`; null when this response carried no `data.page`. */
        val hasPrevious: Boolean? = null,
    )

    private suspend fun fetchTopicCommentsPage(
        threadId: String,
        page: Int,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): CommentPageResult {
        val kz =
            threadId.toLongOrNull() ?: throw IllegalArgumentException("Invalid threadId: $threadId")

        val request = PbPageRequest(
            PbPageRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V12
                ),
                kz = kz,
                pn = page,
                rn = TIEBA_PAGE_SIZE,
                lz = if (isPoOnly) 1 else 0,
                r = if (isReverse) 1 else 0,
                // `with_floor` + `floor_rn` are what make pbPage include each
                // floor's 楼中楼 preview. Without them the nested replies are
                // simply absent, which looked like "no 楼中楼" in the reader.
                with_floor = 1,
                floor_rn = 4,
                forum_id = resolveForumId(threadId),
                // 参考客户端 pbPage 的固定形状（audit §3.3）。
                source_type = PB_PAGE_SOURCE_TYPE,
                floor_sort_type = PB_PAGE_FLOOR_SORT_TYPE,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080,
                q_type = 2,
                app_pos = TiebaProtoBuilder.buildAppPosInfo(),
                ad_param = com.huanchengfly.tieba.post.api.models.protos.pbPage.AdParam()
            )
        )

        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = tiebaParameterProvider
        )

        val response = officialProtobufTiebaApiV12.pbPageFlow(body)

        if (response.error?.error_code != 0) {
            throw Exception("Failed to fetch topic comments: ${response.error?.error_msg} (Code: ${response.error?.error_code})")
        }

        val comments = TiebaMapper.mapPbPageResponseToComments(response, threadId)
        val serverPage = response.data_?.page
        // TiebaLite reads `new_total_page` (field 14), not the legacy `total_page`:
        // on the live pbPage endpoint the old field is not the page count the reader
        // needs, and trusting it reported page 0 of a multi-thousand-reply thread as
        // "已经到底了". Fall back to `total_page` only when the new field is absent,
        // and treat the server's own `has_more` as authoritative when `page` exists.
        val totalPage = serverPage?.let {
            when {
                it.new_total_page > 0 -> it.new_total_page
                it.total_page > 0 -> it.total_page
                else -> null
            }
        }
        val hasMore = when {
            serverPage == null -> comments.size >= TIEBA_PAGE_SIZE
            serverPage.has_more != 0 -> true
            totalPage != null -> page < totalPage - 1
            else -> false
        }
        return CommentPageResult(
            comments = comments,
            hasMore = hasMore,
            totalPage = totalPage,
            hasPrevious = serverPage?.let { it.has_prev == 1 },
        )
    }

    override suspend fun jump(
        threadId: String,
        request: JumpRequest,
        isPoOnly: Boolean,
    ): Result<Page<Comment>> = runCatching {
        val capability = pagingFamily.jumpCapability(PagingSurfaces.TOPIC)
        if (capability.target != request.target ||
            capability.accuracy == JumpAccuracy.UNSUPPORTED
        ) {
            throw UnsupportedOperationException(
                "$name 只支持 ${capability.target} 跳转（声明精度：${capability.accuracy}）"
            )
        }
        val floor = request.value
        val pageSize = pagingFamily.profile(PagingSurfaces.TOPIC).pageSize
        // 楼层 -> 页：Tieba 只能请求 `pn`，所以按适配器页大小估算“应包含该楼”的页。
        // `poOnly` 时楼层不连续，同一个 `pn` 里的楼层号与本映射无关——落地页可能不含
        // 目标楼，精度声明为 NEAREST_PAGE，适配器不把它说成精确。
        // Zero-based native page: floor 1 belongs to pn=0, floors 31..60 to pn=1.
        val page = (((floor - 1) / pageSize)).toInt()
        val result = fetchTopicCommentsPage(threadId, page, isPoOnly, isReverse = false)
        // 跳页是替换：next/previous 令牌都刻着调用方的查询指纹，而 jump 只拿到楼层号，
        // 造不出能被下一次请求接受的令牌（伪造一个会让调用方吃到 StalePageToken）。
        // 所以这里两个方向都保持 null，跳页只声明“落地页就是这一页”。
        Page(
            items = result.comments,
            next = null,
            previous = null,
            hasMore = false,
            totalPages = result.totalPage?.toLong(),
            pageIndex = page + 1,
        )
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> = runCatching {
        val kz =
            threadId.toLongOrNull() ?: throw IllegalArgumentException("Invalid threadId: $threadId")

        val request = PbPageRequest(
            PbPageRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V12
                ),
                kz = kz,
                // `getTopicDetail` is called with one-based display pages; the
                // official pbPage request starts at pn=0.
                pn = (page - 1).coerceAtLeast(0),
                rn = TIEBA_PAGE_SIZE,
                lz = 0,
                r = 0,
                forum_id = resolveForumId(threadId),
                source_type = PB_PAGE_SOURCE_TYPE,
                floor_sort_type = PB_PAGE_FLOOR_SORT_TYPE,
                // 首楼请求的楼中楼预览（参考客户端 OP 请求固定发这两个字段）。
                with_floor = 1,
                floor_rn = 4,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080,
                q_type = 2,
                app_pos = TiebaProtoBuilder.buildAppPosInfo(),
                ad_param = com.huanchengfly.tieba.post.api.models.protos.pbPage.AdParam() // Using specific AdParam for PbPage if needed or default
            )
        )

        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = tiebaParameterProvider
        )

        val response = officialProtobufTiebaApiV12.pbPageFlow(body)

        if (response.error?.error_code != 0) {
            throw Exception("Failed to fetch topic detail: ${response.error?.error_msg} (Code: ${response.error?.error_code})")
        }
        TiebaMapper.mapPbPageResponseToTopic(response, threadId)
            ?: throw Exception("Failed to map topic")
    }

    override fun getChannel(channelId: String): Flow<Channel?> {
        return database.channelQueries.getChannel(id, channelId)
            .asFlow()
            .mapToOneOrNull(ioDispatcher)
            .map { it?.toDomain(database.channelQueries) }
    }

    /**
     * `pbPage` / `pbFloor` 的 `forum_id`：调用点只拿到帖子 id，频道 id 只能从已缓存的
     * 帖子行反查（列表/详情写入 Topic 时已带上 channelId）。查不到就保持 0——
     * 服务端把 0 当作“未指定”，而不是发一个错的值。
     */
    private fun resolveForumId(threadId: String): Long {
        val channelId = database.topicQueries
            .getTopic(TiebaMapper.SOURCE_ID, threadId)
            .executeAsOneOrNull()
            ?.channelId
        return channelId?.toLongOrNull() ?: 0L
    }

    override suspend fun getSubComments(
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> = runCatching {
        val kz =
            topicId.toLongOrNull() ?: throw IllegalArgumentException("Invalid topicId: $topicId")
        val pid = commentId.toLongOrNull()
            ?: throw IllegalArgumentException("Invalid commentId: $commentId")

        val request = PbFloorRequest(
            PbFloorRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V12
                ),
                kz = kz,
                pid = pid,
                pn = page,
                forum_id = resolveForumId(topicId),
                // 子帖 id：列表调用没有子帖上下文，传 0（参考客户端 LoadMore 同样不传
                // `subPostId`，只有从某个楼中楼进入时才带）。
                spid = 0L,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080
            )
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = tiebaParameterProvider,
            // 参考客户端 `pbFloorFlow` 固定 `needSToken = false`。
            needSToken = false,
        )
        val response = officialProtobufTiebaApiV12.pbFloorFlow(body)
        if (response.error?.error_code != 0) {
            throw Exception("Failed to fetch sub-comments: ${response.error?.error_msg} (Code: ${response.error?.error_code})")
        }
        val comments = TiebaMapper.mapPbFloorResponseToComments(response, topicId)
        val serverPage = response.data_?.page
        SubCommentPage(
            comments = comments,
            // 参考客户端（SubPostsViewModel）读的是 `current_page < total_page`；
            // 只有服务端没给 `data.page` 时才回退到“满页即可能还有”，
            // 回退写在报告里，不假装是服务端声明。
            hasMore = when {
                // `pbFloor` answers `current_page`/`total_page` in the same 1-based space as
                // the `pn` we send, which is exactly what the reference reads
                // (`SubPostsViewModel`: `page.current_page < page.total_page`).
                serverPage != null && serverPage.total_page > 0 ->
                    serverPage.current_page < serverPage.total_page

                // `total_count` is the row total across every page, not "rows left": comparing
                // it with this page's size ended the list after page 1 on any thread with more
                // than one page. Derive the page count from it instead.
                serverPage != null && serverPage.total_count > 0 ->
                    page < (serverPage.total_count + SUB_COMMENT_PAGE_SIZE - 1) / SUB_COMMENT_PAGE_SIZE

                // Neither flag present: fall back to "this page was full", reported as a
                // fallback, never presented as a server declaration.
                else -> comments.size >= SUB_COMMENT_PAGE_SIZE
            },
            currentPage = serverPage?.current_page,
            totalPages = serverPage?.total_page?.takeIf { it > 0 },
        )
    }

    override suspend fun fetchTopicImagePage(
        threadId: String,
        channelId: String,
        channelName: String,
        picId: String,
        picIndex: String,
        seeLz: Boolean,
        forward: Boolean,
        batchSize: Int,
    ): Result<List<Image>> = runCatching {
        val bean = miniTiebaApi.picPage(
            forumId = channelId,
            forumName = channelName,
            threadId = threadId,
            picId = picId,
            picIndex = picIndex,
            objType = "thread",
            next = if (forward) batchSize else 0,
            myUid = tiebaParameterProvider.getUid().ifBlank { null },
            scr_h = "1920",
            scr_w = "1080",
            prev = if (forward) 0 else batchSize,
            not_see_lz = if (seeLz) 0 else 1,
        )
        val code = bean.errorCode.toIntOrNull()
        if (code != null && code != 0) {
            throw Exception("picPage failed: error_code=${bean.errorCode}")
        }
        bean.picList.map { pic ->
            val original = pic.img.original
            val thumb = pic.img.medium ?: pic.img.screen ?: pic.img.original
            Image(
                originalUrl = original.originalSrc.ifBlank { original.url.ifBlank { original.bigCdnSrc } },
                thumbnailUrl = thumb.url.ifBlank { thumb.waterUrl.ifBlank { thumb.bigCdnSrc } },
                name = pic.overAllIndex,
                extension = original.format,
                width = original.width?.toIntOrNull(),
                height = original.height?.toIntOrNull(),
            )
        }
    }
}

/**
 * Tieba 的 `pn` 页固定 30 条（`rn=30`），与 `PagingProfileRegistry` 的 tieba 档案一致。
 * 楼层跳页必须用适配器自己的页大小换算，不能借 UI 的 `commentPageSize`。
 *
 * 这是与参考客户端（`rn=15`）的**有意分歧**：楼层→页的跳转按 30 楼/页换算，
 * 换页大小会让所有已存的跳页/令牌失效。记录在 `docs/architecture/paging-contract.md`。
 */
private const val TIEBA_PAGE_SIZE = 30

/** `pbPage` 固定声明来源类型：2 = 普通帖子页（参考 `MixedTiebaApiImpl.kt:1266`）。 */
private const val PB_PAGE_SOURCE_TYPE = 2

/** `pbPage` 楼层排序：1 = 正序（参考 `MixedTiebaApiImpl.kt:1244`）。 */
private const val PB_PAGE_FLOOR_SORT_TYPE = 1

/**
 * `pbFloor` 没有 `rn` 字段，页大小只能按服务端默认值判断。仅在响应缺少
 * `data.page` 时作为回退信号使用。
 */
private const val SUB_COMMENT_PAGE_SIZE = 10

/** `frsPage.load_type`：首屏/刷新。 */
private const val FRS_LOAD_TYPE_FIRST = 1

/** `frsPage.load_type`：加载更多。 */
private const val FRS_LOAD_TYPE_MORE = 2

/** `frsPage.st_type`：参考客户端的推荐流列表类型。 */
private const val FRS_ST_TYPE = "recom_flist"
