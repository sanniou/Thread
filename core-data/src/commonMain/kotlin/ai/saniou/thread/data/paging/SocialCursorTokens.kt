package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** 社交时间线缓存的 source 家族标识；与 [PagingProfileRegistry] 的家族键一致。 */
const val SOCIAL_PAGING_SOURCE: String = "social"

/**
 * 本地社交缓存的一行位置：稳定时间线顺序 `createdAt DESC, sourceId ASC, id DESC`
 * 上的最后一行的 `(createdAt, sourceId, id)`。
 *
 * `sourceId` 必须进入游标，因为它是排序键的一部分：只带 `(createdAt, id)` 时，
 * 同一时间戳、不同来源的两行会在页边界互相插队或重复。
 */
data class SocialCursorPosition(
    val createdAt: Long,
    val sourceId: String,
    val id: String,
) {
    init {
        require(sourceId.isNotBlank()) { "A social cursor needs a non-blank sourceId" }
        require(id.isNotBlank()) { "A social cursor needs a non-blank id" }
    }
}

/**
 * 社交时间线缓存的 [PagingKind.CURSOR] 令牌助手。
 *
 * 令牌语义：载荷 `createdAt`/`sourceId`/`id` 是**已经读过的最后一行**的位置，
 * `PageAnchor.After` 交给 SQL 的是同一稳定顺序上的严格“之后”谓词：
 *
 * ```sql
 * WHERE createdAt < :createdAt
 *    OR (createdAt = :createdAt AND sourceId > :sourceId)
 *    OR (createdAt = :createdAt AND sourceId = :sourceId AND id < :id)
 * ORDER BY createdAt DESC, sourceId ASC, id DESC LIMIT :limit
 * ```
 *
 * 因此页与页之间插入更新的帖子、或删除已读的帖子，都不会让存活行偏移
 * （`LIMIT/OFFSET` 会跳过或重复存活行）。
 *
 * **两个游标不要混淆**：连接器的 `max_id`/`min_id` 游标只存在于
 * `SocialRepository.refresh` 内部（用于向远端同步更旧/更新的页），
 * UI 令牌永远是这里的本地缓存位置；`max_id` 从不暴露给表现层。
 *
 * 查询指纹来自调用方的 [PageRequest.queryFingerprint]，并与构造时的 [query]
 * 比对：不一致就是过期令牌（[StalePageToken]），表面应从 `Start` 重新开始。
 * 只支持向前（更旧）翻页：`previous` 恒为 null，`Before`/`Index` 被拒绝，
 * 而不是伪造一个反向游标。
 */
internal class SocialCursorTokens(
    private val query: String,
) {
    private val profile = PagingProfileRegistry.pagingProfile(
        SOCIAL_PAGING_SOURCE,
        PagingSurfaces.SOCIAL,
    )

    init {
        check(profile.kind == PagingKind.CURSOR) {
            "Surface '${PagingSurfaces.SOCIAL}' of '$SOCIAL_PAGING_SOURCE' is not a cursor surface"
        }
    }

    /**
     * 把 [request] 解析成缓存位置：`Start` → null，`After` → 解码后的位置。
     *
     * @throws StalePageToken 请求的查询指纹与本地实际查询不一致
     * @throws InvalidPageToken 锚点令牌不合法
     * @throws IllegalArgumentException 使用了不支持的方向/跳页锚点
     */
    fun cursorOf(request: PageRequest): SocialCursorPosition? {
        if (request.queryFingerprint != query) {
            throw StalePageToken(
                "Page request fingerprint '${request.queryFingerprint}' does not describe " +
                    "the social timeline query '$query'"
            )
        }
        return when (val anchor = request.anchor) {
            PageAnchor.Start -> null
            is PageAnchor.After -> decode(anchor.token)
            is PageAnchor.Before -> throw IllegalArgumentException(
                "Social timeline is forward-only; Before anchors are not supported"
            )

            is PageAnchor.Index -> throw IllegalArgumentException(
                "Social timeline has no jump; Index anchors are not supported"
            )
        }
    }

    /** 编解码令牌（source 私有载荷只含稳定顺序上的三个位置列）。 */
    fun encode(position: SocialCursorPosition): PageToken = PageToken(
        PageTokenCodec.encode(
            source = SOCIAL_PAGING_SOURCE,
            surface = PagingSurfaces.SOCIAL,
            query = query,
            kind = PagingKind.CURSOR,
            payload = buildJsonObject {
                put("createdAt", position.createdAt)
                put("sourceId", position.sourceId)
                put("id", position.id)
            },
        )
    )

    /**
     * 解出令牌里的缓存位置。
     *
     * @throws InvalidPageToken 形状/来源/表面/kind 不合法或缺少位置列
     * @throws StalePageToken 令牌属于另一个查询
     */
    fun decode(token: PageToken): SocialCursorPosition {
        val envelope = PageTokenCodec.decode(
            raw = token.value,
            expectedSource = SOCIAL_PAGING_SOURCE,
            expectedSurface = PagingSurfaces.SOCIAL,
            expectedQuery = query,
        )
        if (envelope.kind != PagingKind.CURSOR) {
            throw InvalidPageToken(
                "Page token kind '${envelope.kind}' is not ${PagingKind.CURSOR}"
            )
        }
        val payload = envelope.payload
            ?: throw InvalidPageToken("Page token payload is missing")
        val createdAt = try {
            payload["createdAt"]?.jsonPrimitive?.longOrNull
        } catch (e: Exception) {
            null
        } ?: throw InvalidPageToken("Page token payload is missing 'createdAt'")
        val sourceId = try {
            payload["sourceId"]?.jsonPrimitive?.contentOrNull
        } catch (e: Exception) {
            null
        }?.takeIf { it.isNotBlank() }
            ?: throw InvalidPageToken("Page token payload is missing 'sourceId'")
        val id = try {
            payload["id"]?.jsonPrimitive?.contentOrNull
        } catch (e: Exception) {
            null
        }?.takeIf { it.isNotBlank() }
            ?: throw InvalidPageToken("Page token payload is missing 'id'")
        return SocialCursorPosition(createdAt = createdAt, sourceId = sourceId, id = id)
    }

    /**
     * 用已取到的行组装一页结果。
     *
     * [nextToken] 只能由调用方在 `limit + 1` 证明还有下一行之后给出：
     * 满页不是证据，恰好一满页的最后一页不会凭空产生令牌。
     * `previous` 恒为 null（仅向前的本地时间线）；`hasMore` 严格等于
     * `nextToken != null`，两个字段不会互相矛盾。
     *
     * [totalItems] 来自独立的 count 查询，与条数分开传递。
     */
    fun <T> page(
        items: List<T>,
        nextToken: PageToken?,
        totalItems: Long? = null,
    ): Page<T> = Page(
        items = items,
        next = nextToken,
        previous = null,
        hasMore = nextToken != null,
        totalItems = totalItems,
    )
}
