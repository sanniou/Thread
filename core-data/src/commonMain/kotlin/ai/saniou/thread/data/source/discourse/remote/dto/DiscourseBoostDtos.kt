package ai.saniou.thread.data.source.discourse.remote.dto

import ai.saniou.thread.domain.model.forum.PostBoost
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One `discourse-boosts` row.
 *
 * Shape comes from the reference client's `Boost.fromJson`
 * (`CFluxDo/lib/models/topic.dart:1495-1553`) and `BoostUser.fromJson` (`:1556-1590`):
 * `{id, cooked, user{id,username,name,avatar_template}, can_delete, can_flag,
 * user_flag_status, available_flags}`.
 *
 * [id] is nullable on purpose: the plugin's write endpoints are documented to answer either a
 * full `Boost` or just `{success:"OK"}`. A strict non-null `id` would turn "accepted, body
 * omitted" into a decode failure, which is a different fact from "rejected".
 */
@Serializable
data class DiscourseBoostDto(
    val id: Long? = null,
    val cooked: String = "",
    val user: DiscourseBoostUserDto? = null,
    @SerialName("can_delete")
    val canDelete: Boolean = false,
    @SerialName("can_flag")
    val canFlag: Boolean = false,
    /** `null` means the server did not report it; it is not "not flagged". */
    @SerialName("user_flag_status")
    val userFlagStatus: Int? = null,
    @SerialName("available_flags")
    val availableFlags: List<String>? = null,
    /** Present only on the `{success:"OK"}` acknowledgement shape. */
    val success: String? = null,
    /** Post the boost belongs to; carried by `boosts-given` rows, absent on a bare boost. */
    @SerialName("post_id")
    val postId: Long? = null,
    /** `boosts-given` rows wrap the target post instead of carrying a flat `post_id`. */
    val post: DiscourseBoostPostDto? = null,
    /** Present on `boosts-given` rows; the per-post boost list omits it. */
    @SerialName("created_at")
    val createdAt: String? = null,
)

/** Author slot of a boost (`BoostUser` in the reference client). */
@Serializable
data class DiscourseBoostUserDto(
    val id: Long? = null,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
)

/** The target post summary `boosts-given` returns per row. */
@Serializable
data class DiscourseBoostPostDto(
    val id: Long? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("topic_title")
    val topicTitle: String? = null,
    val excerpt: String? = null,
    /**
     * 完整帖子链接 `/t/slug/{topic_id}/{post_number}`。
     *
     * `boosts-given` 的序列化器**不含** `post_number`，参考客户端就是从这段 URL 的
     * 尾段解析楼层号的（`CFluxDo/lib/models/user_action.dart:155-165`）。`null` 时
     * 调用方不得猜楼层号。
     */
    val url: String? = null,
)

/**
 * `GET /discourse-boosts/users/{username}/boosts-given.json`.
 *
 * The reference client reads `json['boosts']` only (`CFluxDo/lib/models/user_action.dart:182-193`),
 * so an absent key is an empty page rather than a decode failure.
 */
@Serializable
data class DiscourseUserBoostsResponse(
    val boosts: List<DiscourseBoostDto> = emptyList(),
)

/**
 * `Boost` payload -> domain [PostBoost].
 *
 * Every field is taken from the server; nothing is derived. [fallbackAuthor] is only used by
 * `boosts-given`, whose route already names the author in the path — the reference client's
 * `UserBoost` row carries no `user` slot at all (`CFluxDo/lib/models/user_action.dart:135-180`).
 */
internal fun DiscourseBoostDto.toDomainBoost(
    baseUrl: String,
    fallbackAuthor: String? = null,
): PostBoost = toDomainBoostOrNull(baseUrl, fallbackAuthor)
    // Without an id or an author there is no boost to show: guessing one would put a row in the
    // reader that the server never sent.
    ?: throw IllegalStateException("服务器未返回完整的 Boost（id 与作者）")

/**
 * [toDomainBoost] for read paths that must not fail the whole page over one bad row.
 *
 * Returns `null` when the row has no id or no author: such a boost cannot be addressed
 * (no delete/flag target) and cannot serve as a cursor.
 */
internal fun DiscourseBoostDto.toDomainBoostOrNull(
    baseUrl: String,
    fallbackAuthor: String? = null,
): PostBoost? {
    val id = id ?: return null
    val author = user
    val authorId = author?.username?.takeIf(String::isNotBlank)
        ?: fallbackAuthor?.takeIf(String::isNotBlank)
        ?: return null
    return PostBoost(
        id = id.toString(),
        cooked = cooked,
        authorId = authorId,
        authorName = author?.name?.takeIf(String::isNotBlank) ?: authorId,
        authorAvatarUrl = author?.avatarTemplate
            ?.takeIf(String::isNotBlank)
            ?.replace("{size}", "48")
            ?.resolveDiscourseUrl(baseUrl),
        canDelete = canDelete,
        canFlag = canFlag,
        userFlagStatus = userFlagStatus,
        createdAt = createdAt?.parseDiscourseInstant(),
    )
}
