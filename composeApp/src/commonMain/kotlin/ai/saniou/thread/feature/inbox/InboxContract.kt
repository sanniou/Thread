package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.inbox.InboxKind

interface InboxContract {
    sealed interface Event {
        data class QueryChanged(val value: String) : Event
        data class UnreadOnlyChanged(val value: Boolean) : Event
        data class IncludeMutedChanged(val value: Boolean) : Event
        data class SourceChanged(val sourceId: String?) : Event
        data class KindChanged(val kind: InboxKind?) : Event
        data class MarkRead(val id: String, val read: Boolean = true) : Event
        object MarkAllRead : Event
        data class SetSourceMuted(val sourceId: String, val muted: Boolean) : Event
        data class Delete(val id: String) : Event

        /** Open the content an inbox event points at; resolution happens in the holder. */
        data class OpenReference(val reference: ContentReference) : Event
        object MessageShown : Event
    }
}
