package ai.saniou.thread.v2.article

import ai.saniou.coreui.v2.media.MediaRefV2

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/**
 * One rendered block of an article body.
 *
 * The reader port hands the page presentation blocks, not HTML: the adapter (or
 * [ArticleHtmlParserV2]) owns sanitizing/parsing so the page never branches on
 * markup. [level] is the heading depth (1–6) and [marker] the list bullet/number;
 * both are ignored by other kinds.
 */
enum class ArticleBlockKindV2 { Paragraph, Heading, Quote, Bullet, Numbered, Code }

@Immutable
data class ArticleBlockV2(
    val kind: ArticleBlockKindV2,
    val text: String,
    val level: Int = 0,
    val marker: String? = null,
) {
    init {
        require(text.isNotBlank()) { "Article block text must not be blank" }
    }
}

/** One article in presentation form; never the domain entity. */
@Immutable
data class ArticleV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val author: String? = null,
    val publishedLabel: String = "",
    val readingMinutes: Int = 1,
    val excerpt: String = "",
    val blocks: List<ArticleBlockV2> = emptyList(),
    val link: String = "",
    val imageUrl: String? = null,
    /** Video/audio URLs found in the body; empty for a plain-text article. */
    val media: List<MediaRefV2> = emptyList(),
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    val bookmarked: Boolean = false,
    val read: Boolean = false,
) {
    val hasHero: Boolean get() = !imageUrl.isNullOrBlank()

    val readingLabel: String get() = "约 ${readingMinutes.coerceAtLeast(1)} 分钟阅读"

    /** Empty means "loaded, but there is nothing to read" — not a load failure. */
    val isEmptyContent: Boolean
        get() = title.isBlank() && blocks.isEmpty() && excerpt.isBlank()
}

/** One related-article row. [accent] keeps the source dot consistent with the feed. */
@Immutable
data class ArticleSummaryV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val meta: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
)

enum class ArticlePhaseV2 { Loading, Ready, Empty, Error }

/**
 * The single immutable state of the article reader.
 *
 * [bookmarked] is optimistic: [ArticleEventV2.ToggleBookmark] flips it, the store
 * calls the port, and [ArticleEventV2.BookmarkFailed] restores
 * [confirmedBookmarked]. [readReported] makes "mark read on open" exactly once
 * per composition of the page.
 */
@Immutable
data class ArticleStateV2(
    val articleId: String,
    val article: ArticleV2? = null,
    val phase: ArticlePhaseV2 = ArticlePhaseV2.Loading,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val bookmarked: Boolean = false,
    val confirmedBookmarked: Boolean = false,
    val read: Boolean = false,
    val readReported: Boolean = false,
    val pendingBookmark: Boolean? = null,
    val related: List<ArticleSummaryV2> = emptyList(),
) {
    init {
        require(articleId.isNotBlank()) { "Article state needs an article id" }
    }

    val isInitialLoading: Boolean
        get() = phase == ArticlePhaseV2.Loading && article == null

    val canOpenOriginal: Boolean get() = article?.link?.isNotBlank() == true

    val canShare: Boolean get() = article != null

    fun emptyReason(): ThreadEmptyReasonV2? = when (phase) {
        ArticlePhaseV2.Error -> ThreadEmptyReasonV2.Error
        ArticlePhaseV2.Empty -> ThreadEmptyReasonV2.NoContent
        else -> null
    }
}

/** Every reader mutation flows through [ArticleReducerV2]. */
sealed interface ArticleEventV2 {
    data object Load : ArticleEventV2
    data object Retry : ArticleEventV2

    data class Loaded(
        val article: ArticleV2,
        val related: List<ArticleSummaryV2> = emptyList(),
    ) : ArticleEventV2

    data class LoadFailed(val message: String) : ArticleEventV2

    data object ToggleBookmark : ArticleEventV2
    data class BookmarkSettled(val bookmarked: Boolean) : ArticleEventV2
    data class BookmarkFailed(val message: String? = null) : ArticleEventV2

    data object MarkUnread : ArticleEventV2
    data class ReadSettled(val read: Boolean) : ArticleEventV2
    data class ReadFailed(val attemptedRead: Boolean, val message: String? = null) : ArticleEventV2

    data object OpenOriginal : ArticleEventV2

    /** The browser accepted the URL; the store emits it only after the port says so. */
    data object OriginalOpened : ArticleEventV2
    data class OpenOriginalFailed(val message: String? = null) : ArticleEventV2

    data object Share : ArticleEventV2

    /** The share surface opened; not a claim that the user completed the share. */
    data object Shared : ArticleEventV2
    data class ShareFailed(val message: String? = null) : ArticleEventV2

    data object CopyLink : ArticleEventV2

    /** The clipboard accepted the link; the store emits it only after the port says so. */
    data object LinkCopied : ArticleEventV2
    data class CopyLinkFailed(val message: String? = null) : ArticleEventV2
}

/** One-shot side effects executed by [ArticleStoreV2]. */
sealed interface ArticleEffectV2 {
    data class Load(val articleId: String) : ArticleEffectV2
    data class SetBookmarked(val articleId: String, val bookmarked: Boolean) : ArticleEffectV2
    data class SetRead(val articleId: String, val read: Boolean) : ArticleEffectV2
    data class OpenOriginal(val link: String) : ArticleEffectV2
    data class Share(val title: String, val link: String) : ArticleEffectV2
    data class CopyLink(val link: String) : ArticleEffectV2
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ArticleReductionV2(
    val state: ArticleStateV2,
    val effects: List<ArticleEffectV2> = emptyList(),
)
