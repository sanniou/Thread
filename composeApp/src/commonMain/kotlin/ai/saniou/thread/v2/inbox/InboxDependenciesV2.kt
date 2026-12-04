package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import androidx.compose.runtime.Immutable

/** One offset page plus the counts for the filter chips. */
@Immutable
data class InboxPageDataV2(
    val items: List<InboxItemV2>,
    val totalCount: Int,
    val counts: InboxFilterCounts,
)

/**
 * The narrow port the Inbox page needs.
 *
 * Paging is an explicit offset read ([loadPage]); the production adapter maps
 * the chip to a real repository filter and returns the repository's own counts.
 * Mute writes go through [setSourceMuted], which flips the source preference and
 * the stored rows, so the inbox query itself starts excluding them.
 */
interface InboxDependenciesV2 {
    suspend fun loadPage(
        filter: InboxFilterKindV2,
        offset: Int,
        limit: Int,
    ): Result<InboxPageDataV2>

    suspend fun counts(): Result<InboxFilterCounts>

    suspend fun markRead(id: String): Result<Unit>
    suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit>
    suspend fun delete(id: String): Result<Unit>

    /** Undo of a delete: re-creates the row from its original repository event. */
    suspend fun restore(event: InboxEvent): Result<Unit>

    /** Every catalog source with its stored mute flag, for the mute sheet. */
    suspend fun muteSources(): Result<List<InboxMuteSourceV2>>
    suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit>

    /** Navigation is a host concern; the page only reports the row. */
    fun openItem(item: InboxItemV2) = Unit

    /** Copies the event's stored canonical link; the host owns the clipboard. */
    fun copyText(text: String) = Unit
}
