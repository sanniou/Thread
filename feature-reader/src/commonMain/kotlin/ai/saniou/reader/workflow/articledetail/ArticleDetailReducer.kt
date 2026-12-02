package ai.saniou.reader.workflow.articledetail

import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.reader.Article
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the article detail screen, including async completions. */
sealed interface ArticleDetailAction {
    data object LoadStarted : ArticleDetailAction
    data class ArticleLoaded(
        val article: Article?,
        val feedSourceName: String?,
    ) : ArticleDetailAction

    data class LoadFailed(val error: Throwable) : ArticleDetailAction
    data class BookmarkChanged(val isBookmarked: Boolean) : ArticleDetailAction

    /** Rolls the optimistic bookmark change back to the article captured before the tap. */
    data class BookmarkFailed(
        val previousArticle: Article,
        val error: Throwable,
    ) : ArticleDetailAction

    data class FontSizeChanged(val scale: Float) : ArticleDetailAction
    data class MenuExpandedChanged(val expanded: Boolean) : ArticleDetailAction

    /** The related-content pager was created for this article. */
    data class RelatedPagingChanged(val pagingData: Flow<PagingData<RelatedContent>>) :
        ArticleDetailAction
}

/**
 * Pure, synchronous state transitions for article detail.
 *
 * Staleness is decided by the holder (a newer load wins); the reducer only applies the
 * actions it is given.
 */
object ArticleDetailReducer {

    fun reduce(state: ArticleDetailUiState, action: ArticleDetailAction): ArticleDetailUiState =
        when (action) {
            ArticleDetailAction.LoadStarted -> state.copy(isLoading = true, error = null)

            is ArticleDetailAction.ArticleLoaded -> state.copy(
                article = action.article,
                feedSourceName = action.feedSourceName,
                isLoading = false,
            )

            is ArticleDetailAction.LoadFailed -> state.copy(
                error = action.error,
                isLoading = false,
            )

            is ArticleDetailAction.BookmarkChanged -> state.copy(
                article = state.article?.copy(isBookmarked = action.isBookmarked),
            )

            is ArticleDetailAction.BookmarkFailed -> state.copy(
                article = action.previousArticle,
                error = action.error,
            )

            is ArticleDetailAction.FontSizeChanged -> state.copy(fontSizeScale = action.scale)
            is ArticleDetailAction.MenuExpandedChanged -> state.copy(
                isMenuExpanded = action.expanded,
            )

            is ArticleDetailAction.RelatedPagingChanged -> state.copy(related = action.pagingData)
        }
}
