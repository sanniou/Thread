package ai.saniou.thread.domain.usecase.search

import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.source.SearchSuggestion

class GetSearchSuggestionsUseCase(
    private val repository: ForumSearchRepository,
) {
    suspend operator fun invoke(
        sourceId: String,
        query: String,
        isForum: Boolean = false,
    ): Result<List<SearchSuggestion>> =
        repository.suggest(sourceId, query, isForum)
}
