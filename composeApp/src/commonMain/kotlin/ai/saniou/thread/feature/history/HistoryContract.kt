package ai.saniou.thread.feature.history

interface HistoryContract {
    sealed interface Event {
        /** `null` means "all types". */
        data class FilterChanged(val type: String?) : Event
    }
}
