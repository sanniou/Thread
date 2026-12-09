package ai.saniou.thread.feature.article

/**
 * Pure article reducer. Loading, "mark read exactly once", optimistic bookmark
 * toggling and related filtering are plain data transitions; the page and the
 * store never mutate [ArticleState] directly.
 */
object ArticleReducer {

    fun reduce(state: ArticleState, event: ArticleEvent): ArticleReduction = when (event) {
        ArticleEvent.Load, ArticleEvent.Retry -> onLoad(state)
        is ArticleEvent.Loaded -> onLoaded(state, event)
        is ArticleEvent.LoadFailed -> onLoadFailed(state, event)
        ArticleEvent.ToggleBookmark -> onToggleBookmark(state)
        is ArticleEvent.BookmarkSettled -> state.copy(
            bookmarked = event.bookmarked,
            confirmedBookmarked = event.bookmarked,
            pendingBookmark = null,
            bannerMessage = null,
        ).reduction()
        is ArticleEvent.BookmarkFailed -> state.copy(
            bookmarked = state.confirmedBookmarked,
            pendingBookmark = null,
            bannerMessage = event.message ?: "收藏状态未能保存，已还原",
        ).reduction()
        ArticleEvent.MarkUnread -> onMarkUnread(state)
        is ArticleEvent.ReadSettled -> state.copy(read = event.read).reduction()
        is ArticleEvent.ReadFailed -> state.copy(
            read = !event.attemptedRead,
            bannerMessage = event.message ?: "已读状态未能保存",
        ).reduction()
        ArticleEvent.OpenOriginal -> onOpenOriginal(state)
        ArticleEvent.OriginalOpened -> state.copy(
            bannerMessage = "已打开原文",
        ).reduction()
        is ArticleEvent.OpenOriginalFailed -> state.copy(
            bannerMessage = event.message ?: "无法打开原文",
        ).reduction()
        ArticleEvent.Share -> onShare(state)
        ArticleEvent.Shared -> state.copy(
            bannerMessage = "已分享",
        ).reduction()
        is ArticleEvent.ShareFailed -> state.copy(
            bannerMessage = event.message?.let { "分享失败：$it" } ?: "分享失败",
        ).reduction()
        ArticleEvent.CopyLink -> onCopyLink(state)
        ArticleEvent.LinkCopied -> state.copy(
            bannerMessage = "已复制链接",
        ).reduction()
        is ArticleEvent.CopyLinkFailed -> state.copy(
            bannerMessage = event.message?.let { "复制失败：$it" } ?: "复制失败",
        ).reduction()
    }

    private fun onLoad(state: ArticleState): ArticleReduction = state.copy(
        phase = if (state.article == null) ArticlePhase.Loading else ArticlePhase.Ready,
        errorMessage = null,
        bannerMessage = null,
    ).reduction(ArticleEffect.Load(state.articleId))

    private fun onLoaded(
        state: ArticleState,
        event: ArticleEvent.Loaded,
    ): ArticleReduction {
        val article = event.article
        val related = event.related
            .asSequence()
            .filter { it.id != article.id && it.id != state.articleId }
            .distinctBy { it.id }
            .toList()
        val empty = article.isEmptyContent
        val effects = mutableListOf<ArticleEffect>()

        var next = state.copy(
            article = article,
            phase = if (empty) ArticlePhase.Empty else ArticlePhase.Ready,
            errorMessage = null,
            bannerMessage = null,
            bookmarked = state.pendingBookmark ?: article.bookmarked,
            confirmedBookmarked = article.bookmarked,
            read = state.read || article.read,
            related = related,
        )
        // Opening an article marks it read once. A later reload must not emit a
        // second write, and an empty body is not a successful read.
        if (!empty && !state.readReported) {
            next = next.copy(read = true, readReported = true)
            effects += ArticleEffect.SetRead(article.id, true)
        }
        return next.reduction(*effects.toTypedArray())
    }

    private fun onLoadFailed(
        state: ArticleState,
        event: ArticleEvent.LoadFailed,
    ): ArticleReduction {
        val next = if (state.article == null) {
            state.copy(
                phase = ArticlePhase.Error,
                errorMessage = event.message,
            )
        } else {
            // Keep the loaded article readable; the failure is a banner, not a wipe.
            state.copy(
                phase = ArticlePhase.Ready,
                bannerMessage = event.message,
            )
        }
        return next.reduction()
    }

    private fun onToggleBookmark(state: ArticleState): ArticleReduction {
        val article = state.article ?: return state.reduction()
        if (state.pendingBookmark != null) return state.reduction()
        val next = !state.bookmarked
        return state.copy(
            bookmarked = next,
            pendingBookmark = next,
            bannerMessage = null,
        ).reduction(ArticleEffect.SetBookmarked(article.id, next))
    }

    private fun onMarkUnread(state: ArticleState): ArticleReduction {
        val article = state.article ?: return state.reduction()
        if (!state.read) return state.reduction()
        return state.copy(
            read = false,
            bannerMessage = null,
        ).reduction(ArticleEffect.SetRead(article.id, false))
    }

    private fun onOpenOriginal(state: ArticleState): ArticleReduction {
        val link = state.article?.link.orEmpty()
        if (link.isBlank()) return state.reduction()
        return state.reduction(ArticleEffect.OpenOriginal(link))
    }

    private fun onShare(state: ArticleState): ArticleReduction {
        val article = state.article ?: return state.reduction()
        return state.reduction(
            ArticleEffect.Share(
                title = article.title.ifBlank { article.sourceName },
                link = article.link,
            ),
        )
    }

    private fun onCopyLink(state: ArticleState): ArticleReduction {
        val link = state.article?.link.orEmpty()
        if (link.isBlank()) return state.reduction()
        return state.reduction(ArticleEffect.CopyLink(link))
    }

    private fun ArticleState.reduction(
        vararg effects: ArticleEffect,
    ): ArticleReduction = ArticleReduction(this, effects.toList())
}
