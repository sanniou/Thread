package ai.saniou.forum.workflow.reference

interface ReferenceContract {
    sealed interface Event {
        data class GetReference(val refId: Long) : Event
        data object Clear : Event
    }
}
