package ai.saniou.thread.v2.article

import ai.saniou.coreui.v2.theme.ThreadSourceV2

/** Deterministic article fixtures shared by reducer, page and screenshot tests. */
internal fun testArticleBlocks(): List<ArticleBlockV2> = listOf(
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Paragraph,
        text = "阅读应该慢下来。信息流把每一段文字压成一行摘要，长文因此失去结构。",
    ),
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Heading,
        text = "为什么保留长文",
        level = 2,
    ),
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Paragraph,
        text = "段落是读者和作者之间的节奏约定，标题负责分层，引用负责停顿。",
    ),
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Quote,
        text = "排版不是装饰，而是阅读速度的控制。",
    ),
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Bullet,
        text = "保留段落层级",
        marker = "• ",
    ),
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Numbered,
        text = "先读标题，再决定是否深入",
        marker = "1. ",
    ),
    ArticleBlockV2(
        kind = ArticleBlockKindV2.Code,
        text = "val measure = 720.dp",
    ),
)

internal fun testArticleV2(
    id: String = "a1",
    title: String = "Slow reading in a fast feed",
    sourceId: String = "feed",
    sourceName: String = "订阅",
    author: String? = "Ada",
    publishedLabel: String = "2 小时前",
    readingMinutes: Int = 4,
    excerpt: String = "阅读应该慢下来。",
    blocks: List<ArticleBlockV2> = testArticleBlocks(),
    link: String = "https://example.test/articles/$id",
    imageUrl: String? = "https://example.test/hero-$id.jpg",
    accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    bookmarked: Boolean = false,
    read: Boolean = false,
): ArticleV2 = ArticleV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    title = title,
    author = author,
    publishedLabel = publishedLabel,
    readingMinutes = readingMinutes,
    excerpt = excerpt,
    blocks = blocks,
    link = link,
    imageUrl = imageUrl,
    accent = accent,
    bookmarked = bookmarked,
    read = read,
)

internal fun testArticleSummary(
    id: String,
    title: String = "相关文章 $id",
    sourceId: String = "feed",
    sourceName: String = "订阅",
): ArticleSummaryV2 = ArticleSummaryV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    title = title,
    meta = "$sourceName · 昨天",
    accent = ThreadSourceV2.Feed,
)

internal fun testReadyArticleState(
    article: ArticleV2 = testArticleV2(),
    related: List<ArticleSummaryV2> = listOf(
        testArticleSummary("a2"),
        testArticleSummary("a3"),
    ),
    bookmarked: Boolean = false,
    read: Boolean = true,
): ArticleStateV2 = ArticleStateV2(
    articleId = article.id,
    article = article,
    phase = ArticlePhaseV2.Ready,
    bookmarked = bookmarked,
    confirmedBookmarked = bookmarked,
    read = read,
    readReported = true,
    related = related,
)

/**
 * In-memory port. Defaults model a successfully opened article; failures are
 * opt-in so each test names the one behavior it exercises.
 */
internal class FakeArticleDependencies(
    private val article: ArticleV2? = testArticleV2(),
    private val related: List<ArticleSummaryV2> = listOf(
        testArticleSummary("a2"),
        testArticleSummary("a3"),
    ),
    private val loadFailure: Throwable? = null,
    private val relatedFailure: Throwable? = null,
    private val bookmarkFailure: Throwable? = null,
    private val readFailure: Throwable? = null,
) : ArticleDependenciesV2 {
    var loadCalls: Int = 0
        private set
    val readCalls = mutableListOf<Pair<String, Boolean>>()
    val bookmarkCalls = mutableListOf<Pair<String, Boolean>>()
    val openedLinks = mutableListOf<String>()
    val sharedLinks = mutableListOf<Pair<String, String>>()
    val copiedLinks = mutableListOf<String>()

    /** Platform failures the store must report instead of claiming success. */
    var openFailure: Throwable? = null
    var shareFailure: Throwable? = null
    var copyFailure: Throwable? = null
    var lastRelatedLimit: Int = -1
        private set

    override suspend fun load(articleId: String): Result<ArticleV2> {
        loadCalls += 1
        loadFailure?.let { return Result.failure(it) }
        val value = article ?: return Result.failure(NoSuchElementException("文章不存在"))
        // A port fake returns the article addressed by the request, like the repository.
        return Result.success(if (value.id == articleId) value else value.copy(id = articleId))
    }

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> {
        bookmarkCalls += articleId to bookmarked
        bookmarkFailure?.let { return Result.failure(it) }
        return Result.success(Unit)
    }

    override suspend fun setRead(articleId: String, read: Boolean): Result<Unit> {
        readCalls += articleId to read
        readFailure?.let { return Result.failure(it) }
        return Result.success(Unit)
    }

    override suspend fun related(articleId: String, limit: Int): List<ArticleSummaryV2> {
        lastRelatedLimit = limit
        relatedFailure?.let { throw it }
        return related.filter { it.id != articleId }
    }

    override fun openOriginal(link: String): Result<Unit> {
        openedLinks += link
        openFailure?.let { return Result.failure(it) }
        return Result.success(Unit)
    }

    override fun share(title: String, link: String): Result<Unit> {
        sharedLinks += title to link
        shareFailure?.let { return Result.failure(it) }
        return Result.success(Unit)
    }

    override fun copyLink(link: String): Result<Unit> {
        copiedLinks += link
        copyFailure?.let { return Result.failure(it) }
        return Result.success(Unit)
    }
}
