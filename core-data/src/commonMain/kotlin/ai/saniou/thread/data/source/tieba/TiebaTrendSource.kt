package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendPayload
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.TrendFetchResult
import ai.saniou.thread.domain.source.TrendSource
import com.huanchengfly.tieba.post.api.models.protos.hotThreadList.HotThreadListRequest
import com.huanchengfly.tieba.post.api.models.protos.hotThreadList.HotThreadListRequestData
import com.huanchengfly.tieba.post.api.models.protos.personalized.PersonalizedRequest
import com.huanchengfly.tieba.post.api.models.protos.personalized.PersonalizedRequestData
import com.huanchengfly.tieba.post.api.models.protos.topicList.TopicListRequest
import com.huanchengfly.tieba.post.api.models.protos.topicList.TopicListRequestData
import com.huanchengfly.tieba.post.api.models.protos.userLike.UserLikeRequest
import com.huanchengfly.tieba.post.api.models.protos.userLike.UserLikeRequestData

class TiebaTrendSource(
    private val officialProtobufTiebaApiV11: OfficialProtobufTiebaApi,
    private val tiebaParameterProvider: TiebaParameterProvider,
) : TrendSource {
    override val id: String = TiebaMapper.SOURCE_ID
    override val name: String = TiebaMapper.SOURCE_NAME

    override fun getTrendTabs(): List<TrendTab> {
        return listOf(
            TrendTab(id = "tieba_hot", name = "热议"),
            TrendTab(id = "tieba_topic", name = "话题"),
            TrendTab(id = "tieba_concern", name = "关注"),
            TrendTab(
                id = "tieba_recommend",
                name = "推荐",
                supportsNotInterested = true,
            ),
        )
    }

    /** 只有条目、不带游标的旧视图；委托给 [fetchTrendPage] 以保持同一套游标状态。 */
    override suspend fun fetchTrendData(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<List<TrendItem>> = fetchTrendPage(tab, params, cursor).fold(
        onSuccess = { Result.success(it.items) },
        onFailure = { Result.failure(it) },
    )

    override suspend fun fetchTrendPage(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<TrendFetchResult> {
        // 每个 tab 的游标语义不同：热议/话题只取一页；推荐用页码；关注用的是
        // 服务端下发的不透明游标（见 [TiebaConcernCursor]）。
        val page = cursor?.toIntOrNull() ?: 1
        return try {
            val isConcern = tab.id == "tieba_concern"
            val concernCursor = TiebaConcernCursor.decode(cursor)
            // 关注流的游标由响应自己给出，所以它只能就地取，不能存到实例字段里——
            // 同一实例会被多个 tab/日期的 pager 并发调用。
            val concernPage = if (isConcern) fetchConcern(concernCursor) else null
            val topics = when (tab.id) {
                "tieba_hot" -> fetchHotThread(page)
                "tieba_topic" -> fetchTopicList(page)
                "tieba_concern" -> concernPage?.topics.orEmpty()
                "tieba_recommend" -> fetchRecommend(page)
                else -> emptyList()
            }
            val isTopicHub = tab.id == "tieba_topic"
            val items = topics.map { topic ->
                TrendItem(
                    topicId = topic.id,
                    sourceId = id,
                    title = topic.title ?: "",
                    contentPreview = topic.content,
                    rank = null,
                    hotness = topic.agreeCount.toString(),
                    channel = topic.channelName,
                    author = topic.author.name,
                    isNew = false,
                    payload = buildMap {
                        put(TrendPayload.CHANNEL_ID, topic.channelId)
                        put(TrendPayload.CHANNEL_NAME, topic.channelName)
                        if (isTopicHub) {
                            put(TrendPayload.TOPIC_HUB_ID, topic.id)
                            put(TrendPayload.TOPIC_HUB_NAME, topic.title ?: "")
                        }
                    },
                )
            }
            Result.success(
                TrendFetchResult(
                    items = items,
                    // 关注流：下一次请求回放本次响应给出的 `(pageTag, requestUnix)`。
                    // 其余 tab 没有游标语义，交给仓库按页码/时间戳推导。
                    nextCursor = concernNextCursor(concernPage, concernCursor),
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun trendDataEnded(
        tab: TrendTab,
        params: TrendParams,
        trends: List<TrendItem>,
    ): Boolean {
        return when (tab.id) {
            "tieba_hot" -> trends.isEmpty()
            "tieba_topic" -> trends.isEmpty()
            "tieba_concern" -> trends.isEmpty()
            "tieba_recommend" -> true // 每次刷新只请求一页
            else -> true
        }
    }

    private suspend fun fetchHotThread(page: Int): List<Topic> {
        if (page > 1) return emptyList()
        val request = HotThreadListRequest(
            HotThreadListRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V11
                ),
                // 参考客户端固定 `tabCode = "all", tabId = "1"`（audit §3.10）。
                tabCode = HOT_TAB_CODE,
                tabId = HOT_TAB_ID,
            )
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V11,
            parameterProvider = tiebaParameterProvider
        )
        val response = officialProtobufTiebaApiV11.hotThreadListFlow(body)
        response.error?.let { error ->
            if (error.error_code != 0) throw Exception("Tieba Error: ${error.error_msg}")
        }
        return TiebaMapper.mapHotThreadListResponseToTopics(response)
    }

    private suspend fun fetchTopicList(page: Int): List<Topic> {
        if (page > 1) return emptyList()
        val request = TopicListRequest(
            TopicListRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V11
                ),
                // 参考客户端固定 `call_from="newbang", list_type="all",
                // need_tab_list="0", fid=0`（audit §3.10）。
                call_from = TOPIC_CALL_FROM,
                list_type = TOPIC_LIST_TYPE,
                need_tab_list = TOPIC_NEED_TAB_LIST,
                fid = 0L,
            )
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V11,
            parameterProvider = tiebaParameterProvider
        )
        val response = officialProtobufTiebaApiV11.topicListFlow(body)
        response.error?.let { error ->
            if (error.error_code != 0) throw Exception("Tieba Error: ${error.error_msg}")
        }
        return TiebaMapper.mapTopicListResponseToTopics(response)
    }

    /**
     * 一页关注流：条目 + 响应自己给出的下一个游标。
     *
     * @property topics 本页主题
     * @property hasMore 响应自己的 `hasMore` 标志（缺 `data` 时按“还有”处理）
     * @property nextCursor 响应里 `(pageTag, requestUnix)` 编成的下一次请求游标
     */
    private data class ConcernPage(
        val topics: List<Topic>,
        val hasMore: Boolean,
        val nextCursor: TiebaConcernCursor?,
    )

    /**
     * 关注流。`pageTag` 是服务端下发的不透明游标，不是页码（audit §3.6）：
     * - 刷新：`pageTag = ""`、`lastRequestUnix = 0`、`loadType = 1`
     * - 加载更多：回放上一次响应里的 `(pageTag, requestUnix)`，`loadType = 2`
     *
     * 游标经 [TiebaConcernCursor] 编进现有的 `cursor: String?` 参数，不引入第二套分页机制。
     */
    private suspend fun fetchConcern(cursor: TiebaConcernCursor): ConcernPage {
        val request = UserLikeRequest(
            UserLikeRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V11
                ),
                pageTag = cursor.pageTag,
                lastRequestUnix = cursor.lastRequestUnix,
                followType = CONCERN_FOLLOW_TYPE,
                loadType = cursor.loadType,
            )
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V11,
            parameterProvider = tiebaParameterProvider
        )
        val response = officialProtobufTiebaApiV11.userLikeFlow(body)
        response.error?.let { error ->
            if (error.error_code != 0) throw Exception("Tieba Error: ${error.error_msg}")
        }
        // 服务端只在响应里给下一页游标；缺失时保留旧游标（下一页会重发同样的值，
        // 而不是把游标退化成页码）。
        val data = response.data_
        val hasMore = data == null || data.hasMore != 0
        val next = data?.let {
            TiebaConcernCursor(
                pageTag = it.pageTag,
                lastRequestUnix = it.requestUnix,
                // 存下来的是“下一次请求”的游标，所以它永远是一次续页。
                loadType = CONCERN_LOAD_TYPE_MORE,
            )
        } ?: cursor
        return ConcernPage(
            topics = TiebaMapper.mapUserLikeResponseToTopics(response),
            hasMore = hasMore,
            nextCursor = next,
        )
    }

    /**
     * 关注流的下一个游标；`null` 表示这一条流到此为止。
     *
     * 三种情况都必须停下，否则 pager 会无限重发同一页：
     * - 服务端明确说 `hasMore = 0`；
     * - 服务端没给 `pageTag`；
     * - 游标没有前进（重放同一个 `(pageTag, requestUnix)` 只会拿到同一页）。
     */
    private fun concernNextCursor(
        page: ConcernPage?,
        requestCursor: TiebaConcernCursor,
    ): String? {
        if (page == null || page.topics.isEmpty()) return null
        if (!page.hasMore) return null
        val next = page.nextCursor ?: return null
        if (next.pageTag.isEmpty()) return null
        if (next == requestCursor) return null
        return next.encode()
    }

    private suspend fun fetchRecommend(page: Int): List<Topic> {
        val request = PersonalizedRequest(
            PersonalizedRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V11
                ),
                load_type = if (page == 1) 1 else 2,
                pn = page,
                // 参考客户端常量块（audit §3.10）：`page_thread_count=11, q_type=1`；
                // 其余零值常量保持 proto3 默认（参考客户端同样发 0）。
                page_thread_count = PERSONALIZED_PAGE_THREAD_COUNT,
                q_type = PERSONALIZED_Q_TYPE,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080,
                app_pos = TiebaProtoBuilder.buildAppPosInfo(),
            )
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V11,
            parameterProvider = tiebaParameterProvider
        )
        val response = officialProtobufTiebaApiV11.personalizedFlow(body)
        response.error?.let { error ->
            if (error.error_code != 0) throw Exception("Tieba Error: ${error.error_msg}")
        }
        return TiebaMapper.mapPersonalizedResponseToTopics(response)
    }
}

