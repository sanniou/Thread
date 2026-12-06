package ai.saniou.thread.domain.model

import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort

/**
 * What a source's search really serves.
 *
 * Every field is a promise the UI may rely on, and every promise has a request behind it:
 * a sort is only listed when the adapter maps it to a wire parameter, a filter axis is
 * only listed when the adapter forwards it, and a mode is only listed when a real endpoint
 * (or, for [SearchMode.Local], the on-device cache) can answer it.
 *
 * This is why the search surface has no "does it look like Tieba?" branches: the panel,
 * the sort control and the mode switch are all derived from this declaration.
 */
data class SearchCapabilities(
    /** The source has a remote search endpoint. */
    val remote: Boolean = false,
    /**
     * Results can be served from the on-device cache.
     *
     * True for sources whose search is *only* local (NMB: its reference clients have no
     * search API, so its `searchTopics` is a SQLite `LIKE` over cached rows). The UI labels
     * such a source 本地缓存 so a cached hit is never presented as a server result.
     */
    val local: Boolean = false,
    /**
     * `discourse-ai` embedding search.
     *
     * Only ever true after a real probe answered: the plugin is optional and a site
     * without it 404s, so this flag starts false and is raised by
     * [ai.saniou.thread.domain.source.ForumSearchConnector.probeSemanticSearch].
     */
    val semantic: Boolean = false,
    /** Orderings the endpoint honours. Always contains the source's default. */
    val sorts: Set<SearchSort> = setOf(SearchSort.Relevance),
    /** The ordering used when the reader has not chosen one. */
    val defaultSort: SearchSort = SearchSort.Relevance,
    /** `@user` scoping. */
    val authorFilter: Boolean = false,
    /** `#category` scoping (Discourse category, Tieba forum). */
    val categoryFilter: Boolean = false,
    /** `tags:x` scoping. */
    val tagFilter: Boolean = false,
    /** `status:open|closed|…` scoping. */
    val statusFilter: Boolean = false,
    /** `after:` / `before:` date scoping. */
    val dateRange: Boolean = false,
    /** `in:title` scoping. */
    val titleOnly: Boolean = false,
    /** Scoping the search to one channel/forum (`fname`, `#category`). */
    val channelScope: Boolean = false,
    /** The payload carries user rows. */
    val userResults: Boolean = false,
    /** The payload carries channel/category rows. */
    val channelResults: Boolean = false,
    /** The payload carries tag rows. */
    val tagResults: Boolean = false,
    /** Tag autocomplete endpoint exists. */
    val tagAutocomplete: Boolean = false,
    /** User rows carry a level/intro the adapter maps. */
    val userEnrichment: Boolean = false,
    /** `composer/mentions`-style pre-send `@mention` validation exists. */
    val mentionValidation: Boolean = false,
    /** In-channel (in-forum) search is a real endpoint. */
    val inChannelSearch: Boolean = false,
    /** The topic stream of results is page-addressable, not one first page. */
    val pagedResults: Boolean = false,
) {
    fun supports(sort: SearchSort): Boolean = sort in sorts

    fun supports(mode: SearchMode): Boolean = when (mode) {
        SearchMode.Remote -> remote
        SearchMode.Local -> local
        SearchMode.Semantic -> semantic
    }

    /** Modes the mode switch may offer, in display order. */
    val modes: List<SearchMode>
        get() = SearchMode.entries.filter(::supports)

    /**
     * True when no advanced axis exists, so the panel's entry point stays hidden instead
     * of opening an empty sheet.
     */
    val hasAdvancedFilters: Boolean
        get() = authorFilter || categoryFilter || tagFilter || statusFilter ||
            dateRange || titleOnly || channelScope

    /** A source that declares nothing. */
    companion object {
        val None: SearchCapabilities = SearchCapabilities()
    }
}
