package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * 本地 keyset 的位置：**最后一行**的排序键 + id 决胜列。
 *
 * 为什么要多列 [sortKeys]：Inbox 的稳定顺序是
 * `priority DESC, occurredAt DESC, id ASC`，只带一个时间戳会漏掉优先级列，
 * 让不同优先级的行在翻页边界互相插队。Library / Reader 只用一列。
 */
data class LocalKeysetCursor(
    val sortKeys: List<Long>,
    val id: String,
) {
    init {
        require(sortKeys.isNotEmpty()) { "A keyset cursor needs at least one sort key" }
        require(id.isNotBlank()) { "A keyset cursor needs a non-blank id" }
    }

    constructor(sortKey: Long, id: String) : this(listOf(sortKey), id)
}

/** 本地（SQLDelight 数据库）表面的 source 标识；与注册表里的家族键一致。 */
const val LOCAL_PAGING_SOURCE: String = "local"

/**
 * LOCAL_KEYSET 表面的令牌助手。
 *
 * 令牌语义：载荷 `keys`/`id` 是**已经读过的那一行**的位置，`PageAnchor.After`
 * 交给 SQL 的是它的“严格之后”谓词（列的升降向由表面自己的稳定顺序决定）：
 *
 * ```sql
 * WHERE k1 < :k1 OR (k1 = :k1 AND k2 < :k2)
 *    OR (k1 = :k1 AND k2 = :k2 AND id > :id)
 * ORDER BY k1 DESC, k2 DESC, id ASC LIMIT :limit
 * ```
 *
 * 行在两次翻页之间被插入或删除时，keyset 仍然从同一位置继续，不会像
 * `LIMIT/OFFSET` 那样跳过或重复存活行。
 *
 * 只支持向前翻页：`previous` 恒为 null，`PageAnchor.Before`/`Index` 被拒绝
 * （本地表面没有跳页，伪造一个反向游标只会得到错误的页）。这一点在契约里
 * 是明确的非目标，不是遗漏。
 *
 * 查询指纹来自调用方 [PageRequest.queryFingerprint]，并与本类构造时的
 * [query] 比对：不一致就是过期令牌（[StalePageToken]），表面应重新开始。
 */
internal class LocalKeysetTokens(
    private val surface: String,
    private val query: String,
) {
    private val profile = PagingProfileRegistry.pagingProfile(LOCAL_PAGING_SOURCE, surface)

    init {
        check(profile.kind == PagingKind.LOCAL_KEYSET) {
            "Surface '$surface' of '$LOCAL_PAGING_SOURCE' is not a local keyset surface"
        }
    }

    /**
     * 把 [request] 解析成游标：`Start` → null，`After` → 解码后的位置。
     *
     * @throws StalePageToken 请求的查询指纹与本地实际查询不一致
     * @throws InvalidPageToken 锚点令牌不合法
     * @throws IllegalArgumentException 使用了不支持的方向/跳页锚点
     */
    fun cursorOf(request: PageRequest): LocalKeysetCursor? {
        if (request.queryFingerprint != query) {
            throw StalePageToken(
                "Page request fingerprint \"${request.queryFingerprint}\" does not describe " +
                    "the local \"$surface\" query \"$query\""
            )
        }
        return when (val anchor = request.anchor) {
            PageAnchor.Start -> null
            is PageAnchor.After -> decode(anchor.token)
            is PageAnchor.Before -> throw IllegalArgumentException(
                "Local surface '$surface' is forward-only; Before anchors are not supported"
            )

            is PageAnchor.Index -> throw IllegalArgumentException(
                "Local surface '$surface' has no jump; Index anchors are not supported"
            )
        }
    }

    /** 编解码令牌（source 私有载荷只含排序键与 id 决胜列）。 */
    fun encode(cursor: LocalKeysetCursor): PageToken = PageToken(
        PageTokenCodec.encode(
            source = LOCAL_PAGING_SOURCE,
            surface = surface,
            query = query,
            kind = PagingKind.LOCAL_KEYSET,
            payload = buildJsonObject {
                putJsonArray("keys") { cursor.sortKeys.forEach { add(it) } }
                put("id", cursor.id)
            },
        )
    )

    /**
     * 解出令牌里的位置。
     *
     * @throws InvalidPageToken 形状/来源/表面/kind 不合法或缺少 `keys`/`id`
     * @throws StalePageToken 令牌属于另一个查询
     */
    fun decode(token: PageToken): LocalKeysetCursor {
        val envelope = PageTokenCodec.decode(
            raw = token.value,
            expectedSource = LOCAL_PAGING_SOURCE,
            expectedSurface = surface,
            expectedQuery = query,
        )
        if (envelope.kind != PagingKind.LOCAL_KEYSET) {
            throw InvalidPageToken(
                "Page token kind '${envelope.kind}' is not ${PagingKind.LOCAL_KEYSET}"
            )
        }
        val payload = envelope.payload
            ?: throw InvalidPageToken("Page token payload is missing")
        val keys = payload["keys"] as? JsonArray
            ?: throw InvalidPageToken("Page token payload is missing 'keys'")
        if (keys.isEmpty()) {
            throw InvalidPageToken("Page token 'keys' must not be empty")
        }
        val sortKeys = keys.map { element ->
            try {
                element.jsonPrimitive.longOrNull
            } catch (e: Exception) {
                null
            } ?: throw InvalidPageToken("Page token 'keys' must be integers")
        }
        val id = try {
            payload["id"]?.jsonPrimitive?.contentOrNull
        } catch (e: Exception) {
            null
        }?.takeIf { it.isNotBlank() }
            ?: throw InvalidPageToken("Page token payload is missing 'id'")
        return LocalKeysetCursor(sortKeys = sortKeys, id = id)
    }

    /**
     * 用已取到的行组装一页结果。
     *
     * [nextToken] 只能由调用方在 `limit + 1` 证明还有下一行之后给出：
     * 满页不是证据，恰好一满页的最后一页不会凭空产生令牌。
     * `previous` 恒为 null——本地表面是仅向前的，伪造反向游标就是撒谎；
     * `hasMore` 严格等于 `nextToken != null`，两个字段不会互相矛盾。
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
