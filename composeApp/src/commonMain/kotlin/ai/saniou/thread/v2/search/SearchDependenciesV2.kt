package ai.saniou.thread.v2.search

import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One page of search results from every selected source.
 *
 * [tokens] is keyed by source id and only carries sources that really have a next page;
 * a source missing from it is exhausted. [hasMore] is the union of those keys, so a
 * source that answered an empty page cannot keep the footer spinning.
 */
@Immutable
data class SearchPageV2Data(
    val topics: List<SearchTopicV2> = emptyList(),
    val posts: List<SearchPostV2> = emptyList(),
    val users: List<SearchUserV2> = emptyList(),
    val channels: List<SearchChannelV2> = emptyList(),
    val tags: List<SearchTagV2> = emptyList(),
    val issues: List<SearchSourceIssueV2> = emptyList(),
    val tokens: Map<String, PageToken> = emptyMap(),
    val hasMore: Boolean = false,
)

/**
 * One search request as the store sees it.
 *
 * [filters], [sort] and [mode] travel together because they change the result set: the
 * adapter folds them into the page-token fingerprint, so a token minted under one
 * combination is rejected by another instead of silently continuing a different query.
 */
@Immutable
data class SearchRequestV2(
    val sourceId: String?,
    val query: String,
    val tab: SearchTabV2 = SearchTabV2.All,
    val sort: SearchSort = SearchSort.Relevance,
    val mode: SearchMode = SearchMode.Remote,
    val filters: SearchFilters = SearchFilters(),
    val tokens: Map<String, PageToken> = emptyMap(),
)

/**
 * Everything the Search page needs from the data layer.
 *
 * Every method has an honest default: an unwired dependency returns nothing and the page
 * renders an empty state, never a fabricated row. Implementations must report an
 * unsupported source through [SearchPageV2Data.issues] with
 * [SearchSourceIssueKindV2.Unsupported] rather than returning an empty list as if the
 * search had legitimately found nothing.
 */
interface SearchDependenciesV2 {
    /** Searchable sources, in catalog order. */
    suspend fun sources(): List<SearchSourceV2>

    /** One page of results for [request]. */
    suspend fun search(request: SearchRequestV2): Result<SearchPageV2Data> =
        Result.failure(UnsupportedOperationException("Search dependencies are not wired"))

    /** Recent search terms for one source (or the merged list when [sourceId] is null). */
    suspend fun recent(sourceId: String?): Result<List<String>> = Result.success(emptyList())

    /** Clears the history of one source, or every source when [sourceId] is null. */
    suspend fun clearRecent(sourceId: String?): Result<Unit> =
        Result.failure(UnsupportedOperationException("Recent searches are not wired"))

    /** Appends a submitted term to the local history for the scope. */
    suspend fun recordRecent(sourceId: String?, term: String) = Unit

    /** Deletes one term from the local history; unsupported sources keep the whole list. */
    suspend fun removeRecent(sourceId: String?, term: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Local search history is not wired"))

    /** Keyword/forum autocomplete. */
    suspend fun suggest(sourceId: String?, query: String): Result<List<SearchSuggestionV2>> =
        Result.success(emptyList())

    /** Tag autocomplete for the advanced panel; only sources that declare it answer. */
    suspend fun suggestTags(
        sourceId: String?,
        query: String,
        categorySlug: String? = null,
    ): Result<List<String>> = Result.success(emptyList())

    /**
     * Probes a source's semantic-search capability.
     *
     * Returns the capability as it really is *now*: a plugin can be uninstalled, so this is
     * a request, not a constant. Implementations cache the answer per source.
     */
    suspend fun probeSemantic(sourceId: String): Result<Boolean> = Result.success(false)

    /**
     * Whether the on-device cache is searchable at all.
     *
     * The cache is not owned by a source, so this cannot be derived from
     * [SearchSourceV2]: a wiring without a cache repository must not offer 本地缓存.
     */
    suspend fun hasLocalSearch(): Boolean = false

    /** Whether a numeric query can jump in [sourceId] (declared [JumpCapability]). */
    fun canJump(sourceId: String): Boolean = false

    fun openThread(sourceId: String, topicId: String) = Unit

    fun openUser(sourceId: String, userId: String) = Unit

    fun openChannel(sourceId: String, channelId: String) = Unit

    /** Jumps to [floor] of [topicId] through the existing thread route. */
    fun openFloor(sourceId: String, topicId: String, floor: Long) = Unit

    companion object {
        val Empty: SearchDependenciesV2 = object : SearchDependenciesV2 {
            override suspend fun sources(): List<SearchSourceV2> = emptyList()
        }
    }
}
