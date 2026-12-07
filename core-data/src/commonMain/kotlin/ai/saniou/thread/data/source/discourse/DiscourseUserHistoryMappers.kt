package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBoostDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePendingPostDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserReactionDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserSolvedPostDto
import ai.saniou.thread.data.source.discourse.remote.dto.parseDiscourseInstant
import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.domain.model.user.PendingPost
import ai.saniou.thread.domain.model.user.UserActionItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlin.time.Instant

/**
 * Row mappers for the plugin slices and the moderation queue.
 *
 * Split from `DiscourseUserHistoryReader` so the reader holds only paging/HTTP and each mapping
 * rule (which fields the payload really carries) sits beside its explanation.
 */

private val historyJson = Json { ignoreUnknownKeys = true }

internal fun reactionRows(body: kotlinx.serialization.json.JsonElement): List<DiscourseUserReactionDto> {
    val array: JsonArray = when (body) {
        is JsonArray -> body
        is JsonObject -> body["reactions"]?.jsonArray
            ?: body["posts"]?.jsonArray
            ?: JsonArray(emptyList())

        else -> JsonArray(emptyList())
    }
    return array.mapNotNull { element ->
        runCatching { historyJson.decodeFromJsonElement(DiscourseUserReactionDto.serializer(), element) }
            .getOrNull()
    }
}

/**
 * `boosts-given` 行 -> 动态行。
 *
 * `post_number` 不在该序列化器里，只能从 `post.url` 的尾段取；取不到就是 `null`，
 * 行里不显示楼层号（[UserActionItem.postNumber] 用 0 表示"未知"，而不是 1）。
 */
internal fun DiscourseBoostDto.toActionItem(
    baseUrl: String,
    username: String,
): UserActionItem? {
    val id = id ?: return null
    val target = post
    val topicId = target?.topicId ?: return null
    val postNumber = target.url?.let { postNumberFromUrl(it) }
    return UserActionItem(
        kind = id.toString(),
        topicId = topicId.toString(),
        postNumber = postNumber ?: 0,
        postId = (postId ?: target.id)?.toString(),
        title = target.topicTitle?.takeIf { it.isNotBlank() } ?: "主题 #$topicId",
        excerpt = cooked.plainTextExcerpt(),
        username = username,
        name = null,
        avatar = null,
        createdAt = createdAt.parseDiscourseInstant() ?: Instant.fromEpochMilliseconds(0L),
        url = target.url?.resolveDiscourseUrl(baseUrl)
            ?: "$baseUrl/t/$topicId".resolveDiscourseUrl(baseUrl),
        actionLabel = "Boost",
    )
}

/** `post.url` is `/t/{slug}/{topic}/{post}`; the last segment is the floor number. */
private fun postNumberFromUrl(url: String): Int? =
    url.substringBefore('?').trimEnd('/').substringAfterLast('/').toIntOrNull()

/** Boost 正文是服务端渲染好的 HTML；列表只放一行纯文本。 */
private fun String.plainTextExcerpt(): String = replace(Regex("<[^>]+>"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()

internal fun DiscourseUserReactionDto.toActionItem(
    baseUrl: String,
    username: String,
): UserActionItem? {
    val topicId = post?.topicId ?: return null
    val reactionLabel = reaction?.reactionValue?.takeIf { it.isNotBlank() }
    val title = post.topicTitle?.takeIf { it.isNotBlank() } ?: "主题 #$topicId"
    // 0 = the payload did not say. Claiming 1 pointed the row at the OP; the boost mapper
    // next door already uses this sentinel.
    val postNumber = post.postNumber ?: 0
    return UserActionItem(
        kind = id.toString(),
        topicId = topicId.toString(),
        postNumber = postNumber,
        postId = postId?.toString(),
        title = title,
        excerpt = listOfNotNull(reactionLabel, post.excerpt?.takeIf { it.isNotBlank() })
            .joinToString(" · "),
        username = username,
        name = null,
        avatar = null,
        slug = post.slug.orEmpty(),
        createdAt = createdAt.parseDiscourseInstant() ?: Instant.fromEpochMilliseconds(0L),
        url = listOfNotNull(
            "$baseUrl/t/${post.slug.orEmpty()}/$topicId".resolveDiscourseUrl(baseUrl),
            postNumber.takeIf { it > 0 }?.toString(),
        ).joinToString("/"),
        // The payload names the reaction; the row shows that instead of the post-number guess.
        actionLabel = reactionLabel,
    )
}

internal fun DiscourseUserSolvedPostDto.toActionItem(
    baseUrl: String,
    username: String,
): UserActionItem? {
    val topic = topicId ?: return null
    val postNumber = postNumber ?: 0
    return UserActionItem(
        kind = postId?.toString() ?: "$topic:$postNumber",
        topicId = topic.toString(),
        postNumber = postNumber,
        postId = postId?.toString(),
        title = topicTitle?.takeIf { it.isNotBlank() } ?: "主题 #$topic",
        excerpt = excerpt.orEmpty(),
        username = username,
        name = null,
        avatar = null,
        slug = slug.orEmpty(),
        createdAt = createdAt.parseDiscourseInstant() ?: Instant.fromEpochMilliseconds(0L),
        url = "$baseUrl/t/${slug.orEmpty()}/$topic/$postNumber".resolveDiscourseUrl(baseUrl),
        // The endpoint's own name for the row: this is an accepted answer, not a reply.
        actionLabel = "已解决",
    )
}

internal fun DiscoursePendingPostDto.toDomain(): PendingPost? {
    val reviewableId = id ?: return null
    return PendingPost(
        id = reviewableId.toString(),
        raw = rawText ?: raw.orEmpty(),
        title = title?.takeIf { it.isNotBlank() },
        topicId = topicId?.toString(),
        categoryId = categoryId?.toString(),
        createdAt = createdAt.parseDiscourseInstant(),
    )
}
