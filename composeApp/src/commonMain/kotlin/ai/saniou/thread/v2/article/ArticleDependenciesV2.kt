package ai.saniou.thread.v2.article

/**
 * The narrow port the article reader needs. The production adapter maps
 * `ReaderRepository` to this; previews and tests supply fakes.
 *
 * `load` returning a failure is a real error (missing row / read failure), while
 * a loaded article with no body is [ArticlePhaseV2.Empty]. `related` never throws
 * in the store: a failing related read degrades to an empty list.
 */
interface ArticleDependenciesV2 {
    suspend fun load(articleId: String): Result<ArticleV2>

    suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit>

    suspend fun setRead(articleId: String, read: Boolean): Result<Unit>

    suspend fun related(articleId: String, limit: Int): List<ArticleSummaryV2>

    /**
     * Opens the article's original page in the platform browser.
     *
     * Failure is reported; success means the platform surface accepted the URL.
     */
    fun openOriginal(link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入外部浏览器"))

    /**
     * Hands the article to the platform share surface.
     *
     * Failure is reported; success only means the share surface was opened (the
     * platform does not tell us whether the user completed it).
     */
    fun share(title: String, link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))

    /** Clipboard write; failure is reported instead of the page claiming 「已复制」. */
    fun copyLink(link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /** Honest no-op port used by shell tests that never open the article route. */
    companion object {
        val Empty: ArticleDependenciesV2 = object : ArticleDependenciesV2 {
            override suspend fun load(articleId: String): Result<ArticleV2> =
                Result.failure(UnsupportedOperationException("文章读取尚未接入"))

            override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> =
                Result.failure(UnsupportedOperationException("收藏写入尚未接入"))

            override suspend fun setRead(articleId: String, read: Boolean): Result<Unit> =
                Result.failure(UnsupportedOperationException("已读写入尚未接入"))

            override suspend fun related(articleId: String, limit: Int): List<ArticleSummaryV2> =
                emptyList()

            override fun openOriginal(link: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("外部浏览器尚未接入"))

            override fun share(title: String, link: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("分享尚未接入"))

            override fun copyLink(link: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("剪贴板尚未接入"))
        }
    }
}
