package ai.saniou.reader.workflow.reader

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Composition and event routing for the reader screen.
 *
 * The screen is split into three concern-sized holders that share one [ReaderStateStore]:
 *
 * - [ReaderSourcesStateHolder] – restored selection, source rows, counts, scheduler, banners;
 * - [ReaderArticlesStateHolder] – article paging flow (installed into state) and read-state writes;
 * - [ReaderActionsStateHolder] – filter/search/anchor edits, source CRUD, refresh, transfer.
 *
 * The facade owns no behavior of its own; it only wires the store and forwards each event to
 * the holder that owns it. `ReaderViewModel` is therefore a pure lifecycle adapter.
 */
class ReaderStateHolder(
    sources: ReaderSourcesDependencies,
    articles: ReaderArticlesDependencies,
    actions: ReaderActionsDependencies,
    scope: CoroutineScope,
) {

    private val store = ReaderStateStore()
    private val sourcesHolder = ReaderSourcesStateHolder(sources, scope, store)
    private val articlesHolder = ReaderArticlesStateHolder(articles, scope, store)
    private val actionsHolder = ReaderActionsStateHolder(actions, scope, store)

    val state: StateFlow<ReaderUiState> = store.state

    fun onEvent(event: ReaderContract.Event) {
        when (event) {
            is ReaderContract.Event.OnSelectFeedSource -> sourcesHolder.select(event.id)
            is ReaderContract.Event.OnMarkArticleAsRead ->
                articlesHolder.markAsRead(event.id, event.isRead)

            else -> actionsHolder.onEvent(event)
        }
    }
}
