package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.source.SearchSuggestion

interface GlobalSearchContract {
    sealed interface Event {
        data class QueryChanged(val value: String) : Event
        data class TypeToggled(val type: GlobalSearchType) : Event
        data object Retry : Event
        data object Clear : Event
        data object MessageShown : Event
        data class ApplyCollection(val id: String?) : Event
        /** Jump to the source-scoped remote search for a suggestion. */
        data class OpenRemoteSearch(val suggestion: SearchSuggestion) : Event
    }

    sealed interface Effect {
        data class OpenResult(val result: GlobalSearchResult) : Effect
        data class OpenSourceSearch(val sourceId: String, val query: String) : Effect
    }
}
