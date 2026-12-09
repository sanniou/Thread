package ai.saniou.thread.feature.feed

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.dialect.FeedFilterKind
import ai.saniou.thread.feature.dialect.FeedSort
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [FeedReducer]. */
sealed interface FeedEvent {
    data class SourcesLoaded(
        val sources: List<FeedSource>,
        val preferences: FeedPreferences = FeedPreferences.Default,
        /** Whether the host can open a row's board; see [FeedState.supportsChannelNavigation]. */
        val supportsChannelNavigation: Boolean = false,
    ) : FeedEvent

    data class SelectSource(val sourceId: String?) : FeedEvent
    data class SelectFilter(val filter: FeedFilterKind) : FeedEvent
    data class SelectSort(val sort: FeedSort) : FeedEvent

    /** `top` period (`daily`/`weekly`/`monthly`/`quarterly`/`yearly`/`all`); null = site default. */
    data class SelectPeriod(val period: String?) : FeedEvent

    /** New-subset switch (`topics` / `replies`); null restores the server default. */
    data class SelectSubset(val subset: FeedSubset?) : FeedEvent

    /** Tag filter; the reducer restarts paging when the list actually changes. */
    data class SetTags(val tags: List<String>) : FeedEvent

    /** AND / OR semantics over [FeedState.tags] (`match_all_tags`). */
    data class SetMatchAllTags(val enabled: Boolean) : FeedEvent

    /** Category scope with its slug, so the connector can build `/c/{slug}/{id}/l/{filter}.json`. */
    data class SelectCategory(val categoryId: String?, val categorySlug: String? = null) : FeedEvent

    /** Pins (or unpins) one category tab; the order follows the pin list. */
    data class ToggleCategoryPin(val categoryId: String) : FeedEvent

    /** Moves a pinned tab one slot left/right; a no-op at the ends. */
    data class MoveCategoryPin(val categoryId: String, val delta: Int) : FeedEvent

    /** Scopes the feed to one trend tab of the selected source (null returns to the feed). */
    data class SelectTrendTab(val tabId: String?) : FeedEvent

    /** Row grammar / column width; values are persisted by the store. */
    data class SelectViewMode(val mode: FeedViewMode) : FeedEvent
    data class SetColumnWidth(val widthDp: Int) : FeedEvent
    data object ToggleMultiColumn : FeedEvent

    data object ToggleSearch : FeedEvent
    data class SearchQueryChanged(val query: String) : FeedEvent
    data object SearchSubmitted : FeedEvent
    data object SearchDismissed : FeedEvent

    data object Refresh : FeedEvent
    data object LoadMore : FeedEvent
    data object Retry : FeedEvent

    /** Retries only the sources named by [FeedState.sourceFailures]. */
    data object RetryFailedSources : FeedEvent

    data class SourcesRetried(
        val sourceIds: Set<String>,
        val items: List<FeedItem>,
        val tokens: Map<String, PageToken> = emptyMap(),
        val failures: List<FeedSourceFailure> = emptyList(),
        val hasMore: Boolean = false,
    ) : FeedEvent

    data class SourceRetryFailed(val message: String) : FeedEvent

