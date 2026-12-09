package ai.saniou.thread.feature.article

import ai.saniou.coreui.v2.media.MediaRefV2

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/**
 * One rendered block of an article body.
 *
 * The reader port hands the page presentation blocks, not HTML: the adapter (or
 * [ArticleHtmlParser]) owns sanitizing/parsing so the page never branches on
 * markup. [level] is the heading depth (1–6) and [marker] the list bullet/number;
 * both are ignored by other kinds.
 */
enum class ArticleBlockKind { Paragraph, Heading, Quote, Bullet, Numbered, Code }

@Immutable
data class ArticleBlock(
    val kind: ArticleBlockKind,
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
    val blocks: List<ArticleBlock> = emptyList(),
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
data class ArticleSummary(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val meta: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
)

enum class ArticlePhase { Loading, Ready, Empty, Error }

/**
 * The single immutable state of the article reader.
 *
 * [bookmarked] is optimistic: [ArticleEvent.ToggleBookmark] flips it, the store
 * calls the port, and [ArticleEvent.BookmarkFailed] restores
 * [confirmedBookmarked]. [readReported] makes "mark read on open" exactly once
 * per composition of the page.
 */
@Immutable
data class ArticleState(
    val articleId: String,
    val article: ArticleV2? = null,
    val phase: ArticlePhase = ArticlePhase.Loading,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val bookmarked: Boolean = false,
    val confirmedBookmarked: Boolean = false,
    val read: Boolean = false,
    val readReported: Boolean = false,
    val pendingBookmark: Boolean? = null,
    val related: List<ArticleSummary> = emptyList(),
) {
    init {
        require(articleId.isNotBlank()) { "Article state needs an article id" }
    }

    val isInitialLoading: Boolean
        get() = phase == ArticlePhase.Loading && article == null

    val canOpenOriginal: Boolean get() = article?.link?.isNotBlank() == true

    val canShare: Boolean get() = article != null

    fun emptyReason(): ThreadEmptyReasonV2? = when (phase) {
        ArticlePhase.Error -> ThreadEmptyReasonV2.Error
        ArticlePhase.Empty -> ThreadEmptyReasonV2.NoContent
        else -> null
    }
}

/** Every reader mutation flows through [ArticleReducer]. */
sealed interface ArticleEvent {
    data object Load : ArticleEvent
    data object Retry : ArticleEvent

    data class Loaded(
        val article: ArticleV2,
        val related: List<ArticleSummary> = emptyList(),
    ) : ArticleEvent

    data class LoadFailed(val message: String) : ArticleEvent

    data object ToggleBookmark : ArticleEvent
    data class BookmarkSettled(val bookmarked: Boolean) : ArticleEvent
    data class BookmarkFailed(val message: String? = null) : ArticleEvent

    data object MarkUnread : ArticleEvent
    data class ReadSettled(val read: Boolean) : ArticleEvent
    data class ReadFailed(val attemptedRead: Boolean, val message: String? = null) : ArticleEvent

    data object OpenOriginal : ArticleEvent

    /** The browser accepted the URL; the store emits it only after the port says so. */
    data object OriginalOpened : ArticleEvent
    data class OpenOriginalFailed(val message: String? = null) : ArticleEvent

    data object Share : ArticleEvent

    /** The share surface opened; not a claim that the user completed the share. */
    data object Shared : ArticleEvent
    data class ShareFailed(val message: String? = null) : ArticleEvent

    data object CopyLink : ArticleEvent

    /** The clipboard accepted the link; the store emits it only after the port says so. */
    data object LinkCopied : ArticleEvent
    data class CopyLinkFailed(val message: String? = null) : ArticleEvent
}

/** One-shot side effects executed by [ArticleStore]. */
sealed interface ArticleEffect {
    data class Load(val articleId: String) : ArticleEffect
    data class SetBookmarked(val articleId: String, val bookmarked: Boolean) : ArticleEffect
    data class SetRead(val articleId: String, val read: Boolean) : ArticleEffect
    data class OpenOriginal(val link: String) : ArticleEffect
    data class Share(val title: String, val link: String) : ArticleEffect
    data class CopyLink(val link: String) : ArticleEffect
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ArticleReduction(
    val state: ArticleState,
    val effects: List<ArticleEffect> = emptyList(),
)
