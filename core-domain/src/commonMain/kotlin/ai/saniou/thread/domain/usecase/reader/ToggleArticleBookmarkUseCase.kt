package ai.saniou.thread.domain.usecase.reader

import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ReaderRepository

/**
 * Flips the Reader bookmark state of one article.
 *
 * The write itself lives in [SetArticleBookmarkUseCase]; this use case only
 * reads the caller's current status and inverts it, so both entry points share
 * the Library/Reader sync rules.
 */
class ToggleArticleBookmarkUseCase(
    private val repository: ReaderRepository,
    private val bookmarkRepository: BookmarkRepository,
) {
    private val setArticleBookmark = SetArticleBookmarkUseCase(repository, bookmarkRepository)

    suspend operator fun invoke(id: String, currentStatus: Boolean) {
        setArticleBookmark(id, !currentStatus)
    }
}
