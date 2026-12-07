package ai.saniou.thread.v2.article

/**
 * Pure article reducer. Loading, "mark read exactly once", optimistic bookmark
 * toggling and related filtering are plain data transitions; the page and the
 * store never mutate [ArticleStateV2] directly.
 */
object ArticleReducerV2 {

    fun reduce(state: ArticleStateV2, event: ArticleEventV2): ArticleReductionV2 = when (event) {
        ArticleEventV2.Load, ArticleEventV2.Retry -> onLoad(state)
        is ArticleEventV2.Loaded -> onLoaded(state, event)
        is ArticleEventV2.LoadFailed -> onLoadFailed(state, event)
        ArticleEventV2.ToggleBookmark -> onToggleBookmark(state)
        is ArticleEventV2.BookmarkSettled -> state.copy(
            bookmarked = event.bookmarked,
            confirmedBookmarked = event.bookmarked,
            pendingBookmark = null,
            bannerMessage = null,
        ).reduction()
        is ArticleEventV2.BookmarkFailed -> state.copy(
            bookmarked = state.confirmedBookmarked,
            pendingBookmark = null,
            bannerMessage = event.message ?: "收藏状态未能保存，已还原",
        ).reduction()
        ArticleEventV2.MarkUnread -> onMarkUnread(state)
        is ArticleEventV2.ReadSettled -> state.copy(read = event.read).reduction()
        is ArticleEventV2.ReadFailed -> state.copy(
            read = !event.attemptedRead,
            bannerMessage = event.message ?: "已读状态未能保存",
        ).reduction()
        ArticleEventV2.OpenOriginal -> onOpenOriginal(state)
        ArticleEventV2.OriginalOpened -> state.copy(
            bannerMessage = "已打开原文",
        ).reduction()
        is ArticleEventV2.OpenOriginalFailed -> state.copy(
            bannerMessage = event.message ?: "无法打开原文",
        ).reduction()
        ArticleEventV2.Share -> onShare(state)
        ArticleEventV2.Shared -> state.copy(
            bannerMessage = "已分享",
        ).reduction()
        is ArticleEventV2.ShareFailed -> state.copy(
            bannerMessage = event.message?.let { "分享失败：$it" } ?: "分享失败",
        ).reduction()
        ArticleEventV2.CopyLink -> onCopyLink(state)
        ArticleEventV2.LinkCopied -> state.copy(
            bannerMessage = "已复制链接",
        ).reduction()
        is ArticleEventV2.CopyLinkFailed -> state.copy(
            bannerMessage = event.message?.let { "复制失败：$it" } ?: "复制失败",
        ).reduction()
    }

    private fun onLoad(state: ArticleStateV2): ArticleReductionV2 = state.copy(
        phase = if (state.article == null) ArticlePhaseV2.Loading else ArticlePhaseV2.Ready,
        errorMessage = null,
        bannerMessage = null,
    ).reduction(ArticleEffectV2.Load(state.articleId))

    private fun onLoaded(
        state: ArticleStateV2,
        event: ArticleEventV2.Loaded,
    ): ArticleReductionV2 {
        val article = event.article
        val related = event.related
            .asSequence()
            .filter { it.id != article.id && it.id != state.articleId }
            .distinctBy { it.id }
            .toList()
        val empty = article.isEmptyContent
        val effects = mutableListOf<ArticleEffectV2>()

        var next = state.copy(
            article = article,
            phase = if (empty) ArticlePhaseV2.Empty else ArticlePhaseV2.Ready,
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
            effects += ArticleEffectV2.SetRead(article.id, true)
        }
        return next.reduction(*effects.toTypedArray())
    }

    private fun onLoadFailed(
        state: ArticleStateV2,
        event: ArticleEventV2.LoadFailed,
    ): ArticleReductionV2 {
        val next = if (state.article == null) {
            state.copy(
                phase = ArticlePhaseV2.Error,
                errorMessage = event.message,
            )
        } else {
            // Keep the loaded article readable; the failure is a banner, not a wipe.
            state.copy(
                phase = ArticlePhaseV2.Ready,
                bannerMessage = event.message,
            )
        }
        return next.reduction()
    }

    private fun onToggleBookmark(state: ArticleStateV2): ArticleReductionV2 {
        val article = state.article ?: return state.reduction()
        if (state.pendingBookmark != null) return state.reduction()
        val next = !state.bookmarked
        return state.copy(
            bookmarked = next,
            pendingBookmark = next,
            bannerMessage = null,
        ).reduction(ArticleEffectV2.SetBookmarked(article.id, next))
    }

    private fun onMarkUnread(state: ArticleStateV2): ArticleReductionV2 {
        val article = state.article ?: return state.reduction()
        if (!state.read) return state.reduction()
        return state.copy(
            read = false,
            bannerMessage = null,
        ).reduction(ArticleEffectV2.SetRead(article.id, false))
    }

    private fun onOpenOriginal(state: ArticleStateV2): ArticleReductionV2 {
        val link = state.article?.link.orEmpty()
        if (link.isBlank()) return state.reduction()
        return state.reduction(ArticleEffectV2.OpenOriginal(link))
    }

    private fun onShare(state: ArticleStateV2): ArticleReductionV2 {
        val article = state.article ?: return state.reduction()
        return state.reduction(
            ArticleEffectV2.Share(
                title = article.title.ifBlank { article.sourceName },
                link = article.link,
            ),
        )
    }

    private fun onCopyLink(state: ArticleStateV2): ArticleReductionV2 {
        val link = state.article?.link.orEmpty()
        if (link.isBlank()) return state.reduction()
        return state.reduction(ArticleEffectV2.CopyLink(link))
    }

    private fun ArticleStateV2.reduction(
        vararg effects: ArticleEffectV2,
    ): ArticleReductionV2 = ArticleReductionV2(this, effects.toList())
}
