package ai.saniou.thread.domain.model.inbox

import ai.saniou.thread.domain.model.content.ContentReference
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class InboxKind {
    ANNOUNCEMENT,
    MENTION,
    REPLY,
    SUBSCRIPTION_UPDATE,
    READER_UPDATE,
    SYSTEM,
}

data class InboxEvent(
    val id: String,
    val kind: InboxKind,
    val sourceId: String,
    val title: String,
    val summary: String,
    val reference: ContentReference?,
    val occurredAt: Instant,
    val readAt: Instant? = null,
    val muted: Boolean = false,
    val priority: Int = 0,
    /**
     * Who caused the event when the writer knows it (Tieba message payloads,
     * ActivityPub authors). Null means the source did not report a separate
     * actor — the UI must not guess one out of [title].
     */
    val actorName: String? = null,
) {
    init {
        require(id.isNotBlank())
        require(sourceId.isNotBlank())
        require(title.isNotBlank())
        require(priority in 0..3)
    }

    val isRead: Boolean get() = readAt != null
}

data class InboxFilter(
    val unreadOnly: Boolean = false,
    val sourceId: String? = null,
    val kind: InboxKind? = null,
    val includeMuted: Boolean = false,
    val query: String = "",
    /**
     * Match the two kinds the UI groups as "system" ([InboxKind.SYSTEM] and
     * [InboxKind.ANNOUNCEMENT]). [kind] can only name one value, so this flag is
     * the repository-level way to ask for both.
     */
    val systemOnly: Boolean = false,
)

data class InboxSourceCount(
    val sourceId: String,
    val total: Int,
    val unread: Int,
    val muted: Boolean,
)

data class InboxSummary(
    val total: Int = 0,
    val unread: Int = 0,
    val muted: Int = 0,
    val sourceCounts: List<InboxSourceCount> = emptyList(),
)

/**
 * One offset page of inbox rows plus the row count for the same filter.
 *
 * [total] comes from the repository's own count query, so the page can decide
 * whether another offset is worth reading without loading the whole inbox.
 */
data class InboxPage(
    val items: List<InboxEvent> = emptyList(),
    val total: Int = 0,
    val limit: Int = 0,
    val offset: Int = 0,
)

/**
 * Non-muted counts for the four inbox filter chips.
 *
 * [system] includes both [InboxKind.SYSTEM] and [InboxKind.ANNOUNCEMENT], which
 * is exactly what the System chip shows; the numbers are database aggregates,
 * never counts of the loaded window.
 */
data class InboxFilterCounts(
    val all: Int = 0,
    val unread: Int = 0,
    val mentions: Int = 0,
    val system: Int = 0,
)
