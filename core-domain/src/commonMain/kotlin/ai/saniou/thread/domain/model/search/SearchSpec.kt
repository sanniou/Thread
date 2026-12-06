package ai.saniou.thread.domain.model.search

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.paging.Page

/**
 * Ordering a search endpoint really honours.
 *
 * The enum is the product vocabulary; each adapter maps it to its own wire value and a
 * source only advertises the entries its endpoint accepts
 * ([SearchCapabilities.sorts]). A source that cannot change order must not show the
 * control: a sort chip that changes nothing is worse than no chip.
 */
enum class SearchSort(val label: String) {
    /** Server-ranked by match quality. Discourse's default, Tieba `st=2`. */
    Relevance("相关度"),

    /** Newest first. Discourse `order:latest`, Tieba `st=1`. */
    Latest("最新"),

    /** Oldest first. Tieba `st=0`; Discourse has no ascending order token. */
    Oldest("最早"),

    /** Discourse `order:likes`. */
    Likes("赞数"),

    /** Discourse `order:views`. */
    Views("浏览"),
}

/**
 * Where the result rows come from.
 *
 * [Local] and [Semantic] are not cosmetic modes: they select different server (or
 * database) code paths, so a source that cannot serve a mode never offers it.
 */
enum class SearchMode {
    /** The source's own remote search endpoint. */
    Remote,

    /** The on-device cache (SQLDelight LIKE over topics/comments/articles/social). */
    Local,

    /** `discourse-ai` semantic (embedding) search; requires the plugin to be present. */
    Semantic,
}

/**
 * Advanced search filters, expressed in the source-neutral vocabulary.
 *
 * Only the axes a source declares in [SearchCapabilities] are offered by the panel, and
 * only the declared axes reach the wire: [discourseTokens] is the exact Discourse query
 * grammar (`@user`, `#category`, `tags:x`, `status:y`, `after:`/`before:`, `in:title`),
 * and the Tieba adapter forwards its own subset.
 */
data class SearchFilters(
    /** Discourse `@username`. */
    val author: String? = null,
    /** Discourse `#category` / `#parent:child`. */
    val categorySlug: String? = null,
    val parentCategorySlug: String? = null,
    /** Discourse `tags:<tag>` per entry. */
    val tags: List<String> = emptyList(),
    /** Discourse `status:open|closed|archived|solved|unsolved`. */
    val status: String? = null,
    /** `after:YYYY-MM-DD`. */
    val afterDate: String? = null,
    /** `before:YYYY-MM-DD`. */
    val beforeDate: String? = null,
    /** Discourse `in:title`. */
    val inTitle: Boolean = false,
    /** Tieba in-forum search (`fname` / Mini `kw`). */
    val channelName: String? = null,
) {
    val isEmpty: Boolean
        get() = author.isNullOrBlank() &&
            categorySlug.isNullOrBlank() &&
            tags.isEmpty() &&
            status.isNullOrBlank() &&
            afterDate.isNullOrBlank() &&
            beforeDate.isNullOrBlank() &&
            !inTitle &&
            channelName.isNullOrBlank()

    /** Number of active axes, for the panel's badge. */
    val activeCount: Int
        get() = listOf(
            !author.isNullOrBlank(),
            !categorySlug.isNullOrBlank(),
            tags.isNotEmpty(),
            !status.isNullOrBlank(),
            !afterDate.isNullOrBlank() || !beforeDate.isNullOrBlank(),
            inTitle,
            !channelName.isNullOrBlank(),
        ).count { it }

    /**
     * The Discourse query suffix for these filters, in the reference client's order
     * (`CFluxDo/lib/models/search_filter.dart:145-190`): scope, category, tags, status,
     * date range. `in:title` leads because Discourse reads it as a term modifier.
     */
    fun discourseTokens(): String {
        val parts = mutableListOf<String>()
        if (inTitle) parts += "in:title"
        author?.trim()?.takeIf(String::isNotBlank)?.let { parts += "@$it" }
        categorySlug?.trim()?.takeIf(String::isNotBlank)?.let { slug ->
            val parent = parentCategorySlug?.trim()?.takeIf(String::isNotBlank)
            parts += if (parent != null) "#$parent:$slug" else "#$slug"
        }
        tags.map(String::trim).filter(String::isNotBlank).forEach { parts += "tags:$it" }
        status?.trim()?.takeIf(String::isNotBlank)?.let { parts += "status:$it" }
        afterDate?.trim()?.takeIf(String::isNotBlank)?.let { parts += "after:$it" }
        beforeDate?.trim()?.takeIf(String::isNotBlank)?.let { parts += "before:$it" }
        return parts.joinToString(" ")
    }

    /**
     * Stable identity of the filter set, folded into the page token fingerprint so a
     * token minted for one filter set is rejected by another.
     */
    fun fingerprint(): String = listOf(
        author.orEmpty(),
        categorySlug.orEmpty(),
        parentCategorySlug.orEmpty(),
        tags.joinToString(","),
        status.orEmpty(),
        afterDate.orEmpty(),
        beforeDate.orEmpty(),
        if (inTitle) "1" else "0",
        channelName.orEmpty(),
    ).joinToString("|")
}

/**
 * One search request: what to look for, in which mode, ordered how, filtered by what.
 *
 * [typeFilter] mirrors [ForumSearchRequest.typeFilter] (a server-side `type_filter`); the
 * v2 tabs pass it per tab so each tab pages independently instead of sharing one merged
 * cursor.
 */
data class SearchSpec(
    val typeFilter: SearchTypeFilter? = null,
    val sort: SearchSort = SearchSort.Relevance,
    val filters: SearchFilters = SearchFilters(),
    val mode: SearchMode = SearchMode.Remote,
) {
    /** Everything that changes the result set, folded into the token fingerprint. */
    fun fingerprint(): String = listOf(
        typeFilter?.value.orEmpty(),
        sort.name,
        mode.name,
        filters.fingerprint(),
    ).joinToString("|")

    companion object {
        val Default: SearchSpec = SearchSpec()
    }
}

/**
 * One page of a real search: the topic hits plus whatever grouped payload the same
 * request already returned.
 *
 * [topics] is a [Page] rather than a bare list because the continuation token and the
 * totals belong to the topic stream (the only paged part of a search); users, channels
 * and tags are single-page side payloads that ride along on the first page only.
 *
 * A page with no topics but a non-null `next` is legal (a page of post hits where the
 * topic projection is empty) and must be walked, not treated as the end.
 */
data class SearchHitPage(
    val topics: Page<Topic>,
    val posts: List<Comment> = emptyList(),
    val users: List<Author> = emptyList(),
    val channels: List<Channel> = emptyList(),
    val tags: List<String> = emptyList(),
)
