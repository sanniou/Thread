package ai.saniou.thread.feature.article

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure reducer coverage: load, empty/error, read-once, bookmark optimism/rollback. */
class ArticleReducerTest {

    private fun readyState(): ArticleState =
        ArticleReducer.reduce(
            ArticleState(articleId = "a1"),
            ArticleEvent.Loaded(testArticle()),
        ).state

    @Test
    fun loadStartsALoadingPhaseAndEmitsOneRead() {
        val reduction = ArticleReducer.reduce(
            ArticleState(articleId = "a1"),
            ArticleEvent.Load,
        )

        assertEquals(ArticlePhase.Loading, reduction.state.phase)
        assertNull(reduction.state.article)
        assertEquals(listOf(ArticleEffect.Load("a1")), reduction.effects)
    }

    @Test
    fun loadedArticleBecomesReadyAndMarksReadOnce() {
        val first = ArticleReducer.reduce(
            ArticleState(articleId = "a1"),
            ArticleEvent.Loaded(testArticle()),
        )

        assertEquals(ArticlePhase.Ready, first.state.phase)
        assertEquals("Slow reading in a fast feed", first.state.article?.title)
        assertTrue(first.state.read)
        assertTrue(first.state.readReported)
        assertEquals(listOf(ArticleEffect.SetRead("a1", true)), first.effects)

        val second = ArticleReducer.reduce(
            first.state,
            ArticleEvent.Loaded(testArticle(bookmarked = true)),
        )
        assertTrue(second.state.read)
        assertTrue(second.state.bookmarked)
        assertEquals(emptyList(), second.effects)
    }

    @Test
    fun anEmptyArticleIsEmptyNotAnErrorAndIsNotMarkedRead() {
        val empty = testArticle(
            title = "",
            excerpt = "",
            blocks = emptyList(),
        )

        val reduction = ArticleReducer.reduce(
            ArticleState(articleId = "a1"),
            ArticleEvent.Loaded(empty),
        )

        assertEquals(ArticlePhase.Empty, reduction.state.phase)
        assertFalse(reduction.state.read)
        assertEquals(emptyList(), reduction.effects)
    }

    @Test
    fun loadFailureIsAnErrorAndRetryReturnsToLoading() {
        val failed = ArticleReducer.reduce(
            ArticleState(articleId = "a1"),
            ArticleEvent.LoadFailed("offline"),
        )
        assertEquals(ArticlePhase.Error, failed.state.phase)
        assertEquals("offline", failed.state.errorMessage)

        val retried = ArticleReducer.reduce(failed.state, ArticleEvent.Retry)
        assertEquals(ArticlePhase.Loading, retried.state.phase)
        assertNull(retried.state.errorMessage)
        assertEquals(listOf(ArticleEffect.Load("a1")), retried.effects)
    }

    @Test
    fun aFailedRefreshKeepsTheLoadedArticleAsABanner() {
        val reduction = ArticleReducer.reduce(
            readyState(),
            ArticleEvent.LoadFailed("network down"),
        )

        assertEquals(ArticlePhase.Ready, reduction.state.phase)
        assertEquals("network down", reduction.state.bannerMessage)
        assertTrue(reduction.state.article != null)
    }

    @Test
    fun relatedExcludesTheOpenArticleAndDuplicateIds() {
        val reduction = ArticleReducer.reduce(
            ArticleState(articleId = "a1"),
            ArticleEvent.Loaded(
                article = testArticle(id = "a1"),
                related = listOf(
                    testArticleSummary("a1"),
                    testArticleSummary("a2"),
                    testArticleSummary("a2"),
                    testArticleSummary("a3"),
                ),
            ),
        )

        assertEquals(listOf("a2", "a3"), reduction.state.related.map { it.id })
    }

    @Test
    fun bookmarkToggleIsOptimisticThenConfirmed() {
        val ready = readyState()
        val toggled = ArticleReducer.reduce(ready, ArticleEvent.ToggleBookmark)

        assertTrue(toggled.state.bookmarked)
        assertTrue(toggled.state.confirmedBookmarked.not())
        assertEquals(true, toggled.state.pendingBookmark)
        assertEquals(
            listOf(ArticleEffect.SetBookmarked("a1", true)),
            toggled.effects,
        )

        val settled = ArticleReducer.reduce(
            toggled.state,
            ArticleEvent.BookmarkSettled(true),
        )
        assertTrue(settled.state.bookmarked)
        assertTrue(settled.state.confirmedBookmarked)
        assertNull(settled.state.pendingBookmark)
        assertEquals(emptyList(), settled.effects)
    }

