package ai.saniou.thread.feature.article

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ArticleEffect]s and owns the reader state.
 *
 * The reducer stays pure. The generation token makes a slow first load lose to a
 * newer retry (or to a different article id), and the store is the only place
 * that talks to the port.
 */
class ArticleStore(
    private val dependencies: ArticleDependencies,
    private val scope: CoroutineScope,
    initialState: ArticleState,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ArticleState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        dispatch(ArticleEvent.Load)
    }

    fun dispatch(event: ArticleEvent) {
        val reduction = ArticleReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ArticleEffect) {
        when (effect) {
            is ArticleEffect.Load -> load(effect.articleId)
            is ArticleEffect.SetBookmarked -> scope.launch {
                dependencies.setBookmarked(effect.articleId, effect.bookmarked)
                    .onSuccess { dispatch(ArticleEvent.BookmarkSettled(effect.bookmarked)) }
                    .onFailure { dispatch(ArticleEvent.BookmarkFailed(it.message)) }
            }

            is ArticleEffect.SetRead -> scope.launch {
                dependencies.setRead(effect.articleId, effect.read)
                    .onFailure {
                        dispatch(ArticleEvent.ReadFailed(effect.read, it.message))
                    }
            }

            is ArticleEffect.OpenOriginal -> dependencies.openOriginal(effect.link).fold(
                onSuccess = { dispatch(ArticleEvent.OriginalOpened) },
                onFailure = { dispatch(ArticleEvent.OpenOriginalFailed(it.message)) },
            )

            // The port owns the verdict: 「已分享」/「已复制」 is only claimed after the
            // platform surface accepted the request, and its own message is used otherwise.
            is ArticleEffect.Share -> dependencies.share(effect.title, effect.link).fold(
                onSuccess = { dispatch(ArticleEvent.Shared) },
                onFailure = { dispatch(ArticleEvent.ShareFailed(it.message)) },
            )

            is ArticleEffect.CopyLink -> dependencies.copyLink(effect.link).fold(
                onSuccess = { dispatch(ArticleEvent.LinkCopied) },
                onFailure = { dispatch(ArticleEvent.CopyLinkFailed(it.message)) },
            )
        }
    }

    private fun load(articleId: String) {
        loadJob?.cancel()
        generation += 1
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.load(articleId)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { article ->
                    val related = runCatching {
                        dependencies.related(articleId, RELATED_LIMIT)
                    }.getOrDefault(emptyList())
                    if (token != generation) return@launch
                    dispatch(ArticleEvent.Loaded(article = article, related = related))
                },
                onFailure = { error ->
                    if (token != generation) return@launch
                    dispatch(
                        ArticleEvent.LoadFailed(error.message ?: "加载文章失败"),
                    )
                },
            )
        }
    }

    private companion object {
        const val RELATED_LIMIT = 5
    }
}
