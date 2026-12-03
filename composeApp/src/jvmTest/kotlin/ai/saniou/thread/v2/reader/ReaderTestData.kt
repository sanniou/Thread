package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.theme.ThreadSourceV2

/** Deterministic Reader fixtures shared by reducer, smoke and screenshot tests. */
fun readerSource(
    id: String,
    name: String,
    type: ReaderFeedTypeV2 = ReaderFeedTypeV2.Rss,
    lastUpdateLabel: String = "1 小时前",
    accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    selectorConfig: Map<String, String> = emptyMap(),
    autoRefresh: Boolean = true,
    refreshIntervalMs: Long = ReaderDefaultRefreshIntervalMsV2,
    articleCount: Int = 0,
    unreadCount: Int = 0,
): ReaderSourceV2 = ReaderSourceV2(
    id = id,
    name = name,
    url = "https://$id.example/feed.xml",
    type = type,
    description = "关于 $name 的订阅",
    lastUpdateLabel = lastUpdateLabel,
    accent = accent,
    selectorConfig = selectorConfig,
    autoRefresh = autoRefresh,
    refreshIntervalMs = refreshIntervalMs,
    articleCount = articleCount,
    unreadCount = unreadCount,
)

fun readerArticle(
    id: String,
    sourceId: String,
    sourceName: String,
    title: String,
    excerpt: String = "摘要 $id",
    publishedLabel: String = "2 小时前",
    read: Boolean = false,
    bookmarked: Boolean = false,
    accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    link: String = "https://$sourceId.example/articles/$id",
): ReaderArticleV2 = ReaderArticleV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    title = title,
    excerpt = excerpt,
    publishedLabel = publishedLabel,
    read = read,
    bookmarked = bookmarked,
    accent = accent,
    link = link,
)

val readerTestSources: List<ReaderSourceV2> = listOf(
    readerSource("src-tech", "技术与生活", articleCount = 3, unreadCount = 2),
    readerSource(
        "src-design",
        "设计周刊",
        accent = ThreadSourceV2.Discourse,
        articleCount = 2,
        unreadCount = 1,
    ),
    readerSource(
        "src-daily",
        "日常随笔",
        type = ReaderFeedTypeV2.Html,
        articleCount = 1,
        unreadCount = 0,
    ),
)

val readerTestArticles: List<ReaderArticleV2> = listOf(
    readerArticle(
        id = "a1",
        sourceId = "src-tech",
        sourceName = "技术与生活",
        title = "长文阅读的排版实验",
        excerpt = "从行高、字距到留白，重新安排一篇八千字文章的呼吸。",
        bookmarked = true,
    ),
    readerArticle(
        id = "a2",
        sourceId = "src-design",
        sourceName = "设计周刊",
        title = "订阅列表里的信息密度",
        excerpt = "为什么 260dp 的来源列比 320dp 更好扫读。",
        read = true,
        accent = ThreadSourceV2.Discourse,
    ),
    readerArticle(
        id = "a3",
        sourceId = "src-tech",
        sourceName = "技术与生活",
        title = "把刷新按钮放在拇指够得到的地方",
        excerpt = "移动端订阅阅读器的三个交互取舍。",
        publishedLabel = "昨天",
    ),
    readerArticle(
        id = "a4",
        sourceId = "src-daily",
        sourceName = "日常随笔",
        title = "周末的阅读清单",
        excerpt = "五篇没有读完的长文。",
        publishedLabel = "3 天前",
        read = true,
        bookmarked = true,
    ),
    readerArticle(
        id = "a5",
        sourceId = "src-design",
        sourceName = "设计周刊",
        title = "空状态也需要信息层级",
        excerpt = "空状态不是一句「暂无内容」。",
        publishedLabel = "上周",
        accent = ThreadSourceV2.Discourse,
    ),
    readerArticle(
        id = "a6",
        sourceId = "src-tech",
        sourceName = "技术与生活",
        title = "离线阅读的缓存边界",
        excerpt = "缓存多少篇才算够用？",
        publishedLabel = "2 周前",
        read = true,
    ),
)

fun readerPreviewState(): ReaderStateV2 = ReaderStateV2(
    sources = readerTestSources,
    sourcesLoaded = true,
    articles = readerTestArticles,
    totalCount = readerTestArticles.size,
    counts = ReaderFilterCountsV2(
        all = readerTestArticles.size,
        unread = readerTestArticles.count { !it.read },
        bookmarked = readerTestArticles.count { it.bookmarked },
    ),
    phase = ReaderPhaseV2.Ready,
    nextOffset = readerTestArticles.size,
    exhausted = true,
)