    @Test
    fun bookmarkFailureRollsBackToTheConfirmedValue() {
        val bookmarked = readyState().copy(bookmarked = true, confirmedBookmarked = true)
        val toggled = ArticleReducer.reduce(bookmarked, ArticleEvent.ToggleBookmark)
        assertFalse(toggled.state.bookmarked)

        val failed = ArticleReducer.reduce(
            toggled.state,
            ArticleEvent.BookmarkFailed("write failed"),
        )

        assertTrue(failed.state.bookmarked)
        assertTrue(failed.state.confirmedBookmarked)
        assertNull(failed.state.pendingBookmark)
        assertEquals("write failed", failed.state.bannerMessage)
    }

    @Test
    fun aSecondToggleIsIgnoredWhileOneIsInFlight() {
        val toggled = ArticleReducer.reduce(readyState(), ArticleEvent.ToggleBookmark)
        val again = ArticleReducer.reduce(toggled.state, ArticleEvent.ToggleBookmark)

        assertEquals(toggled.state, again.state)
        assertEquals(emptyList(), again.effects)
    }

    @Test
    fun markUnreadWritesFalseOnlyWhenItWasRead() {
        val ready = readyState()
        val unread = ArticleReducer.reduce(ready, ArticleEvent.MarkUnread)

        assertFalse(unread.state.read)
        assertEquals(listOf(ArticleEffect.SetRead("a1", false)), unread.effects)

        val again = ArticleReducer.reduce(unread.state, ArticleEvent.MarkUnread)
        assertEquals(emptyList(), again.effects)
    }

    @Test
    fun readFailureRestoresThePreviousFlag() {
        val ready = readyState()
        val unread = ArticleReducer.reduce(ready, ArticleEvent.MarkUnread)
        val failed = ArticleReducer.reduce(
            unread.state,
            ArticleEvent.ReadFailed(attemptedRead = false, message = "disk full"),
        )

        assertTrue(failed.state.read)
        assertEquals("disk full", failed.state.bannerMessage)
    }

    @Test
    fun shareAndOpenOriginalRequireALoadedArticleWithALink() {
        val loading = ArticleState(articleId = "a1")
        assertEquals(
            emptyList(),
            ArticleReducer.reduce(loading, ArticleEvent.Share).effects,
        )
        assertEquals(
            emptyList(),
            ArticleReducer.reduce(loading, ArticleEvent.OpenOriginal).effects,
        )
        assertEquals(
            emptyList(),
            ArticleReducer.reduce(loading, ArticleEvent.ToggleBookmark).effects,
        )

        val ready = readyState()
        assertEquals(
            listOf(
                ArticleEffect.OpenOriginal("https://example.test/articles/a1"),
            ),
            ArticleReducer.reduce(ready, ArticleEvent.OpenOriginal).effects,
        )
        assertEquals(
            listOf(
                ArticleEffect.Share(
                    "Slow reading in a fast feed",
                    "https://example.test/articles/a1",
                ),
            ),
            ArticleReducer.reduce(ready, ArticleEvent.Share).effects,
        )
        assertEquals(
            listOf(ArticleEffect.CopyLink("https://example.test/articles/a1")),
            ArticleReducer.reduce(ready, ArticleEvent.CopyLink).effects,
        )
    }

    @Test
    fun anArticleWithoutALinkHasNoOriginalOrCopyEffect() {
        val noLink = readyState().let { state ->
            state.copy(article = state.article?.copy(link = ""))
        }

        assertFalse(noLink.canOpenOriginal)
        assertEquals(
            emptyList(),
            ArticleReducer.reduce(noLink, ArticleEvent.OpenOriginal).effects,
        )
        assertEquals(
            emptyList(),
            ArticleReducer.reduce(noLink, ArticleEvent.CopyLink).effects,
        )
    }
}