    data class Loaded(
        val append: Boolean = false,
        val items: List<FeedItem>,
        val loadedSourceIds: Set<String> = emptySet(),
        val tokens: Map<String, PageToken> = emptyMap(),
        val hasMore: Boolean = false,
        val totalItems: Long? = null,
        val totalPages: Long? = null,
        val hiddenByFilter: Int = 0,
        val cached: Boolean = false,
        val staleLabel: String? = null,
        val failures: List<FeedSourceFailure> = emptyList(),
    ) : FeedEvent

    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
        val offline: Boolean = false,
    ) : FeedEvent

    data class ItemClicked(
        val id: String,
        val additive: Boolean = false,
        val range: Boolean = false,
    ) : FeedEvent

    data class ItemLongPressed(val id: String) : FeedEvent
    data object DismissMenu : FeedEvent

    data class ToggleSaved(val id: String) : FeedEvent
    data class SaveFailed(val id: String, val message: String? = null) : FeedEvent

    data class ToggleRead(val id: String) : FeedEvent
    data class ReadFailed(val id: String, val message: String? = null) : FeedEvent

    /**
     * Marks every visible unread row read. Optimistic, then confirmed by
     * [MarkAllReadFinished]; a row whose write failed comes back as unread.
     */
    data object MarkAllRead : FeedEvent

    /** What the bulk write really did: saved/failed row ids and the first real error. */
    data class MarkAllReadFinished(val outcome: FeedMarkAllReadOutcome) : FeedEvent

    /** The bulk write could not even start (no store, a throwing port). */
    data class MarkAllReadFailed(val message: String? = null) : FeedEvent

    /**
     * A view preference write failed.
     *
     * [attempted] is the value the store tried to write and [previous] the one it replaced.
     * The reducer reverts only when [attempted] is still what is on screen, so a newer edit
     * made while the failed write was in flight is not thrown away.
     */
    data class PreferencesSaveFailed(
        val attempted: FeedPreferences,
        val previous: FeedPreferences,
        val message: String? = null,
    ) : FeedEvent

    data class NotInterested(val id: String) : FeedEvent
    data class NotInterestedFailed(val id: String, val message: String? = null) : FeedEvent
    data class UndoNotInterested(val id: String) : FeedEvent

    data class CopyLink(val id: String) : FeedEvent
    data class Share(val id: String) : FeedEvent

    /**
     * Opens the row's board through the host's route grammar.
     *
     * Emitted by the 版面 chip only; the reducer repeats the row's gate (identity present,
     * host can navigate) so a stale event cannot reach a port that would do nothing.
     */
    data class OpenChannel(val sourceId: String, val channelId: String) : FeedEvent

    // ---- sheets: tags, category pins, hidden-by-filter manager, bulk dismiss ----

    data object OpenTagSheet : FeedEvent
    data object OpenCategorySheet : FeedEvent
    data object OpenBlockSheet : FeedEvent
    data object CloseSheet : FeedEvent

    /** The rules the store read through the port; opening the sheet does not block on it. */
    data class BlockRulesLoaded(val rules: List<FeedBlockRule>) : FeedEvent

    /** Adds a keyword block rule and reloads the rows it was hiding. */
    data class AddBlockKeyword(val keyword: String) : FeedEvent
    data class RemoveBlockRule(val id: Long) : FeedEvent
    data class BlockRulesUpdated(val rules: List<FeedBlockRule>, val ok: Boolean) : FeedEvent

    /** Bulk dismiss: the `new` set or the `unread` set of the scoped source. */
    data class RequestDismiss(val unreadOnly: Boolean) : FeedEvent
    data object ConfirmDismiss : FeedEvent
    data object DismissSucceeded : FeedEvent
    data class DismissFailed(val message: String) : FeedEvent

    data object ToggleSelectionMode : FeedEvent
    data object SelectAll : FeedEvent
    data object ClearSelection : FeedEvent
    data class ToggleSelected(val id: String) : FeedEvent

    // ---- Roving list cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : FeedEvent
    data object FocusPrevious : FeedEvent
    data object FocusFirst : FeedEvent
    data object FocusLast : FeedEvent
    data object OpenFocused : FeedEvent

    /** Re-tap of the active scope asks the stream to return to the top. */
    data object ScrollToTop : FeedEvent

    data object ClearFilters : FeedEvent
    data object DismissBanner : FeedEvent
    data object MergeNewItems : FeedEvent
}

/** One-shot side effects executed by [FeedStore]; the reducer itself stays pure. */
sealed interface FeedEffect {
    data class Load(val query: FeedQuery, val append: Boolean) : FeedEffect

    /** Reload one page restricted to [sourceIds], then merge it into the visible rows. */
    data class RetrySources(val query: FeedQuery, val sourceIds: Set<String>) : FeedEffect
    data class OpenItem(val item: FeedItem) : FeedEffect
    data class PersistSaved(val item: FeedItem, val saved: Boolean) : FeedEffect
    data class PersistRead(val item: FeedItem, val read: Boolean) : FeedEffect

    /** Bulk read write over [items]; the answer rolls back only the failed rows. */
    data class PersistAllRead(val items: List<FeedItem>) : FeedEffect
    data class PersistNotInterested(val item: FeedItem) : FeedEffect
    data class CopyToClipboard(val text: String) : FeedEffect
    data class ShareItem(val title: String, val link: String) : FeedEffect

    /** Opens a board route; the host owns the route grammar. */
    data class OpenChannel(val sourceId: String, val channelId: String) : FeedEffect
    data class Notify(val message: String, val undoItemId: String? = null) : FeedEffect
    data object ScrollToTop : FeedEffect
    data class PersistPreferences(
        val preferences: FeedPreferences,
        /** The value this write replaces; a failure restores it. */
        val previous: FeedPreferences,
    ) : FeedEffect

    /** Reads the block rules through the port (no rules on [FeedEvent.OpenBlockSheet]). */
    data object LoadBlockRules : FeedEffect
    data class AddBlockKeyword(val keyword: String) : FeedEffect
    data class RemoveBlockRule(val id: Long) : FeedEffect
    data class Dismiss(val unreadOnly: Boolean) : FeedEffect
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class FeedReduction(
    val state: FeedState,
    val effects: List<FeedEffect> = emptyList(),
)

internal fun FeedState.reduction(vararg effects: FeedEffect): FeedReduction =
    FeedReduction(this, effects.toList())
