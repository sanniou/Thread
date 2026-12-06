package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.theme.ThreadSourceV2

internal val searchFixtureSources = listOf(
    SearchSourceV2("nmb", "A岛", ThreadSourceV2.Nmbxd, supportsSuggestions = true),
    SearchSourceV2("discourse", "Discourse", ThreadSourceV2.Discourse),
)

internal fun searchTopic(
    id: String,
    sourceId: String = "nmb",
    sourceName: String = "A岛",
    title: String = "主题 $id",
    excerpt: String = "主题摘要 $id",
    authorName: String = "作者$id",
    replyCount: Long = 3,
    timeLabel: String = "1 小时前",
    channelName: String = "综合版",
): SearchTopicV2 = SearchTopicV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    title = title,
    excerpt = excerpt,
    authorName = authorName,
    replyCount = replyCount,
    channelName = channelName,
    timeLabel = timeLabel,
    link = "https://example.com/t/$id",
    accent = if (sourceId == "nmb") ThreadSourceV2.Nmbxd else ThreadSourceV2.Discourse,
)

internal fun searchPost(
    id: String,
    topicId: String = "t1",
    sourceId: String = "nmb",
    sourceName: String = "A岛",
    excerpt: String = "回复内容 $id",
    authorName: String = "回复者$id",
    excerptMarkup: String? = null,
): SearchPostV2 = SearchPostV2(
    id = id,
    topicId = topicId,
    sourceId = sourceId,
    sourceName = sourceName,
    topicTitle = "主题 $topicId",
    excerpt = excerpt,
    authorName = authorName,
    timeLabel = "2 小时前",
    accent = if (sourceId == "nmb") ThreadSourceV2.Nmbxd else ThreadSourceV2.Discourse,
    excerptMarkup = excerptMarkup,
)

internal fun searchUser(
    id: String,
    sourceId: String = "nmb",
    sourceName: String = "A岛",
    name: String = "用户$id",
): SearchUserV2 = SearchUserV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    name = name,
    accent = if (sourceId == "nmb") ThreadSourceV2.Nmbxd else ThreadSourceV2.Discourse,
)

internal fun searchChannel(
    id: String,
    sourceId: String = "discourse",
    sourceName: String = "Discourse",
    name: String = "板块$id",
    description: String = "板块简介 $id",
): SearchChannelV2 = SearchChannelV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    name = name,
    description = description,
    accent = if (sourceId == "nmb") ThreadSourceV2.Nmbxd else ThreadSourceV2.Discourse,
)

internal fun searchTag(
    tag: String,
    sourceId: String = "discourse",
    sourceName: String = "Discourse",
): SearchTagV2 = SearchTagV2(
    tag = tag,
    sourceId = sourceId,
    sourceName = sourceName,
    accent = if (sourceId == "nmb") ThreadSourceV2.Nmbxd else ThreadSourceV2.Discourse,
)

/** Full fixture used by render/screenshot tests. */
internal fun previewSearchState(
    query: String = "kotlin",
    tab: SearchTabV2 = SearchTabV2.All,
    hasMore: Boolean = true,
): SearchStateV2 = SearchStateV2(
    sources = searchFixtureSources,
    query = query,
    submittedQuery = query,
    tab = tab,
    topics = listOf(
        searchTopic("1", title = "Compose 布局怎么选", excerpt = "最近在写一个三栏工作台"),
        searchTopic("2", title = "Kotlin 协程取消", excerpt = "父作用域取消后子任务如何收尾"),
        searchTopic(
            "3",
            sourceId = "discourse",
            sourceName = "Discourse",
            title = "Search aggregation notes",
            excerpt = "Grouped search endpoint and paging",
        ),
    ),
    posts = listOf(
        searchPost("p1", topicId = "1", excerpt = "窗口 1280 时列表栏保持 320dp"),
        searchPost("p2", topicId = "2", excerpt = "取消是协作式的，需要检查 isActive"),
    ),
    users = listOf(
        searchUser("u1", name = "阿角"),
        searchUser("u2", sourceId = "discourse", sourceName = "Discourse", name = "sam"),
    ),
    channels = listOf(
        searchChannel("c1", name = "开发", description = "客户端开发与工具"),
    ),
    tags = listOf(
        searchTag("compose"),
        searchTag("kotlin"),
        searchTag("search", sourceId = "nmb", sourceName = "A岛"),
    ),
    phase = SearchPhaseV2.Ready,
    hasMore = hasMore,
    recentSearches = listOf("compose", "paging", "discourse search"),
)
