package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.usecase.bookmark.GetBookmarksUseCase
import ai.saniou.thread.domain.usecase.bookmark.GetTagsUseCase
import ai.saniou.thread.domain.usecase.bookmark.RemoveBookmarkUseCase
import ai.saniou.thread.feature.bookmark.BookmarkContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_0fc87e8309
import thread.composeapp.generated.resources.s_25a55e1483

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [BookmarkStateHolder] so it can
 * be tested without Compose, Voyager or a Main dispatcher.
 */
class BookmarkViewModel(
    getBookmarksUseCase: GetBookmarksUseCase,
    removeBookmarkUseCase: RemoveBookmarkUseCase,
    getTagsUseCase: GetTagsUseCase,
) : ScreenModel {

    private val holder = BookmarkStateHolder(
        dependencies = BookmarkDependencies(
            getBookmarks = { query, tags -> getBookmarksUseCase(query, tags) },
            removeBookmark = { id -> removeBookmarkUseCase(id) },
            observeTags = { getTagsUseCase() },
            texts = BookmarkTextResolver { text ->
                when (text) {
                    BookmarkText.BookmarkRemoved -> getString(Res.string.s_0fc87e8309)
                    is BookmarkText.BookmarksRemoved ->
                        getString(Res.string.s_25a55e1483, text.count)
                }
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<BookmarkUiState> = holder.state

    val effects = holder.effects

    fun onEvent(event: Event) = holder.onEvent(event)
}
