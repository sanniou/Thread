package ai.saniou.thread.v2.readlater

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One rendered read-later row.
 *
 * [item] is the stored repository row, so the row can be opened at its real
 * target and removed by its real id. [sourceName] is the display name resolved by
 * the adapter; it falls back to the source id when the source is gone.
 */
@Immutable
data class ReadLaterRowV2(
    val item: ReadLaterItem,
    val sourceName: String,
    val relativeLabel: String,
    val absoluteLabel: String,
    val source: ThreadSourceV2 = ThreadSourceV2.Discourse,
) {
    val id: String get() = item.id

    /** True when the row carries a link the host can open externally. */
    val opensLink: Boolean get() = !item.url.isNullOrBlank()
}

@Immutable
data class ReadLaterQueryV2(
    val anchor: PageAnchor = PageAnchor.Start,
)

@Immutable
data class ReadLaterPageDataV2(
    val items: List<ReadLaterRowV2>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Int = items.size,
)

enum class ReadLaterPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

/**
 * The single immutable state of the 稍后读 tab.
 *
 * Forward-only keyset paging, like the Library: [nextToken] is an opaque
 * `(createdAt, id)` position and there is no previous token.
 */
@Immutable
data class ReadLaterStateV2(
    val items: List<ReadLaterRowV2> = emptyList(),
    val phase: ReadLaterPhaseV2 = ReadLaterPhaseV2.Loading,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = false,
    val totalItems: Int = 0,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val appendError: String? = null,
    val pendingRemovalId: String? = null,
    val selectedId: String? = null,
    /** Multi-select mode: rows toggle instead of opening. */
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val bulkConfirmOpen: Boolean = false,
) {
    /** Rows the bulk bar acts on; only rows still loaded can be removed. */
    val selectedRows: List<ReadLaterRowV2>
        get() = items.filter { it.id in selectedIds }
    val isInitialLoading: Boolean
        get() = phase == ReadLaterPhaseV2.Loading && items.isEmpty()

    fun row(id: String): ReadLaterRowV2? = items.firstOrNull { it.id == id }

    fun query(anchor: PageAnchor = PageAnchor.Start): ReadLaterQueryV2 =
        ReadLaterQueryV2(anchor = anchor)

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        else -> ThreadEmptyReasonV2.NoContent
    }
}

sealed interface ReadLaterEventV2 {
    data object Refresh : ReadLaterEventV2
    data object Retry : ReadLaterEventV2
    data object LoadMore : ReadLaterEventV2

    data class Loaded(
        val items: List<ReadLaterRowV2>,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
        val totalItems: Int = 0,
    ) : ReadLaterEventV2

    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : ReadLaterEventV2

    data class RowClicked(val id: String) : ReadLaterEventV2
    data object ClearSelection : ReadLaterEventV2

    data class RequestRemove(val id: String) : ReadLaterEventV2
    data object CancelRemove : ReadLaterEventV2
    data object ConfirmRemove : ReadLaterEventV2
    data class Removed(val id: String) : ReadLaterEventV2
    data class RemoveFailed(val id: String, val message: String? = null) : ReadLaterEventV2

    data object DismissBanner : ReadLaterEventV2

    data object ToggleSelectionMode : ReadLaterEventV2
    data class ToggleSelection(val id: String) : ReadLaterEventV2
    data object SelectAllLoaded : ReadLaterEventV2
    data object RequestBulkRemove : ReadLaterEventV2
    data object CancelBulkRemove : ReadLaterEventV2
    data object ConfirmBulkRemove : ReadLaterEventV2
    data class BulkRemoved(val ids: List<String>) : ReadLaterEventV2
    data class BulkRemoveFailed(val ids: List<String>, val message: String? = null) : ReadLaterEventV2
}

sealed interface ReadLaterEffectV2 {
    data class Load(val query: ReadLaterQueryV2, val append: Boolean) : ReadLaterEffectV2
    data class OpenRow(val row: ReadLaterRowV2) : ReadLaterEffectV2
    data class RemoveRow(val row: ReadLaterRowV2) : ReadLaterEffectV2
    data class RemoveRows(val rows: List<ReadLaterRowV2>) : ReadLaterEffectV2
    data class Notify(val message: String) : ReadLaterEffectV2
}

@Immutable
data class ReadLaterReductionV2(
    val state: ReadLaterStateV2,
    val effects: List<ReadLaterEffectV2> = emptyList(),
)
