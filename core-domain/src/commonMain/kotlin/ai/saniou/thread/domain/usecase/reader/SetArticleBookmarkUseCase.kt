package ai.saniou.thread.domain.usecase.reader

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import kotlin.time.Clock

/**
 * Sets (not toggles) the Reader bookmark state of one article and keeps the
 * Library bookmark row in step.
 *
 * The two surfaces are two tables:
 * - `ArticleEntity.isBookmarked` / `ArticleUserState.isBookmarked` (Reader)
 * - `Bookmark` with `sourceType = "article"` and id `article_{articleId}` (Library)
 *
 * Screens may call this with the state they observed after a reload (the v2
 * article reader loads `isBookmarked` with the article), so it must be
 * idempotent and must not flip. Bookmarking re-creates the Library row from the
 * current article title; unbookmarking deletes only the conventional id.
 */
class SetArticleBookmarkUseCase(
    private val repository: ReaderRepository,
    private val bookmarkRepository: BookmarkRepository,
) {
    suspend operator fun invoke(id: String, bookmarked: Boolean) {
        repository.markArticleAsBookmarked(id, bookmarked)

        if (bookmarked) {
            val article = repository.getArticle(id) ?: return
            bookmarkRepository.addBookmark(
                Bookmark.Quote(
                    id = bookmarkId(id),
                    createdAt = Clock.System.now(),
                    tags = emptyList(),
                    content = article.title,
                    sourceId = article.id,
                    sourceType = "article",
                ),
            )
        } else {
            bookmarkRepository.removeBookmark(bookmarkId(id))
        }
    }

    companion object {
        /** Library row id convention shared by the writer and the Library reader. */
        fun bookmarkId(articleId: String): String = "article_$articleId"
    }
}
