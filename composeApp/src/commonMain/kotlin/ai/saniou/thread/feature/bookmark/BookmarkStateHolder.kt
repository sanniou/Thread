package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.feature.bookmark.BookmarkContract.Effect
import ai.saniou.thread.feature.bookmark.BookmarkContract.Event
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** User-facing strings the Bookmark holder needs; resolved by the composition root. */
sealed interface BookmarkText {
    data object BookmarkRemoved : BookmarkText
    data class BookmarksRemoved(val count: Int) : BookmarkText
}

fun interface BookmarkTextResolver {
    suspend fun resolve(text: BookmarkText): String
}

/**
 * The narrow dependency set of the Bookmark screen. Nothing here is a service locator:
 * every collaborator is passed by the composition root.
 */
data class BookmarkDependencies(
    val getBookmarks: (query: String, tags: List<String>) -> Flow<PagingData<Bookmark>>,
    val removeBookmark: suspend (id: String) -> Unit,
    val observeTags: () -> Flow<List<Tag>>,
    val texts: BookmarkTextResolver,
)

/**
 * Owns Bookmark orchestration: the debounced query/tag paging pipeline and delete effects.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [BookmarkReducer].
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class BookmarkStateHolder(
    private val dependencies: BookmarkDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(BookmarkUiState())
    val state: StateFlow<BookmarkUiState> = _state.asStateFlow()

    private val _effects = Channel<Effect>(Channel.BUFFERED)
    val effects: Flow<Effect> = _effects.receiveAsFlow()

    init {
        scope.launch {
            dependencies.observeTags().collect { tags ->
                dispatch(BookmarkAction.TagsLoaded(tags))
            }
        }

        val pagingData = _state
            .map { snapshot -> snapshot.searchQuery to snapshot.selectedTags }
            .distinctUntilChanged()
            .debounce(BOOKMARK_DEBOUNCE_MILLIS)
            .flatMapLatest { (query, tags) ->
                dependencies.getBookmarks(query, tags.map(Tag::name))
            }
            .cachedIn(scope)
        dispatch(BookmarkAction.BookmarksPagingDataReplaced(pagingData))
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.OnSearchQueryChanged ->
                dispatch(BookmarkAction.SearchQueryChanged(event.query))

            is Event.OnTagSelected -> dispatch(BookmarkAction.TagSelected(event.tag))

            is Event.OnTagDeselected -> dispatch(BookmarkAction.TagDeselected(event.tag))

            is Event.DeleteBookmark -> deleteBookmark(event.bookmark)

            Event.ToggleSelectionMode -> dispatch(BookmarkAction.SelectionModeToggled)

            is Event.ToggleBookmarkSelection ->
                dispatch(BookmarkAction.BookmarkSelectionToggled(event.bookmarkId))

            Event.DeleteSelectedBookmarks -> deleteSelectedBookmarks()
        }
    }

    private fun dispatch(action: BookmarkAction) {
        _state.update { BookmarkReducer.reduce(it, action) }
    }

    private fun deleteBookmark(bookmark: Bookmark) {
        scope.launch {
            dependencies.removeBookmark(bookmark.id)
            _effects.send(
                Effect.ShowSnackbar(dependencies.texts.resolve(BookmarkText.BookmarkRemoved)),
            )
        }
    }

    private fun deleteSelectedBookmarks() {
        val selectedIds = _state.value.selectedBookmarks
        if (selectedIds.isEmpty()) return

        scope.launch {
            selectedIds.forEach { id ->
                dependencies.removeBookmark(id)
            }
            _effects.send(
                Effect.ShowSnackbar(
                    dependencies.texts.resolve(BookmarkText.BookmarksRemoved(selectedIds.size)),
                ),
            )
            dispatch(BookmarkAction.SelectionCleared)
        }
    }

    companion object {
        const val BOOKMARK_DEBOUNCE_MILLIS = 300L
    }
}
