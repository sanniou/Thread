package ai.saniou.thread.v2.article

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ArticleEffectV2]s and owns the reader state.
 *
 * The reducer stays pure. The generation token makes a slow first load lose to a
 * newer retry (or to a different article id), and the store is the only place
 * that talks to the port.
 */
class ArticleStoreV2(
    private val dependencies: ArticleDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ArticleStateV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ArticleStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        dispatch(ArticleEventV2.Load)
    }

    fun dispatch(event: ArticleEventV2) {
        val reduction = ArticleReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ArticleEffectV2) {
        when (effect) {
            is ArticleEffectV2.Load -> load(effect.articleId)
            is ArticleEffectV2.SetBookmarked -> scope.launch {
                dependencies.setBookmarked(effect.articleId, effect.bookmarked)
                    .onSuccess { dispatch(ArticleEventV2.BookmarkSettled(effect.bookmarked)) }
                    .onFailure { dispatch(ArticleEventV2.BookmarkFailed(it.message)) }
            }

            is ArticleEffectV2.SetRead -> scope.launch {
                dependencies.setRead(effect.articleId, effect.read)
                    .onFailure {
                        dispatch(ArticleEventV2.ReadFailed(effect.read, it.message))
                    }
            }

            is ArticleEffectV2.OpenOriginal -> dependencies.openOriginal(effect.link).fold(
                onSuccess = { dispatch(ArticleEventV2.OriginalOpened) },
                onFailure = { dispatch(ArticleEventV2.OpenOriginalFailed(it.message)) },
            )

            // The port owns the verdict: 「已分享」/「已复制」 is only claimed after the
            // platform surface accepted the request, and its own message is used otherwise.
            is ArticleEffectV2.Share -> dependencies.share(effect.title, effect.link).fold(
                onSuccess = { dispatch(ArticleEventV2.Shared) },
                onFailure = { dispatch(ArticleEventV2.ShareFailed(it.message)) },
            )

            is ArticleEffectV2.CopyLink -> dependencies.copyLink(effect.link).fold(
                onSuccess = { dispatch(ArticleEventV2.LinkCopied) },
                onFailure = { dispatch(ArticleEventV2.CopyLinkFailed(it.message)) },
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
                    dispatch(ArticleEventV2.Loaded(article = article, related = related))
                },
                onFailure = { error ->
                    if (token != generation) return@launch
                    dispatch(
                        ArticleEventV2.LoadFailed(error.message ?: "加载文章失败"),
                    )
                },
            )
        }
    }

    private companion object {
        const val RELATED_LIMIT = 5
    }
}
