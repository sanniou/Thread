package ai.saniou.forum.ui.components

import ai.saniou.thread.domain.source.SearchSuggestion
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchSuggestionLabelTest {

    @Test
    fun forumSuggestionCarriesForumSuffix() {
        val label = suggestionLabel(
            SearchSuggestion(text = "kotlin", sourceId = "tieba", isForum = true),
            forumSuffix = "吧",
        )

        assertEquals("kotlin · 吧", label)
    }

    @Test
    fun keywordSuggestionStaysPlain() {
        val label = suggestionLabel(
            SearchSuggestion(text = "kotlin 协程", sourceId = "tieba"),
            forumSuffix = "吧",
        )

        assertEquals("kotlin 协程", label)
    }

    @Test
    fun reportReasonsHaveUniqueStableIds() {
        val ids = ReportReason.entries.map { it.id }

        assertEquals(ids.size, ids.distinct().size)
        assertEquals(listOf("ad", "porn", "illegal", "abuse", "other"), ids)
    }
}