/**
 * 关注流游标：`pageTag` 是服务端不透明串，`requestUnix` 必须与它成对回放。
 *
 * 编码成 `tag|unix`（tag 可能为空、可能含 `-`/`=`，但不会含 `|`）；解码失败
 * 时按“刷新”处理，绝不把坏游标当成页码。
 */
internal data class TiebaConcernCursor(
    val pageTag: String,
    val lastRequestUnix: Long,
    val loadType: Int,
) {
    fun encode(): String = "$pageTag$CURSOR_SEPARATOR$lastRequestUnix"

    companion object {
        private const val CURSOR_SEPARATOR = '|'

        /** 刷新态游标：空 tag + 0 unix + `loadType = 1`。 */
        fun refresh(): TiebaConcernCursor = TiebaConcernCursor(
            pageTag = "",
            lastRequestUnix = 0L,
            loadType = CONCERN_LOAD_TYPE_REFRESH,
        )

        /**
         * 解码失败（null / 空 / 缺分隔符 / unix 不是数字）一律按刷新处理，
         * 绝不把坏游标当成页码。成功解码的游标一定是“续页”（`loadType = 2`），
         * 因为只有上一次响应才会给出游标。
         */
        fun decode(raw: String?): TiebaConcernCursor {
            if (raw.isNullOrEmpty()) return refresh()
            val index = raw.lastIndexOf(CURSOR_SEPARATOR)
            if (index < 0) return refresh()
            val unix = raw.substring(index + 1).toLongOrNull() ?: return refresh()
            return TiebaConcernCursor(
                pageTag = raw.substring(0, index),
                lastRequestUnix = unix,
                loadType = CONCERN_LOAD_TYPE_MORE,
            )
        }
    }
}

