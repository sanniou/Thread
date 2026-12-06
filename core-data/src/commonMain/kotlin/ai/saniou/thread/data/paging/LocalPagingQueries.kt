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

    /**
     * History：类型 chip（`post` / `article` / null=全部）。
     *
     * 类型是唯一的仓库过滤条件（History 没有关键字与标签），所以指纹只有它；
     * 换 chip 的旧令牌必然过期，而不是被当成新过滤的第一页。
     */
    fun history(typeFilter: String?): String = pagingQueryFingerprint(
        "type" to typeFilter?.takeIf { it.isNotBlank() },
    )

    /**
     * 「稍后读」：目前没有任何过滤条件，指纹只绑定 surface 自身。
     *
     * 保留成函数而不是内联字面量，是为了将来加来源 chip 时令牌会自动失效。
     */
    fun readLater(): String = pagingQueryFingerprint()

    /**
     * 我的回复：本机记录，没有任何过滤条件，指纹只绑定 surface 自身。
     *
     * 保留成函数而不是内联字面量，是为了将来加来源 chip 时令牌会自动失效。
     */
    fun myReplies(): String = pagingQueryFingerprint()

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
     * 用户主页的“创作主题”列表：实例 source + 用户 id。
     *
     * 适配器（composeApp）构造令牌时调用它，令牌解码时 [ConnectorPageTokens] 用同一个
     * 函数复核；换个用户或换个 source 的令牌就是过期的。
     */
    fun profileTopics(sourceId: String, userId: String): String = pagingQueryFingerprint(
        "source" to sourceId.trim(),
        "user" to userId.trim(),
    )

    /**
     * 用户动态流：实例 source + 用户 id + tab + connector filter。
     *
     * [tab] 与 [filter] 都是稳定名称（`ProfileTabV2.name` / 连接器的 opaque filter），
     * 因此 Replies 与 Activity、以及 Activity 的两个 chip 之间互不通用令牌。
     */
    fun profileActions(
        sourceId: String,
        userId: String,
        tab: String,
        filter: String?,
    ): String = pagingQueryFingerprint(
        "source" to sourceId.trim(),
        "user" to userId.trim(),
        "tab" to tab.trim(),
        "filter" to filter?.trim()?.takeIf { it.isNotEmpty() },
    )

    /** 关注者/关注列表：实例 source + 用户 id + 列表种类。 */
    fun profileFollowers(
        sourceId: String,
        userId: String,
        kind: String,
    ): String = pagingQueryFingerprint(
        "source" to sourceId.trim(),
        "user" to userId.trim(),
        "kind" to kind.trim(),
    )

    /** 站内信邮箱：实例 source + 文件夹（收件箱/已发送/归档各一枚令牌）。 */
    fun chatPm(sourceId: String, folder: String): String = pagingQueryFingerprint(
        "source" to sourceId.trim(),
        "folder" to folder.trim(),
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
