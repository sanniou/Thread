package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.ChannelBrowseMeta
import ai.saniou.thread.domain.source.ChannelBrowsePage
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.domain.source.ChannelTopicsConnector
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequest
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequestData
import io.ktor.http.encodeURLQueryComponent

/**
 * Tieba's forum topic list with its own ordering and essence-classify axes.
 *
 * The request shape mirrors the reference client (`MixedTiebaApiImpl.frsPage`): `sort_type` is
 * the forum ordering, `is_good=1` + `cid=<class_id>` selects one essence bucket, and
 * `with_group=1` keeps the forum's own grouping payload. The first page also carries the
 * side payload this app needs — `forum.good_classify` (the chip list) and
 * `forum.sign_in_info` (已签 N 天) — so the page never spends a second request just to render
 * chips.
 */
class TiebaChannelBrowse(
    private val protobufApi: OfficialProtobufTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : ChannelTopicsConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    private val pagingFamily = PagingFamily.of(sourceId, SourceType.TIEBA)

    override suspend fun browse(
        channelId: String,
        channelName: String,
        sort: ChannelTopicSort,
        classifyId: String?,
        request: PageRequest,
    ): Result<ChannelBrowsePage> = runCatching {
        val tokens = NumberedPageTokens(
            family = pagingFamily,
            surface = PagingSurfaces.CHANNEL,
            query = pagingQueryFingerprint(
                "channel" to channelId,
                "sort" to sort.wireValue,
                "classify" to classifyId,
            ),
        )
        val page = tokens.nativePageOf(request)
        val response = protobufApi.frsPageFlow(
            body = TiebaProtoBuilder.buildProtobufFormBody(
                data = FrsPageRequest(
                    FrsPageRequestData(
                        common = TiebaProtoBuilder.buildCommonRequest(
                            parameterProvider,
                            ClientVersion.TIEBA_V12,
                        ),
                        kw = channelName,
                        pn = page,
                        rn = TIEBA_PAGE_SIZE,
                        rn_need = TIEBA_PAGE_SIZE,
                        st_type = FRS_ST_TYPE,
                        with_group = 1,
                        sort_type = sort.wireValue,
                        cid = classifyId?.toIntOrNull() ?: 0,
                        is_good = if (classifyId != null) 1 else 0,
                        load_type = loadTypeFor(page),
                        q_type = 2,
                        scr_dip = 3.0,
                        scr_h = 1920,
                        scr_w = 1080,
                        app_pos = TiebaProtoBuilder.buildAppPosInfo(),
                        ad_param = TiebaProtoBuilder.buildAdParam(),
                    ),
                ),
                clientVersion = ClientVersion.TIEBA_V12,
                parameterProvider = parameterProvider,
            ),
            forumName = channelName.encodeURLQueryComponent(),
        )
        response.error?.let { error ->
            if (error.error_code != 0) {
                throw IllegalStateException(
                    error.error_msg.takeIf(String::isNotBlank)
                        ?: "贴吧主题列表加载失败 (${error.error_code})",
                )
            }
        }
        // The forum-family browse came through the same `frsPage`: the server's own
        // `has_more`/`has_prev` are the only end/back signals (a full page is not evidence).
        val serverPage = response.data_?.page
        val hasMore = serverPage?.has_more == 1
        val topics: List<Topic> = TiebaMapper.mapFrsPageResponseToTopics(
            response = response,
            defaultForumName = channelName,
            defaultForumId = channelId,
        )
        ChannelBrowsePage(
            page = tokens.page(
                items = topics,
                nativePage = page,
                hasMore = hasMore,
                // Missing `data.page` keeps the arithmetic fallback (null), but when the
                // server answered, its `has_prev` decides whether 上一页 exists.
                hasPrevious = serverPage?.let { it.has_prev == 1 },
            ),
            meta = if (page == tokens.firstNativePage) response.toBrowseMeta() else null,
        )
    }

    private fun loadTypeFor(page: Int): Int =
        if (page <= 1) FRS_LOAD_TYPE_FIRST else FRS_LOAD_TYPE_MORE
}

/**
 * The first page's side payload. Missing pieces stay missing: a forum without essence buckets
 * reports none, and an anonymous response reports no sign state.
 */
internal fun com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponse.toBrowseMeta(): ChannelBrowseMeta {
    val forum = data_?.forum
    val sign = forum?.sign_in_info?.user_info
    return ChannelBrowseMeta(
        classifies = forum?.good_classify.orEmpty().mapNotNull { bucket ->
            val id = bucket.class_id.takeIf { it > 0 }?.toString() ?: return@mapNotNull null
            val name = bucket.class_name.takeIf(String::isNotBlank)
                ?: bucket.name.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            ChannelClassify(id = id, name = name)
        }.distinctBy { it.id },
        signedIn = sign?.let { it.is_sign_in == 1 },
        signStreakDays = sign?.cont_sign_num?.takeIf { it > 0 },
    )
}

// Kept in sync with `TiebaSource`; these are the reference client's frsPage constants.
private const val TIEBA_PAGE_SIZE = 30
private const val FRS_LOAD_TYPE_FIRST = 1
private const val FRS_LOAD_TYPE_MORE = 2
private const val FRS_ST_TYPE = "recom_flist"