/** `userLike.followType`：1 = 关注（参考客户端固定值）。 */
private const val CONCERN_FOLLOW_TYPE = 1

/** `userLike.loadType`：1 = 刷新。 */
private const val CONCERN_LOAD_TYPE_REFRESH = 1

/** `userLike.loadType`：2 = 加载更多。 */
private const val CONCERN_LOAD_TYPE_MORE = 2

/** `hotThreadList.tabCode`：参考客户端固定 "all"。 */
private const val HOT_TAB_CODE = "all"

/** `hotThreadList.tabId`：参考客户端固定 "1"。 */
private const val HOT_TAB_ID = "1"

/** `topicList.call_from`：参考客户端固定 "newbang"。 */
private const val TOPIC_CALL_FROM = "newbang"

/** `topicList.list_type`：参考客户端固定 "all"。 */
private const val TOPIC_LIST_TYPE = "all"

/** `topicList.need_tab_list`：参考客户端固定 "0"。 */
private const val TOPIC_NEED_TAB_LIST = "0"

/** `personalized.page_thread_count`：参考客户端固定 11。 */
private const val PERSONALIZED_PAGE_THREAD_COUNT = 11

/** `personalized.q_type`：参考客户端固定 1。 */
private const val PERSONALIZED_Q_TYPE = 1
