package ai.saniou.thread.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals

/** The reader list cursor is reducer state; Enter/O open the focused article. */
class ReaderRovingFocusTest {

    private val ready = ReaderReducer.reduce(
        ReaderState(),
        ReaderEvent.PageLoaded(
            query = ReaderArticleQuery(),
            items = readerTestArticles,
            totalCount = readerTestArticles.size,
            append = false,
        ),
    ).state

    private fun reduce(state: ReaderState, event: ReaderEvent): ReaderState =
        ReaderReducer.reduce(state, event).state

    private val ids = readerTestArticles.map { it.id }

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(ready, ReaderEvent.FocusNext)
        assertEquals(ids.first(), state.focusedArticleId)
        state = reduce(state, ReaderEvent.FocusNext)
        assertEquals(ids[1], state.focusedArticleId)
        state = reduce(state, ReaderEvent.FocusPrevious)
        assertEquals(ids.first(), state.focusedArticleId)
    }

    @Test
    fun edgesSelectTheLoadedFirstAndLast() {
        assertEquals(ids.first(), reduce(ready, ReaderEvent.FocusFirst).focusedArticleId)
        assertEquals(ids.last(), reduce(ready, ReaderEvent.FocusLast).focusedArticleId)
    }

    @Test
    fun enterOpensTheFocusedArticle() {
        val reduction = ReaderReducer.reduce(
            ready.copy(focusedArticleId = ids[1]),
            ReaderEvent.OpenFocused,
        )
        assertEquals(ids[1], (reduction.effects.single() as ReaderEffect.OpenArticle).articleId)
        assertEquals(ids[1], reduction.state.focusedArticleId)
    }
}
