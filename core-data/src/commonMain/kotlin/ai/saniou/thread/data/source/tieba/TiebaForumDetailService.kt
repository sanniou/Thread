package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumMember
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.source.ForumDetailConnector
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailRequest
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailRequestData
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailResponse
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoRequest
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoRequestData
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoResponseData
import kotlin.time.Instant

/**
 * Read-only forum detail (吧资料) through official protobuf endpoints.
 *
 * Uses `getforumdetail` (cmd=303021) for forum profile + hot threads and
 * `getLevelInfo` (cmd=301005) for the signed-in user's level. The level request is
 * best-effort: a failing or unauthenticated level response must not hide the
 * public forum profile. No bawu/admin actions are exposed here.
 */
class TiebaForumDetailService(
    private val protobufApi: OfficialProtobufTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : ForumDetailConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    override suspend fun getForumDetail(channelId: String): Result<ForumDetail> = runCatching {
        val forumId = channelId.toLongOrNull()
            ?: throw IllegalArgumentException("Invalid tieba forumId: $channelId")
        val request = GetForumDetailRequest(
            GetForumDetailRequestData(
                forum_id = forumId,
                common = TiebaProtoBuilder.buildCommonRequest(
                    parameterProvider,
                    ClientVersion.TIEBA_V12,
                ),
            ),
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = parameterProvider,
        )
        val response = protobufApi.getForumDetailFlow(body)
        ensureOk(response)
        val level = loadLevelOrNull(forumId)
        mapGetForumDetailResponse(response, level, channelId)
    }

    private suspend fun loadLevelOrNull(forumId: Long): GetLevelInfoResponseData? = runCatching {
        val request = GetLevelInfoRequest(
            GetLevelInfoRequestData(
                forum_id = forumId,
                common = TiebaProtoBuilder.buildCommonRequest(
                    parameterProvider,
                    ClientVersion.TIEBA_V12,
                ),
            ),
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = parameterProvider,
        )
        val response = protobufApi.getLevelInfoFlow(body)
        val error = response.error
        if (error != null && error.error_code != 0) null else response.data_
    }.getOrNull()

    private fun ensureOk(response: GetForumDetailResponse) {
        response.error?.let { error ->
            if (error.error_code != 0) {
                throw IllegalStateException(
                    error.error_msg.takeIf(String::isNotBlank)
                        ?: "贴吧吧资料加载失败 (${error.error_code})",
                )
            }
        }
    }
}

/**
 * Pure mapper for the two detail payloads. [level] may be null (not logged in or
 * level endpoint failed); every other field falls back to empty/null.
 */
internal fun mapGetForumDetailResponse(
    response: GetForumDetailResponse,
    level: GetLevelInfoResponseData?,
    channelId: String,
): ForumDetail {
    val data = response.data_
    val info = data?.forum_info
    val name = info?.forum_name?.takeIf(String::isNotBlank) ?: channelId
    val intro = buildString {
        val slogan = info?.slogan.orEmpty()
        if (slogan.isNotBlank()) append(slogan)
        info?.content.orEmpty().forEach { content ->
            val text = content.text.takeIf(String::isNotBlank) ?: return@forEach
            if (isNotEmpty()) append('\n')
            append(text)
        }
    }.trim().takeIf(String::isNotBlank)
    return ForumDetail(
        channelId = channelId,
        forumName = name,
        // Tieba only exposes one forum name; keep displayName for sources that differ.
        displayName = null,
        avatarUrl = info?.avatar_origin?.takeIf(String::isNotBlank)
            ?: info?.avatar?.takeIf(String::isNotBlank),
        intro = intro,
        memberCount = info?.member_count?.takeIf { it > 0 }?.toLong(),
        threadCount = info?.thread_count?.takeIf { it > 0 }?.toLong(),
        postCount = null,
        isFollowed = (info?.is_like == 1) || (level?.is_like == 1),
        level = level?.user_level?.takeIf { it > 0 },
        levelName = level?.level_name?.takeIf(String::isNotBlank),
        members = data?.forum_member?.member_list.orEmpty().mapNotNull { user ->
            val userId = user.id.takeIf { it > 0L }?.toString() ?: return@mapNotNull null
            ForumMember(
                userId = userId,
                name = user.nameShow.takeIf(String::isNotBlank)
                    ?: user.name.takeIf(String::isNotBlank)
                    ?: "贴吧用户",
                avatarUrl = user.portrait.takeIf(String::isNotBlank)?.let(::tiebaPortraitUrl),
                level = user.level_id.takeIf { it > 0 },
            )
        },
        threads = data?.thread_list.orEmpty().map { thread ->
            mapSimpleThreadInfoToTopic(
                tid = thread.tid.toString(),
                title = thread.title,
                abstractText = thread._abstract.mapNotNull { it.text.takeIf(String::isNotBlank) }
                    .joinToString("\n"),
                replyCount = thread.reply_num.toLong(),
                forumId = channelId,
                forumName = name,
                // `SimpleThreadInfo` only carries last-activity time. Presenting it as creation
                // made a 2015 thread replied to a minute ago read「1 分钟前」.
                createdAtEpochSec = 0,
                createdAtKnown = false,
                lastActivityEpochSec = thread.last_time_int.toLong().takeIf { it > 0 },
            )
        },
    )
}

/**
 * Related/hot thread with only title + abstract available. Used by forum detail
 * and by topic hubs, which do not carry thread author names.
 */
internal fun mapSimpleThreadInfoToTopic(
    tid: String,
    title: String,
    abstractText: String,
    replyCount: Long,
    forumId: String,
    forumName: String,
    createdAtEpochSec: Long,
    authorId: String = "0",
    /** The only time this payload carries: last activity, never creation. */
    lastActivityEpochSec: Long? = null,
    createdAtKnown: Boolean = createdAtEpochSec > 0,
): Topic {
    val body = abstractText.ifBlank { title }
    return Topic(
        id = tid,
        channelId = forumId,
        channelName = forumName,
        title = title.takeIf(String::isNotBlank),
        content = body,
        summary = body.takeIf(String::isNotBlank),
        author = Author(
            id = authorId,
            name = "贴吧用户",
            avatar = null,
            sourceName = TiebaMapper.SOURCE_NAME,
        ),
        createdAt = Instant.fromEpochSeconds(createdAtEpochSec.coerceAtLeast(0)),
        createdAtKnown = createdAtKnown,
        lastReplyAt = lastActivityEpochSec,
        commentCount = replyCount.coerceAtLeast(0),
        sourceId = TiebaMapper.SOURCE_ID,
        sourceName = TiebaMapper.SOURCE_NAME,
        sourceUrl = "https://tieba.baidu.com/p/$tid",
    )
}

internal fun tiebaPortraitUrl(portrait: String): String =
    if (portrait.startsWith("http")) portrait
    else "https://tb.himg.baidu.com/sys/portrait/item/$portrait"
