package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.article.ArticleHtmlParserV2
import ai.saniou.thread.v2.article.ArticleSummaryV2
import ai.saniou.thread.v2.article.ArticleV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import kotlin.math.ceil
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [ArticleDependenciesV2] over [ReaderRepository].
 *
 * Mapping notes:
 * - `Article.content` is sanitized HTML from the feed parsers; the adapter parses
 *   it into blocks with [ArticleHtmlParserV2] (no HTML dependency in common code)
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
class DomainArticleDependenciesV2(
    private val readerRepository: ReaderRepository,
    private val setArticleBookmarked: suspend (articleId: String, bookmarked: Boolean) -> Unit =
        { articleId, bookmarked ->
            readerRepository.markArticleAsBookmarked(articleId, bookmarked)
        },
    private val onOpenOriginal: ((String) -> Unit)? = null,
    private val onShare: ((title: String, link: String) -> Unit)? = null,
    private val onCopy: ((String) -> Unit)? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
) : ArticleDependenciesV2 {

    override suspend fun load(articleId: String): Result<ArticleV2> = runCatching {
        val article = readerRepository.getArticle(articleId)
            ?: error("文章不存在：$articleId")
        val sourceName = runCatching {
            readerRepository.getFeedSource(article.feedSourceId)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: article.feedSourceId
        article.toArticleV2(sourceName = sourceName, nowMs = nowMs())
    }

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> =
        runCatching { setArticleBookmarked(articleId, bookmarked) }

    override suspend fun setRead(articleId: String, read: Boolean): Result<Unit> =
        runCatching { readerRepository.markArticleAsRead(articleId, read) }

    override suspend fun related(articleId: String, limit: Int): List<ArticleSummaryV2> {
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
            .map { it.toSummaryV2(now) }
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
 * `relativeTimeLabelV2(now, 0)` printed 「N 个月前」, a date the feed never sent.
 */
internal fun articlePublishedLabelV2(nowMs: Long, publishedAtMillis: Long): String =
    if (publishedAtMillis <= 0L) "" else relativeTimeLabelV2(nowMs, publishedAtMillis)

internal fun Article.toArticleV2(sourceName: String, nowMs: Long): ArticleV2 {
    val body = content.ifBlank { rawContent.orEmpty() }.ifBlank { description }
    val blocks = ArticleHtmlParserV2.parse(body)
    return ArticleV2(
        id = id,
        sourceId = feedSourceId,
        sourceName = sourceName,
        title = title,
        author = author?.takeIf { it.isNotBlank() },
        publishedLabel = articlePublishedLabelV2(nowMs, publishDate.toEpochMilliseconds()),
        readingMinutes = readingMinutesV2(blocks.map { it.text }, description),
        excerpt = description,
        blocks = blocks,
        link = link,
        imageUrl = imageUrl?.takeIf { it.isNotBlank() },
        media = articleMediaV2(body),
        accent = SourceIdentityTableV2.accentFor(feedSourceId),
        bookmarked = isBookmarked,
        read = isRead,
    )
}

internal fun ArticleWithSource.toSummaryV2(nowMs: Long): ArticleSummaryV2 {
    val label = articlePublishedLabelV2(nowMs, article.publishDate.toEpochMilliseconds())
    return ArticleSummaryV2(
        id = article.id,
        sourceId = article.feedSourceId,
        sourceName = sourceName,
        title = article.title,
        meta = listOfNotNull(sourceName.takeIf { it.isNotBlank() }, label.takeIf { it.isNotBlank() })
            .joinToString(" · "),
        accent = SourceIdentityTableV2.accentFor(article.feedSourceId),
    )
}

/**
 * Deterministic reading-time estimate: 400 CJK characters or 220 other
 * non-space characters per minute, clamped to 1..99. Deliberately approximate —
 * it is a label, never a progress claim.
 */
internal fun readingMinutesV2(texts: List<String>, excerpt: String = ""): Int {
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
