package ai.saniou.thread.data.source.tieba

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.data.mapper.toDomain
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
import ai.saniou.thread.domain.model.user.LoginStrategy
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
            val topics = fetchForumTopics(channelId, page)
            val nextCursor = if (topics.isNotEmpty()) (page + 1).toString() else null
            val prevCursor = if (page > 1) (page - 1).toString() else null
            PagedResult(topics, prevCursor, nextCursor)
        }
    }

    private suspend fun fetchForumTopics(channelId: String, page: Int): List<Topic> {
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
                rn = 30,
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

        return TiebaMapper.mapFrsPageResponseToTopics(response, forumName, forumName)
    }


    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<Comment>> = runCatching {
        val page = cursor?.toIntOrNull() ?: 1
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
                rn = 30,
                lz = if (isPoOnly) 1 else 0,
                r = if (isReverse) 1 else 0,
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
        // pbPage.page.total_page 优先；否则满页则继续下一页
        val pageInfo = response.data_?.page
        val totalPage = pageInfo?.total_page?.takeIf { it > 0 }
        val hasMore = when {
            totalPage != null -> page < totalPage
            comments.size >= 30 -> true
            else -> false
        }
        val nextCursor = if (hasMore) (page + 1).toString() else null
        val prevCursor = if (page > 1) (page - 1).toString() else null
        PagedResult(comments, prevCursor, nextCursor)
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
                pn = page,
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
