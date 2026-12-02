package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.collection.SmartCollectionRules
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.SmartCollectionRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

internal const val SEARCH_FAILED_MESSAGE = "search failed"

/** Fixed epoch millis so persisted timestamps are deterministic. */
internal const val GLOBAL_SEARCH_NOW = 1_700_000_123_456L

internal fun testSearchCollection(
    id: String,
    name: String = id,
    query: String = "",
): SmartCollection = SmartCollection(
    id = id,
    name = name,
    rules = SmartCollectionRules(query = query.ifBlank { "default" }),
    createdAtEpochMillis = 1L,
    updatedAtEpochMillis = 1L,
)

internal fun testSuggestion(
    text: String,
    sourceId: String = "src-a",
    isForum: Boolean = false,
): SearchSuggestion = SearchSuggestion(text = text, sourceId = sourceId, isForum = isForum)

internal class FakeWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {
    val session = MutableStateFlow(initial)
    val updates = mutableListOf<WorkspaceSession>()

    override fun observe(): Flow<WorkspaceSession> = session

    override suspend fun get(): WorkspaceSession = session.value

    override suspend fun save(session: WorkspaceSession) {
        this.session.value = session
        updates += session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        val next = transform(session.value)
        session.value = next
        updates += next
    }
}

internal class FakeSearchCollectionsRepository(
    initial: List<SmartCollection> = emptyList(),
) : SmartCollectionRepository {
    val collections = MutableStateFlow(initial)
    val resolvedIds = mutableListOf<String>()
    var paging: (String) -> Flow<PagingData<GlobalSearchResult>> = { flowOf(PagingData.empty()) }

    override fun observeCollections(): Flow<List<SmartCollection>> = collections

    override suspend fun save(collection: SmartCollection) {
        collections.update { it + collection }
    }

    override suspend fun delete(id: String) {
        collections.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun setPinned(id: String, pinned: Boolean) = Unit

    override suspend fun reorder(orderedIds: List<String>) = Unit

    override suspend fun resolve(id: String, limit: Int): List<GlobalSearchResult> = emptyList()

    override fun resolvePaging(id: String): Flow<PagingData<GlobalSearchResult>> {
        resolvedIds += id
        return paging(id)
    }
}

/** Records every dependency call so tests can assert exact arguments. */
internal class GlobalSearchHarness(
    scope: CoroutineScope,
    session: WorkspaceSession = WorkspaceSession(),
    suggestionSourceIds: List<String> = listOf("src-a", "src-b"),
) {
    val workspace = FakeWorkspaceSessionRepository(session)
    val collections = FakeSearchCollectionsRepository()

    val searches = mutableListOf<Pair<String, Set<GlobalSearchType>>>()
    var searchHandler: suspend (String, Set<GlobalSearchType>) -> GlobalSearchResponse =
        { query, _ ->
            GlobalSearchResponse(
                query = query,
                results = emptyList(),
                topicCount = 0,
                commentCount = 0,
                articleCount = 0,
            )
        }
    var searchFailure: Throwable? = null

    val suggestionCalls = mutableListOf<Pair<String, String>>()
    var suggestionHandler: suspend (String, String) -> Result<List<SearchSuggestion>> =
        { _, _ -> Result.success(emptyList()) }

    val holder = GlobalSearchStateHolder(
        dependencies = GlobalSearchDependencies(
            searchLocalContent = { query, types ->
                searches += query to types
                searchFailure?.let { throw it }
                searchHandler(query, types)
            },
            observeWorkspaceSession = { workspace.observe() },
            updateWorkspaceSession = { transform -> workspace.update(transform) },
            smartCollectionRepository = collections,
            suggestionSourceIds = suggestionSourceIds,
            loadSuggestions = { sourceId, keyword ->
                suggestionCalls += sourceId to keyword
                suggestionHandler(sourceId, keyword)
            },
            now = { GLOBAL_SEARCH_NOW },
            texts = GlobalSearchTextResolver { SEARCH_FAILED_MESSAGE },
        ),
        scope = scope,
    )

    val state: GlobalSearchUiState get() = holder.state.value
}
