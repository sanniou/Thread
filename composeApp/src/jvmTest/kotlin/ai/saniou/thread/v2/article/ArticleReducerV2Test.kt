package ai.saniou.thread.v2.article

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure reducer coverage: load, empty/error, read-once, bookmark optimism/rollback. */
class ArticleReducerV2Test {

    private fun readyState(): ArticleStateV2 =
        ArticleReducerV2.reduce(
            ArticleStateV2(articleId = "a1"),
            ArticleEventV2.Loaded(testArticleV2()),
        ).state

    @Test
    fun loadStartsALoadingPhaseAndEmitsOneRead() {
        val reduction = ArticleReducerV2.reduce(
            ArticleStateV2(articleId = "a1"),
            ArticleEventV2.Load,
        )

        assertEquals(ArticlePhaseV2.Loading, reduction.state.phase)
        assertNull(reduction.state.article)
        assertEquals(listOf(ArticleEffectV2.Load("a1")), reduction.effects)
    }

    @Test
    fun loadedArticleBecomesReadyAndMarksReadOnce() {
        val first = ArticleReducerV2.reduce(
            ArticleStateV2(articleId = "a1"),
            ArticleEventV2.Loaded(testArticleV2()),
        )

        assertEquals(ArticlePhaseV2.Ready, first.state.phase)
        assertEquals("Slow reading in a fast feed", first.state.article?.title)
        assertTrue(first.state.read)
        assertTrue(first.state.readReported)
        assertEquals(listOf(ArticleEffectV2.SetRead("a1", true)), first.effects)

        val second = ArticleReducerV2.reduce(
            first.state,
            ArticleEventV2.Loaded(testArticleV2(bookmarked = true)),
        )
        assertTrue(second.state.read)
        assertTrue(second.state.bookmarked)
        assertEquals(emptyList(), second.effects)
    }

    @Test
    fun anEmptyArticleIsEmptyNotAnErrorAndIsNotMarkedRead() {
        val empty = testArticleV2(
            title = "",
            excerpt = "",
            blocks = emptyList(),
        )

        val reduction = ArticleReducerV2.reduce(
            ArticleStateV2(articleId = "a1"),
            ArticleEventV2.Loaded(empty),
        )

        assertEquals(ArticlePhaseV2.Empty, reduction.state.phase)
        assertFalse(reduction.state.read)
        assertEquals(emptyList(), reduction.effects)
    }

    @Test
    fun loadFailureIsAnErrorAndRetryReturnsToLoading() {
        val failed = ArticleReducerV2.reduce(
            ArticleStateV2(articleId = "a1"),
            ArticleEventV2.LoadFailed("offline"),
        )
        assertEquals(ArticlePhaseV2.Error, failed.state.phase)
        assertEquals("offline", failed.state.errorMessage)

        val retried = ArticleReducerV2.reduce(failed.state, ArticleEventV2.Retry)
        assertEquals(ArticlePhaseV2.Loading, retried.state.phase)
        assertNull(retried.state.errorMessage)
        assertEquals(listOf(ArticleEffectV2.Load("a1")), retried.effects)
    }

    @Test
    fun aFailedRefreshKeepsTheLoadedArticleAsABanner() {
        val reduction = ArticleReducerV2.reduce(
            readyState(),
            ArticleEventV2.LoadFailed("network down"),
        )

        assertEquals(ArticlePhaseV2.Ready, reduction.state.phase)
        assertEquals("network down", reduction.state.bannerMessage)
        assertTrue(reduction.state.article != null)
    }

