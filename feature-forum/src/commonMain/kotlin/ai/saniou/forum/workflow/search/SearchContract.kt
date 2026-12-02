package ai.saniou.forum.workflow.search

import ai.saniou.thread.domain.source.SearchSuggestion

interface SearchContract {
    sealed interface Event {
        data class QueryChanged(val query: String) : Event
        data class TypeChanged(val type: SearchType) : Event
        data object ClearQuery : Event
        /** Run the search for a tapped suggestion keyword. */
        data class ApplySuggestion(val suggestion: SearchSuggestion) : Event
    }

    enum class SearchType {
        THREAD,
        REPLY,
        CHANNEL,
        USER,
    }
}
