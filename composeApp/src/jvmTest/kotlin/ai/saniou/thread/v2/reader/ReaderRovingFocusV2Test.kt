package ai.saniou.thread.v2.reader

import kotlin.test.Test
import kotlin.test.assertEquals

/** The reader list cursor is reducer state; Enter/O open the focused article. */
class ReaderRovingFocusV2Test {

    private val ready = ReaderReducerV2.reduce(
        ReaderStateV2(),
        ReaderEventV2.PageLoaded(
            query = ReaderArticleQueryV2(),
            items = readerTestArticles,
            totalCount = readerTestArticles.size,
            append = false,
        ),
    ).state

    private fun reduce(state: ReaderStateV2, event: ReaderEventV2): ReaderStateV2 =
        ReaderReducerV2.reduce(state, event).state

    private val ids = readerTestArticles.map { it.id }

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(ready, ReaderEventV2.FocusNext)
        assertEquals(ids.first(), state.focusedArticleId)
        state = reduce(state, ReaderEventV2.FocusNext)
        assertEquals(ids[1], state.focusedArticleId)
        state = reduce(state, ReaderEventV2.FocusPrevious)
        assertEquals(ids.first(), state.focusedArticleId)
    }

    @Test
    fun edgesSelectTheLoadedFirstAndLast() {
        assertEquals(ids.first(), reduce(ready, ReaderEventV2.FocusFirst).focusedArticleId)
        assertEquals(ids.last(), reduce(ready, ReaderEventV2.FocusLast).focusedArticleId)
    }

    @Test
    fun enterOpensTheFocusedArticle() {
        val reduction = ReaderReducerV2.reduce(
            ready.copy(focusedArticleId = ids[1]),
            ReaderEventV2.OpenFocused,
        )
        assertEquals(ids[1], (reduction.effects.single() as ReaderEffectV2.OpenArticle).articleId)
        assertEquals(ids[1], reduction.state.focusedArticleId)
    }
}
