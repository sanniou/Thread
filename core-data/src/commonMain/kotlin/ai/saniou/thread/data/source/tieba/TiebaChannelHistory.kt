package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.source.ChannelHistoryConnector
import ai.saniou.thread.domain.source.RECENT_FORUM_GROUP_ID
import ai.saniou.thread.domain.source.RECENT_FORUM_GROUP_NAME
import com.huanchengfly.tieba.post.api.models.protos.HistoryForumInfo
import com.huanchengfly.tieba.post.api.models.protos.getHistoryForum.GetHistoryForumRequest
import com.huanchengfly.tieba.post.api.models.protos.getHistoryForum.GetHistoryForumRequestData

/**
 * 最近访问 boards from `c/f/forum/gethistoryforum` (cmd=309601).
 *
 * The endpoint answers with two real lists — `history_forum` (the reader's recent boards)
 * and `this_week_forums` — so the directory can show what the server actually recorded
 * instead of deriving a visit history from Thread's local topic cache. A row without a
 * forum id/name is skipped: an entry with no address cannot be opened.
 */
class TiebaChannelHistory(
    private val protobufApi: OfficialProtobufTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : ChannelHistoryConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    override suspend fun getRecentChannels(): Result<List<Channel>> = runCatching {
        val response = protobufApi.getHistoryForumFlow(
            body = TiebaProtoBuilder.buildProtobufFormBody(
                data = GetHistoryForumRequest(
                    GetHistoryForumRequestData(
                        common = TiebaProtoBuilder.buildCommonRequest(
                            parameterProvider,
                            ClientVersion.TIEBA_V12,
                        ),
                        history = "",
                    ),
                ),
                clientVersion = ClientVersion.TIEBA_V12,
                needSToken = true,
                parameterProvider = parameterProvider,
            ),
        )
        response.error?.let { error ->
            if (error.error_code != 0) {
                throw IllegalStateException(
                    error.error_msg.takeIf(String::isNotBlank)
                        ?: "贴吧最近访问板块加载失败 (${error.error_code})",
                )
            }
        }
        (response.data_?.history_forum.orEmpty() + response.data_?.this_week_forums.orEmpty())
            .mapNotNull { it.toRecentChannel() }
            .distinctBy { it.id }
    }
}

internal fun HistoryForumInfo.toRecentChannel(): Channel? {
    val id = forum_id.takeIf { it > 0L }?.toString() ?: return null
    val name = forum_name.takeIf(String::isNotBlank) ?: return null
    return Channel(
        id = id,
        name = name,
        displayName = null,
        description = "",
        descriptionText = null,
        groupId = RECENT_FORUM_GROUP_ID,
        groupName = RECENT_FORUM_GROUP_NAME,
        sourceName = TiebaMapper.SOURCE_NAME,
        sort = null,
        tag = null,
        topicCount = null,
        postCount = null,
        autoDelete = null,
        logoUrl = avatar.takeIf(String::isNotBlank)?.let(::tiebaPortraitUrl),
        // The payload does not say whether the reader follows the board; the catalog's
        // own follow flag stays the only source of truth, so this is left unknown.
        isFollowed = null,
        canCreateTopic = null,
        sourceId = TiebaMapper.SOURCE_ID,
    )
}
