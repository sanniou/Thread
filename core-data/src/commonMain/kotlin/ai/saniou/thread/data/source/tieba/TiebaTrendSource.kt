package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendPayload
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.forum.Topic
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

    override suspend fun fetchTrendData(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<List<TrendItem>> {
        val page = cursor?.toIntOrNull() ?: 1
        return try {
            val topics = when (tab.id) {
                "tieba_hot" -> fetchHotThread(page)
                "tieba_topic" -> fetchTopicList(page)
                "tieba_concern" -> fetchConcern(page)
                "tieba_recommend" -> fetchRecommend(page)
                else -> emptyList()
            }
            val isTopicHub = tab.id == "tieba_topic"
            Result.success(topics.map { topic ->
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
            })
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
                )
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

    private suspend fun fetchConcern(page: Int): List<Topic> {
        val request = UserLikeRequest(
            UserLikeRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V11
                ),
                pageTag = if (page == 1) "" else page.toString(),
                loadType = if (page == 1) 1 else 2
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
        return TiebaMapper.mapUserLikeResponseToTopics(response)
    }

    private suspend fun fetchRecommend(page: Int): List<Topic> {
        val request = PersonalizedRequest(
            PersonalizedRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(
                    tiebaParameterProvider,
                    ClientVersion.TIEBA_V11
                ),
                load_type = if (page == 1) 1 else 2,
                pn = page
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
