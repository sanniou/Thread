package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.reader.Article as DomainArticle
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.article.ArticleDependencies
import ai.saniou.thread.feature.article.ArticleHtmlParser
import ai.saniou.thread.feature.article.ArticleSummary
import ai.saniou.thread.feature.article.Article
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import kotlin.math.ceil
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [ArticleDependencies] over [ReaderRepository].
 *
 * Mapping notes:
 * - `DomainArticle.content` is sanitized HTML from the feed parsers; the adapter parses
 *   it into blocks with [ArticleHtmlParser] (no HTML dependency in common code)
 *   and falls back to `rawContent`/`description` when the cleaned body is blank.
 * - `getArticle` has no source name, so one extra `getFeedSource` read supplies
 *   the byline source; a failing source read degrades to the source id.
 * - Related rows come from `getRecentArticles`, exclude the open article and are
 *   de-duplicated before the limit is applied.
 * - Bookmarking goes through the injected [setArticleBookmarked] write. The
 *   production host binds `SetArticleBookmarkUseCase`, so the Reader article flag
 *   and the Library bookmark row are written together instead of letting the two
 *   surfaces drift.
 */
class DomainArticleDependencies(
    private val readerRepository: ReaderRepository,
    private val setArticleBookmarked: suspend (articleId: String, bookmarked: Boolean) -> Unit =
        { articleId, bookmarked ->
            readerRepository.markArticleAsBookmarked(articleId, bookmarked)
        },
    private val onOpenOriginal: ((String) -> Unit)? = null,
    private val onShare: ((title: String, link: String) -> Unit)? = null,
    private val onCopy: ((String) -> Unit)? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
) : ArticleDependencies {

    override suspend fun load(articleId: String): Result<Article> = runCatching {
        val article = readerRepository.getArticle(articleId)
            ?: error("文章不存在：$articleId")
        val sourceName = runCatching {
            readerRepository.getFeedSource(article.feedSourceId)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: article.feedSourceId
        article.toArticle(sourceName = sourceName, nowMs = nowMs())
    }

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> =
        runCatching { setArticleBookmarked(articleId, bookmarked) }

    override suspend fun setRead(articleId: String, read: Boolean): Result<Unit> =
        runCatching { readerRepository.markArticleAsRead(articleId, read) }

    override suspend fun related(articleId: String, limit: Int): List<ArticleSummary> {
        if (limit <= 0) return emptyList()
        val now = nowMs()
        val fetch = (limit + RelatedOverFetch).toLong()
        val rows = runCatching {
            readerRepository.getRecentArticles(limit = fetch, offset = 0)
        }.getOrDefault(emptyList())
        return rows.asSequence()
            .filter { it.article.id != articleId }
            .distinctBy { it.article.id }
            .take(limit)
            .map { it.toSummary(now) }
            .toList()
    }

    // Platform callbacks (AWT clipboard, desktop share, `xdg-open`) throw; this is the
    // boundary where a throw becomes a reported failure instead of a silent success.
    override fun openOriginal(link: String): Result<Unit> {
        if (link.isBlank()) return Result.failure(
            IllegalArgumentException("没有可打开的原文链接"),
        )
        val open = onOpenOriginal
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入外部浏览器"))
        return runCatching { open(link) }
    }

    override fun share(title: String, link: String): Result<Unit> {
        val share = onShare
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))
        return runCatching { share(title, link) }
    }

    override fun copyLink(link: String): Result<Unit> {
        if (link.isBlank()) return Result.failure(IllegalArgumentException("没有可复制的链接"))
        val copy = onCopy
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(link) }
    }

    private companion object {
        /** Extra recent rows read so excluded/de-duplicated ids do not shrink the list. */
        const val RelatedOverFetch = 4
    }
}

/**
 * An undated item (epoch 0 sentinel from the feed parser) has no label. Rendering
 * `relativeTimeLabel(now, 0)` printed 「N 个月前」, a date the feed never sent.
 */
internal fun articlePublishedLabel(nowMs: Long, publishedAtMillis: Long): String =
    if (publishedAtMillis <= 0L) "" else relativeTimeLabel(nowMs, publishedAtMillis)

internal fun DomainArticle.toArticle(sourceName: String, nowMs: Long): Article {
    val body = content.ifBlank { rawContent.orEmpty() }.ifBlank { description }
    val blocks = ArticleHtmlParser.parse(body)
    return Article(
        id = id,
        sourceId = feedSourceId,
        sourceName = sourceName,
        title = title,
        author = author?.takeIf { it.isNotBlank() },
        publishedLabel = articlePublishedLabel(nowMs, publishDate.toEpochMilliseconds()),
        readingMinutes = readingMinutes(blocks.map { it.text }, description),
        excerpt = description,
        blocks = blocks,
        link = link,
        imageUrl = imageUrl?.takeIf { it.isNotBlank() },
        media = articleMedia(body),
        accent = SourceIdentityTable.accentFor(feedSourceId),
        bookmarked = isBookmarked,
        read = isRead,
    )
}

internal fun ArticleWithSource.toSummary(nowMs: Long): ArticleSummary {
    val label = articlePublishedLabel(nowMs, article.publishDate.toEpochMilliseconds())
    return ArticleSummary(
        id = article.id,
        sourceId = article.feedSourceId,
        sourceName = sourceName,
        title = article.title,
        meta = listOfNotNull(sourceName.takeIf { it.isNotBlank() }, label.takeIf { it.isNotBlank() })
            .joinToString(" · "),
        accent = SourceIdentityTable.accentFor(article.feedSourceId),
    )
}

/**
 * Deterministic reading-time estimate: 400 CJK characters or 220 other
 * non-space characters per minute, clamped to 1..99. Deliberately approximate —
 * it is a label, never a progress claim.
 */
internal fun readingMinutes(texts: List<String>, excerpt: String = ""): Int {
    val text = (texts + excerpt).joinToString(" ")
    if (text.isBlank()) return 1
    var cjk = 0
    var other = 0
    text.forEach { char ->
        when {
            char.isWhitespace() -> Unit
            char.code in 0x2E80..0x9FFF || char.code in 0xF900..0xFAFF -> cjk++
            else -> other++
        }
    }
    val minutes = ceil(cjk / 400.0 + other / 220.0).toInt()
    return minutes.coerceIn(1, 99)
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
