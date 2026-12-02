package ai.saniou.reader.workflow.articledetail

import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.reader.Article
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable state of the article detail screen.
 *
 * Transitions are produced only by [ArticleDetailReducer]; the holder never mutates it.
 *
 * @property related related-content pager for the article; replaced once by the holder.
 */
data class ArticleDetailUiState(
    val article: Article? = null,
    val feedSourceName: String? = null,
    val isLoading: Boolean = true,
    val error: Throwable? = null,
    val fontSizeScale: Float = 1.0f, // 1.0 is standard size
    val isMenuExpanded: Boolean = false,
    val related: Flow<PagingData<RelatedContent>> = emptyFlow(),
)