    @Test
    fun relatedExcludesTheOpenArticleAndDuplicateIds() {
        val reduction = ArticleReducerV2.reduce(
            ArticleStateV2(articleId = "a1"),
            ArticleEventV2.Loaded(
                article = testArticleV2(id = "a1"),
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
        val toggled = ArticleReducerV2.reduce(ready, ArticleEventV2.ToggleBookmark)

        assertTrue(toggled.state.bookmarked)
        assertTrue(toggled.state.confirmedBookmarked.not())
        assertEquals(true, toggled.state.pendingBookmark)
        assertEquals(
            listOf(ArticleEffectV2.SetBookmarked("a1", true)),
            toggled.effects,
        )

        val settled = ArticleReducerV2.reduce(
            toggled.state,
            ArticleEventV2.BookmarkSettled(true),
        )
        assertTrue(settled.state.bookmarked)
        assertTrue(settled.state.confirmedBookmarked)
        assertNull(settled.state.pendingBookmark)
        assertEquals(emptyList(), settled.effects)
    }

    @Test
    fun bookmarkFailureRollsBackToTheConfirmedValue() {
        val bookmarked = readyState().copy(bookmarked = true, confirmedBookmarked = true)
        val toggled = ArticleReducerV2.reduce(bookmarked, ArticleEventV2.ToggleBookmark)
        assertFalse(toggled.state.bookmarked)

        val failed = ArticleReducerV2.reduce(
            toggled.state,
            ArticleEventV2.BookmarkFailed("write failed"),
        )

        assertTrue(failed.state.bookmarked)
        assertTrue(failed.state.confirmedBookmarked)
        assertNull(failed.state.pendingBookmark)
        assertEquals("write failed", failed.state.bannerMessage)
    }

    @Test
    fun aSecondToggleIsIgnoredWhileOneIsInFlight() {
        val toggled = ArticleReducerV2.reduce(readyState(), ArticleEventV2.ToggleBookmark)
        val again = ArticleReducerV2.reduce(toggled.state, ArticleEventV2.ToggleBookmark)

        assertEquals(toggled.state, again.state)
        assertEquals(emptyList(), again.effects)
    }

    @Test
    fun markUnreadWritesFalseOnlyWhenItWasRead() {
        val ready = readyState()
        val unread = ArticleReducerV2.reduce(ready, ArticleEventV2.MarkUnread)

        assertFalse(unread.state.read)
        assertEquals(listOf(ArticleEffectV2.SetRead("a1", false)), unread.effects)

        val again = ArticleReducerV2.reduce(unread.state, ArticleEventV2.MarkUnread)
        assertEquals(emptyList(), again.effects)
    }

    @Test
    fun readFailureRestoresThePreviousFlag() {
        val ready = readyState()
        val unread = ArticleReducerV2.reduce(ready, ArticleEventV2.MarkUnread)
        val failed = ArticleReducerV2.reduce(
            unread.state,
            ArticleEventV2.ReadFailed(attemptedRead = false, message = "disk full"),
        )

        assertTrue(failed.state.read)
        assertEquals("disk full", failed.state.bannerMessage)
    }

    @Test
    fun shareAndOpenOriginalRequireALoadedArticleWithALink() {
        val loading = ArticleStateV2(articleId = "a1")
        assertEquals(
            emptyList(),
            ArticleReducerV2.reduce(loading, ArticleEventV2.Share).effects,
        )
        assertEquals(
            emptyList(),
            ArticleReducerV2.reduce(loading, ArticleEventV2.OpenOriginal).effects,
        )
        assertEquals(
            emptyList(),
            ArticleReducerV2.reduce(loading, ArticleEventV2.ToggleBookmark).effects,
        )

        val ready = readyState()
        assertEquals(
            listOf(
                ArticleEffectV2.OpenOriginal("https://example.test/articles/a1"),
            ),
            ArticleReducerV2.reduce(ready, ArticleEventV2.OpenOriginal).effects,
        )
        assertEquals(
            listOf(
                ArticleEffectV2.Share(
                    "Slow reading in a fast feed",
                    "https://example.test/articles/a1",
                ),
            ),
            ArticleReducerV2.reduce(ready, ArticleEventV2.Share).effects,
        )
        assertEquals(
            listOf(ArticleEffectV2.CopyLink("https://example.test/articles/a1")),
            ArticleReducerV2.reduce(ready, ArticleEventV2.CopyLink).effects,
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
            ArticleReducerV2.reduce(noLink, ArticleEventV2.OpenOriginal).effects,
        )
        assertEquals(
            emptyList(),
            ArticleReducerV2.reduce(noLink, ArticleEventV2.CopyLink).effects,
        )
    }
}
