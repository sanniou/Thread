package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.state.toAppError
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.reader.AddFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.DeleteFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.UpdateFeedSourceUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Localized copy for transfer results; production resolves compose resources, tests a fake. */
data class ReaderTransferMessages(
    val exportFailed: suspend () -> String,
    val importFailed: suspend () -> String,
)

/**
 * The narrow dependency set of the reader's user-action slice.
 *
 * Six collaborators, all single-purpose: source CRUD, the action executor, workspace
 * persistence and localized copy. Nothing here is a service locator.
 */
data class ReaderActionsDependencies(
    val addFeedSource: AddFeedSourceUseCase,
    val updateFeedSource: UpdateFeedSourceUseCase,
    val deleteFeedSource: DeleteFeedSourceUseCase,
    val executeProductAction: ExecuteProductActionUseCase,
    val sessionPersister: ReaderSessionPersister,
    val messages: ReaderTransferMessages,
)

/**
 * Owns reader user actions that are not list paging: filter/search/anchor edits (plus their
 * workspace persistence), source add/edit/delete, refresh, and subscription import/export.
 *
 * Every failure is reported through [ReaderAction.OperationFailed] after the previous error is
 * cleared, so a retry always starts from a clean error surface.
 */
class ReaderActionsStateHolder(
    private val dependencies: ReaderActionsDependencies,
    private val scope: CoroutineScope,
    private val store: ReaderStateStore,
) {

    fun onEvent(event: ReaderContract.Event) {
        when (event) {
            // Owned by ReaderSourcesStateHolder.
            is ReaderContract.Event.OnSelectFeedSource -> Unit
            // Owned by ReaderArticlesStateHolder.
            is ReaderContract.Event.OnMarkArticleAsRead -> Unit

            is ReaderContract.Event.OnSearchQueryChanged -> {
                store.dispatch(ReaderAction.SearchQueryChanged(event.query))
                persistSelection()
            }

            is ReaderContract.Event.OnFilterChanged -> {
                store.dispatch(ReaderAction.ArticleFilterChanged(event.filter))
                persistSelection()
            }

            is ReaderContract.Event.OnListPositionChanged -> {
                store.dispatch(
                    ReaderAction.ListAnchorChanged(
                        ListAnchor(event.contextKey, event.index, event.offset),
                    ),
                )
                persistSelection()
            }

            ReaderContract.Event.OnShowAddDialog -> store.dispatch(ReaderAction.SourceDialogShown(null))
            is ReaderContract.Event.OnShowEditDialog ->
                store.dispatch(ReaderAction.SourceDialogShown(event.source))

            ReaderContract.Event.OnDismissDialog -> store.dispatch(ReaderAction.SourceDialogDismissed)

            is ReaderContract.Event.OnSaveSource -> saveSource(event.source)
            is ReaderContract.Event.OnDeleteSource -> deleteSource(event.id)
            is ReaderContract.Event.OnRefreshFeedSource -> refreshSource(event.id)
            ReaderContract.Event.OnRefreshAll -> refreshAll()

            is ReaderContract.Event.OnExportSubscriptions -> exportSubscriptions(event.format)
            is ReaderContract.Event.OnShowImport -> store.dispatch(
                ReaderAction.TransferDialogShown(
                    ReaderTransferDialog(event.format, isImport = true),
                ),
            )

            is ReaderContract.Event.OnImportSubscriptions ->
                importSubscriptions(event.payload, event.format)

            ReaderContract.Event.OnDismissTransfer -> store.dispatch(ReaderAction.TransferDismissed)
            ReaderContract.Event.OnMessageShown -> store.dispatch(ReaderAction.MessageConsumed)
        }
    }

    private fun saveSource(source: FeedSource) {
        scope.launch {
            store.dispatch(ReaderAction.ErrorCleared)
            try {
                if (store.state.value.editingSource == null) {
                    dependencies.addFeedSource(source)
                } else {
                    dependencies.updateFeedSource(source)
                }
                store.dispatch(ReaderAction.SourceDialogDismissed)
                refreshSource(source.id)
            } catch (error: Exception) {
                store.dispatch(ReaderAction.OperationFailed(error.toAppError()))
            }
        }
    }

    private fun deleteSource(id: String) {
        scope.launch {
            store.dispatch(ReaderAction.ErrorCleared)
            try {
                dependencies.deleteFeedSource(id)
            } catch (error: Exception) {
                store.dispatch(ReaderAction.OperationFailed(error.toAppError()))
            }
        }
    }

    private fun refreshSource(id: String) {
        scope.launch {
            store.dispatch(ReaderAction.ErrorCleared)
            store.dispatch(ReaderAction.SourceRefreshing(id, isRefreshing = true))
            try {
                dependencies.executeProductAction(
                    ProductActionRequest(
                        ProductActionType.REFRESH_SOURCE,
                        sourceId = id,
                        sourceKind = ContentSourceKind.READER,
                    ),
                ).getOrThrow()
            } catch (error: Exception) {
                store.dispatch(ReaderAction.OperationFailed(error.toAppError()))
            } finally {
                store.dispatch(ReaderAction.SourceRefreshing(id, isRefreshing = false))
            }
        }
    }

    private fun refreshAll() {
        scope.launch {
            store.dispatch(ReaderAction.ErrorCleared)
            store.dispatch(ReaderAction.AllSourcesRefreshing(isRefreshing = true))
            try {
                dependencies.executeProductAction(
                    ProductActionRequest(ProductActionType.REFRESH_ALL_READERS),
                ).getOrThrow()
            } catch (error: Exception) {
                store.dispatch(ReaderAction.OperationFailed(error.toAppError()))
            } finally {
                store.dispatch(ReaderAction.AllSourcesRefreshing(isRefreshing = false))
            }
        }
    }

    private fun exportSubscriptions(format: ReaderSubscriptionFormat) {
        scope.launch {
            store.dispatch(ReaderAction.TransferStarted)
            dependencies.executeProductAction(
                ProductActionRequest(
                    ProductActionType.EXPORT_READER_SUBSCRIPTIONS,
                    readerFormat = format,
                ),
            ).fold(
                onSuccess = { result ->
                    store.dispatch(
                        ReaderAction.ExportFinished(
                            ReaderTransferDialog(
                                format = format,
                                isImport = false,
                                payload = result.output.orEmpty(),
                            ),
                        ),
                    )
                },
                onFailure = { error ->
                    store.dispatch(
                        ReaderAction.TransferFailed(
                            error.message ?: dependencies.messages.exportFailed(),
                        ),
                    )
                },
            )
        }
    }

    private fun importSubscriptions(payload: String, format: ReaderSubscriptionFormat) {
        scope.launch {
            store.dispatch(ReaderAction.TransferStarted)
            dependencies.executeProductAction(
                ProductActionRequest(
                    ProductActionType.IMPORT_READER_SUBSCRIPTIONS,
                    readerFormat = format,
                    payload = payload,
                ),
            ).fold(
                onSuccess = { result ->
                    store.dispatch(ReaderAction.ImportFinished(result.message))
                },
                onFailure = { error ->
                    store.dispatch(
                        ReaderAction.TransferFailed(
                            error.message ?: dependencies.messages.importFailed(),
                        ),
                    )
                },
            )
        }
    }

    private fun persistSelection() {
        val current = store.state.value
        dependencies.sessionPersister.persist(
            feedSourceId = current.selectedFeedSourceId,
            articleFilter = current.articleFilter,
            searchQuery = current.searchQuery,
            listAnchor = current.listAnchor,
        )
    }
}
