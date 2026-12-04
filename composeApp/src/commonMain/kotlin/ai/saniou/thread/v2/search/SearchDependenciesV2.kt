package ai.saniou.thread.v2.search

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One aggregated search page in presentation form.
 *
 * [issues] carries per-source problems so a partial failure can keep the rows
 * that did load. [hasMore] is only true when a success reported more server-side
 * results; it is never guessed from a page being full.
 */
@Immutable
data class SearchPageV2Data(
    val topics: List<SearchTopicV2> = emptyList(),
    val posts: List<SearchPostV2> = emptyList(),
    val users: List<SearchUserV2> = emptyList(),
    val channels: List<SearchChannelV2> = emptyList(),
    val tags: List<SearchTagV2> = emptyList(),
    val issues: List<SearchSourceIssueV2> = emptyList(),
    /** Opaque continuation token per source; absent means that source is exhausted. */
    val tokens: Map<String, PageToken> = emptyMap(),
    val hasMore: Boolean = false,
)

/**
 * The narrow port the Search page needs. The production adapter fans out over
 * [ai.saniou.thread.domain.source.ConnectorRegistry] grouped-search connectors;
 * previews and tests supply fakes.
 *
 * `sourceId == null` means "all searchable sources". Navigation is a host
 * concern: the page only reports the hit it wants opened.
 */
interface SearchDependenciesV2 {
    suspend fun sources(): List<SearchSourceV2> = emptyList()

    suspend fun search(
        sourceId: String?,
        query: String,
        tokens: Map<String, PageToken> = emptyMap(),
    ): Result<SearchPageV2Data> = Result.failure(
        UnsupportedOperationException("Search dependencies are not wired"),
    )

    suspend fun recent(sourceId: String?): Result<List<String>> = Result.success(emptyList())

    suspend fun clearRecent(sourceId: String?): Result<Unit> = Result.success(Unit)

    suspend fun suggest(sourceId: String?, query: String): Result<List<SearchSuggestionV2>> =
        Result.success(emptyList())

    fun openThread(sourceId: String, topicId: String) = Unit

    fun openUser(sourceId: String, userId: String) = Unit

    fun openChannel(sourceId: String, channelId: String) = Unit

    companion object {
        /** No backend wired: search honestly reports that instead of faking an empty hit list. */
        val Empty: SearchDependenciesV2 = object : SearchDependenciesV2 {}
    }
}
