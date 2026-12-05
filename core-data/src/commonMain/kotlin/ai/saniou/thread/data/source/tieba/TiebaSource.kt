package ai.saniou.thread.data.source.tieba

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.Page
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
        hasUpvote = true,
        hasDownvote = true,
        hasPoOnly = true,
        hasJumpPage = true,
        supportsChannelSign = true,
        supportsForumRules = true,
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
    )

    override fun topicUrl(topicId: String): String = "https://tieba.baidu.com/p/$topicId"

    private val pagingFamily: PagingFamily = PagingFamily.of(id, SourceType.TIEBA)

    override fun pagingProfile(surface: String): PagingProfile = pagingFamily.profile(surface)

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
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendRequest(
                com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendRequestData(
                    common = TiebaProtoBuilder.buildCommonRequest(
                        tiebaParameterProvider,
                        ClientVersion.TIEBA_V11
                    )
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
            // legacy 行为保持不变：只要这一页非空就继续（旧 UI 依赖这个游标语义）。
            val result = fetchForumTopicsPage(channelId, page)
            PagedResult(
                data = result.topics,
                prevCursor = if (page > 1) (page - 1).toString() else null,
                nextCursor = if (result.topics.isNotEmpty()) (page + 1).toString() else null,
            )
        }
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
        val result = fetchForumTopicsPage(channelId, page)
        // 参考客户端（TiebaLite ForumThreadListViewModel）读 `data.page.has_more`，并且把
        // 缺失的 `data.page` 当作错误：`frsPage` 不给 total_page，满页不是证据
        // （最后一页也可能是满的），所以 `total` 保持 null。
        val hasMore = result.hasMore
            ?: throw IllegalStateException("Tieba frsPage response is missing data.page")
        tokens.page(result.topics, page, hasMore)
    }

    /** 一页 `frsPage`：`hasMore` 为 null 表示响应里没有 `data.page`（只有 legacy 允许）。 */
    private data class ForumTopicsPage(
        val topics: List<Topic>,
        val hasMore: Boolean?,
    )

    private suspend fun fetchForumTopicsPage(
        channelId: String,
        page: Int,
    ): ForumTopicsPage {
        val channel = database.channelQueries.getChannel(TiebaMapper.SOURCE_ID, channelId)
            .executeAsOneOrNull()

        val forumName = channel?.name ?: channelId

        val request = FrsPageRequest(
            FrsPageRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V12
                ),
                kw = forumName,
                pn = page,
                rn = TIEBA_PAGE_SIZE,
                sort_type = 0,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080,
                load_type = 0,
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
        return ForumTopicsPage(topics, response.data_?.page?.let { it.has_more == 1 })
    }


    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<Comment>> = runCatching {
        val page = cursor?.toIntOrNull() ?: 1
        // Legacy cursors are one-based (PagedResult contract), while the official
        // pbPage `pn` is zero-based. Keep the conversion at this adapter boundary.
        val result = fetchTopicCommentsPage(threadId, page - 1, isPoOnly, isReverse)
        PagedResult(
            data = result.comments,
            prevCursor = if (page > 1) (page - 1).toString() else null,
            nextCursor = if (result.hasMore) (page + 1).toString() else null,
        )
    }

    override suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> = runCatching {
        // Tieba 评论页 `pn` 是一基；页码基准只在适配器里换算。
        val tokens = pageTokens(
            PagingSurfaces.COMMENTS,
            request,
            "thread" to threadId,
            "po" to isPoOnly,
            "reverse" to isReverse,
        )
        val page = tokens.nativePageOf(request)
        val result = fetchTopicCommentsPage(threadId, page, isPoOnly, isReverse)
        // `pbPage.page.total_page` 是服务端声明的总**页数**，不是条数：
        // 它只用来回答“还有几页”，不得当成回复条数。
        tokens.page(
            items = result.comments,
            nativePage = page,
            hasMore = result.hasMore,
            totalPages = result.totalPage?.toLong(),
        )
    }

    private data class CommentPageResult(
        val comments: List<Comment>,
        val hasMore: Boolean,
        val totalPage: Int?,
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
        // `pbPage.page.total_page` 是服务端总数，优先；否则满页则继续下一页。
        val totalPage = response.data_?.page?.total_page?.takeIf { it > 0 }
        val hasMore = when {
            // Pages are zero-based: total_page=2 means pn 0 and 1, so the last
            // page is totalPage - 1, not totalPage.
            totalPage != null -> page < totalPage - 1
            comments.size >= TIEBA_PAGE_SIZE -> true
            else -> false
        }
        return CommentPageResult(comments, hasMore, totalPage)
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
        // 跳页是替换：没有可续接的前后令牌，落地页就是这一页。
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
                rn = 30,
                lz = 0,
                r = 0,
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

    override suspend fun getSubComments(
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<List<Comment>> = runCatching {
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
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080
            )
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = tiebaParameterProvider
        )
        val response = officialProtobufTiebaApiV12.pbFloorFlow(body)
        if (response.error?.error_code != 0) {
            throw Exception("Failed to fetch sub-comments: ${response.error?.error_msg} (Code: ${response.error?.error_code})")
        }
        TiebaMapper.mapPbFloorResponseToComments(response, topicId)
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
 */
private const val TIEBA_PAGE_SIZE = 30
