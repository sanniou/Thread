package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Every reader mutation flows through [ReaderReducer]. */
sealed interface ReaderEvent {
    data object Start : ReaderEvent
    data object Retry : ReaderEvent

    data class SourcesLoaded(val sources: List<ReaderSource>) : ReaderEvent
    data class SourcesFailed(val message: String) : ReaderEvent

    data class SelectSource(val sourceId: String?) : ReaderEvent
    data class SelectFilter(val filter: ReaderFilter) : ReaderEvent

    /** Resets source, filter and search in one transition. */
    data object ClearFilters : ReaderEvent

    /** Raw keystroke; the store debounces it into [SearchApplied]. */
    data class SearchChanged(val text: String) : ReaderEvent
    data class SearchApplied(val text: String) : ReaderEvent

    data object RefreshAll : ReaderEvent
    data class RefreshAllSettled(val report: ReaderRefreshReport) : ReaderEvent
    data class RefreshAllFailed(val message: String) : ReaderEvent
    data class RefreshSource(val sourceId: String) : ReaderEvent
    data class RefreshSourceSettled(
        val sourceId: String,
        val message: String? = null,
    ) : ReaderEvent

    data object ShowScheduler : ReaderEvent
    data object DismissScheduler : ReaderEvent
    data class SchedulerStateLoaded(val scheduler: ReaderScheduler?) : ReaderEvent
    data object RefreshDueNow : ReaderEvent
    data class RefreshDueSettled(val report: ReaderRefreshReport) : ReaderEvent
    data class RefreshDueFailed(val message: String) : ReaderEvent
    data class SetSourceAutoRefresh(val sourceId: String, val enabled: Boolean) : ReaderEvent
    data class SetSourceRefreshInterval(
        val sourceId: String,
        val intervalMs: Long,
    ) : ReaderEvent

    data class SourceRefreshSaved(val source: ReaderSource) : ReaderEvent
    data class SourceRefreshSaveFailed(
        val sourceId: String,
        val message: String,
    ) : ReaderEvent

    data object LoadMore : ReaderEvent
    data class PageLoaded(
        val query: ReaderArticleQuery,
        val items: List<ReaderArticle>,
        val totalCount: Int,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean,
    ) : ReaderEvent

    /**
     * A failed page. [staleToken] means the token no longer describes the query
     * (the repository rejected it); the reducer restarts the query instead of
     * reusing it.
     */
    data class PageFailed(
        val query: ReaderArticleQuery,
        val message: String,
        val append: Boolean,
        val staleToken: Boolean = false,
    ) : ReaderEvent
    data class CountsLoaded(
        val query: ReaderArticleQuery,
        val counts: ReaderFilterCounts,
    ) : ReaderEvent

    data object ShowAddSource : ReaderEvent
    data class ShowEditSource(val sourceId: String) : ReaderEvent
    data class DialogNameChanged(val value: String) : ReaderEvent
    data class DialogUrlChanged(val value: String) : ReaderEvent
    data class DialogDescriptionChanged(val value: String) : ReaderEvent
    data class DialogTypeChanged(val type: ReaderFeedType) : ReaderEvent
    data class DialogSelectorKeyChanged(val index: Int, val value: String) : ReaderEvent
    data class DialogSelectorValueChanged(val index: Int, val value: String) : ReaderEvent
    data object AddSelectorRow : ReaderEvent
    data class RemoveSelectorRow(val index: Int) : ReaderEvent
    data object DismissSourceDialog : ReaderEvent
    data object SaveSource : ReaderEvent
    data class SourceSaved(
        val source: ReaderSource,
        val created: Boolean,
    ) : ReaderEvent

    data class SourceSaveFailed(val message: String) : ReaderEvent

    data class RequestDeleteSource(val sourceId: String) : ReaderEvent
    data object CancelDeleteSource : ReaderEvent
    data object ConfirmDeleteSource : ReaderEvent
    data class SourceDeleted(val sourceId: String) : ReaderEvent
    data class SourceDeleteFailed(val sourceId: String, val message: String) : ReaderEvent

    data object ShowExport : ReaderEvent
    data object ShowImport : ReaderEvent
    data class TransferFormatChanged(val format: ReaderTransferFormat) : ReaderEvent
    data class TransferPayloadChanged(val payload: String) : ReaderEvent
    data object TransferSubmit : ReaderEvent
    data object TransferDismiss : ReaderEvent
    data class ExportSettled(val payload: String) : ReaderEvent
    data class ImportSettled(val summary: ReaderImportSummary) : ReaderEvent
    data class TransferFailed(val message: String) : ReaderEvent
    data object TransferCopy : ReaderEvent

    /** The clipboard accepted the payload; the store emits it only after the port says so. */
    data object TransferCopied : ReaderEvent
    data class TransferCopyFailed(val message: String? = null) : ReaderEvent

    data class ArticleClicked(val articleId: String) : ReaderEvent

    // ---- Roving article cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : ReaderEvent
    data object FocusPrevious : ReaderEvent
    data object FocusFirst : ReaderEvent
    data object FocusLast : ReaderEvent
    data object OpenFocused : ReaderEvent
    data class CopyArticleLink(val articleId: String) : ReaderEvent
    data class ShareArticle(val articleId: String) : ReaderEvent

    /** The clipboard accepted the link; the store emits it only after the port says so. */
    data object ArticleLinkCopied : ReaderEvent
    data class ArticleLinkCopyFailed(val message: String? = null) : ReaderEvent

    /** The share surface opened; not a claim that the user completed the share. */
    data object ArticleShared : ReaderEvent
    data class ArticleShareFailed(val message: String? = null) : ReaderEvent

    data object DismissBanner : ReaderEvent
}

/** One-shot side effects executed by [ReaderStore]. */
sealed interface ReaderEffect {
    data object ReloadSources : ReaderEffect
    data class LoadPage(
        val query: ReaderArticleQuery,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ReaderEffect

    data class ApplySearch(val text: String) : ReaderEffect
    data object RefreshAll : ReaderEffect
    data class RefreshSource(val sourceId: String) : ReaderEffect
    data object RefreshDue : ReaderEffect
    data class UpdateSourceRefresh(
        val sourceId: String,
        val autoRefresh: Boolean,
        val intervalMs: Long,
    ) : ReaderEffect

    data class SaveSource(val draft: ReaderSourceDraft) : ReaderEffect
    data class DeleteSource(val sourceId: String) : ReaderEffect
    data class Export(val format: ReaderTransferFormat) : ReaderEffect
    data class Import(val payload: String, val format: ReaderTransferFormat) : ReaderEffect
    data class CopyText(val text: String) : ReaderEffect
    data class OpenArticle(val articleId: String) : ReaderEffect
    data class CopyArticleLink(val link: String) : ReaderEffect
    data class ShareArticle(val title: String, val link: String) : ReaderEffect
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ReaderReduction(
    val state: ReaderState,
    val effects: List<ReaderEffect> = emptyList(),
)
