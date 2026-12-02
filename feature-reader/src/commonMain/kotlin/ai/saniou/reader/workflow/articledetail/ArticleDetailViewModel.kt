package ai.saniou.reader.workflow.articledetail

import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.usecase.reader.GetArticleUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.ToggleArticleBookmarkUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in [ArticleDetailStateHolder]; the
 * constructor stays compatible with the existing Kodein factory.
 */
class ArticleDetailViewModel(
    private val articleId: String,
    private val getArticleUseCase: GetArticleUseCase,
    private val getFeedSourceUseCase: GetFeedSourceUseCase,
    private val toggleArticleBookmarkUseCase: ToggleArticleBookmarkUseCase,
    private val contentGraphRepository: ContentGraphRepository,
    private val updateWorkspaceSessionUseCase: UpdateWorkspaceSessionUseCase,
) : ScreenModel {

    private val holder = ArticleDetailStateHolder(
        ArticleDetailDependencies(
            articleId = articleId,
            getArticle = getArticleUseCase,
            getFeedSource = getFeedSourceUseCase,
            toggleArticleBookmark = toggleArticleBookmarkUseCase,
            contentGraph = contentGraphRepository,
            updateWorkspaceSession = updateWorkspaceSessionUseCase,
        ),
        screenModelScope,
    )

    val state: StateFlow<ArticleDetailUiState> = holder.state

    val effect: Flow<ArticleDetailContract.Effect> = holder.effects

    fun onEvent(event: ArticleDetailContract.Event) = holder.onEvent(event)
}
