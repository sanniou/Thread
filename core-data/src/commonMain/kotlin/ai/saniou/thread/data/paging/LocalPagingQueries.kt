package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.model.inbox.InboxFilter

/**
 * 本地 keyset 表面的规范查询指纹。
 *
 * 令牌绑定查询：同一组过滤条件必须得到同一个指纹，否则 [LocalKeysetTokens]
 * 会把令牌判为过期。适配器（composeApp）和仓库实现（core-data）都调用这里的函数，
 * 指纹只在一个地方定义——两边各写一份是令牌契约最容易被改坏的写法。
 *
 * 只把真正影响分页结果/顺序的输入折进指纹：关键字、标签集合、类型、
 * 未读/来源/种类/免打扰、搜索词、已读/收藏标记。
 */
object LocalPagingQueries {

    /** Library：关键字 + 标签集合 + 收藏类型。标签顺序不影响结果，先规范化。 */
    fun library(
        keyword: String?,
        tags: List<String>?,
        type: String?,
    ): String = pagingQueryFingerprint(
        "keyword" to keyword?.trim()?.takeIf { it.isNotEmpty() },
        "tags" to tags.orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted(),
        "type" to type?.takeIf { it.isNotBlank() },
    )

    /** Inbox：四个筛选 chip 映射出的仓库过滤条件。 */
    fun inbox(filter: InboxFilter): String = pagingQueryFingerprint(
        "unread" to filter.unreadOnly,
        "source" to filter.sourceId?.takeIf { it.isNotBlank() },
        "kind" to filter.kind?.name,
        "system" to filter.systemOnly,
        "muted" to filter.includeMuted,
        "query" to filter.query.trim(),
    )

    /** Reader：订阅源 + 搜索词 + 已读/收藏筛选。 */
    fun reader(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): String = pagingQueryFingerprint(
        "source" to feedSourceId?.takeIf { it.isNotBlank() },
        "query" to query.trim(),
        "read" to isRead,
        "bookmarked" to isBookmarked,
    )

    /**
     * Social 时间线：选中的来源（null = 全部已启用来源）+ 去除首尾空白的搜索词。
     *
     * `sourceId == null` 与空白搜索词产生 `all`；因此“全部来源”的令牌不会被某个
     * 单来源查询接受。适配器传选中的来源 id，仓库传同一个来源 id，两边必须逐字节一致。
     */
    fun social(sourceId: String?, query: String): String = pagingQueryFingerprint(
        "source" to sourceId?.takeIf { it.isNotBlank() },
        "query" to query.trim(),
    )
}
