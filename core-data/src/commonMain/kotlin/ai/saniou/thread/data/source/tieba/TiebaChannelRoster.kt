package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelRosterConnector
import ai.saniou.thread.domain.source.ChannelRosterMember
import com.huanchengfly.tieba.post.api.models.protos.getBawuInfo.GetBawuInfoRequest
import com.huanchengfly.tieba.post.api.models.protos.getBawuInfo.GetBawuInfoRequestData
import com.huanchengfly.tieba.post.api.models.protos.getBawuInfo.GetBawuInfoResponse

/**
 * The forum's real staff roster (吧主 / 小吧主 / 图片小编 / 语音小编 …) through `getBawuInfo`
 * (cmd=301007, V12 client, `common`, `needSToken=true` — same shape as the reference client's
 * `MixedTiebaApiImpl.getBawuInfoFlow`).
 *
 * The response groups members by the server's own role name, so this service never maps a
 * role id to a guessed label: the role name printed is the one the server sent. A forum without
 * a bawu team answers with an empty list, not an error.
 */
class TiebaChannelRoster(
    private val protobufApi: OfficialProtobufTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : ChannelRosterConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    override suspend fun getRoster(channelId: String): Result<ChannelRoster> = runCatching {
        val forumId = channelId.toLongOrNull()
            ?: throw IllegalArgumentException("无效的贴吧 ID: $channelId")
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = GetBawuInfoRequest(
                GetBawuInfoRequestData(
                    forum_id = forumId,
                    common = TiebaProtoBuilder.buildCommonRequest(
                        parameterProvider,
                        ClientVersion.TIEBA_V12,
                    ),
                ),
            ),
            clientVersion = ClientVersion.TIEBA_V12,
            needSToken = true,
            parameterProvider = parameterProvider,
        )
        val response = protobufApi.getBawuInfoFlow(body)
        response.ensureOk()
        response.toChannelRoster()
    }

    private fun GetBawuInfoResponse.ensureOk() {
        val error = error ?: return
        if (error.error_code != 0) {
            throw IllegalStateException(
                error.error_msg.takeIf(String::isNotBlank)
                    ?: "读取吧务失败 (${error.error_code})",
            )
        }
    }
}

internal fun GetBawuInfoResponse.toChannelRoster(): ChannelRoster {
    val team = data_?.bawu_team_info
    val members = team?.bawu_team_list.orEmpty().flatMap { role ->
        val roleName = role.role_name.takeIf(String::isNotBlank) ?: "吧务"
        role.role_info.mapNotNull { info ->
            val userId = info.user_id.takeIf { it > 0L }?.toString() ?: return@mapNotNull null
            val name = info.name_show.takeIf(String::isNotBlank)
                ?: info.user_name.takeIf(String::isNotBlank)
                ?: "贴吧用户"
            ChannelRosterMember(
                userId = userId,
                name = name,
                roleName = roleName,
                avatarUrl = info.portrait.takeIf(String::isNotBlank)?.let(::tiebaPortraitUrl),
                level = info.user_level.takeIf { it > 0 },
                levelName = info.level_name.takeIf(String::isNotBlank),
            )
        }
    }.distinctBy { "${it.roleName}:${it.userId}" }
    return ChannelRoster(
        members = members,
        totalStaff = team?.total_num?.takeIf { it > 0 } ?: members.size.takeIf { it > 0 },
    )
}
