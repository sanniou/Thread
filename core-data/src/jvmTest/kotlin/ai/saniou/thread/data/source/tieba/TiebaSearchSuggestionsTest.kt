package ai.saniou.thread.data.source.tieba

import com.huanchengfly.tieba.post.api.models.protos.CommonRequest
import com.huanchengfly.tieba.post.api.models.protos.Error
import com.huanchengfly.tieba.post.api.models.protos.ForumInfo
import com.huanchengfly.tieba.post.api.models.protos.RecommendForumInfo
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugResponse
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugResponseData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TiebaSearchSuggestionsTest {

    @Test
    fun buildSearchSugRequest_trimsWordAndMapsForumFlag() {
        val thread = buildSearchSugRequest(CommonRequest(), "  kotlin  ", isForum = false)
        val forum = buildSearchSugRequest(CommonRequest(), "kotlin", isForum = true)

        assertEquals("kotlin", thread.data_?.word)
        assertEquals("0", thread.data_?.isforum)
        assertEquals("1", forum.data_?.isforum)
    }

    @Test
    fun mapsKeywordsAndForumCardsWithoutDuplicates() {
        val response = SearchSugResponse(
            data_ = SearchSugResponseData(
                list = listOf("kotlin 协程", " ", "kotlin"),
                forum_card = RecommendForumInfo(forum_id = 91, forum_name = "kotlin"),
                forum_list = listOf(
                    ForumInfo(forum_id = 91, forum_name = "kotlin"),
                    ForumInfo(forum_id = 0, forum_name = ""),
                ),
            ),
        )

        val suggestions = mapSearchSugResponse(response, TiebaMapper.SOURCE_ID)

        assertEquals(
            listOf("kotlin 协程", "kotlin"),
            suggestions.filterNot { it.isForum }.map { it.text },
        )
        assertEquals(
            listOf("kotlin"),
            suggestions.filter { it.isForum }.map { it.text },
        )
        assertEquals(1, suggestions.count { it.isForum })
        assertTrue(suggestions.first { it.isForum }.channelId == "91")
        assertTrue(suggestions.all { it.sourceId == TiebaMapper.SOURCE_ID })
        assertEquals(TiebaMapper.SOURCE_NAME, suggestions.first().sourceName)
    }

    @Test
    fun emptyDataYieldsNoSuggestions() {
        assertTrue(mapSearchSugResponse(SearchSugResponse(), TiebaMapper.SOURCE_ID).isEmpty())
    }

    @Test
    fun rejectsNonZeroErrorCodeWithServerMessage() {
        val response = SearchSugResponse(
            error = Error(error_code = 4, error_msg = "签到失败"),
            data_ = SearchSugResponseData(list = listOf("should not leak")),
        )

        val error = assertFailsWith<IllegalStateException> {
            mapSearchSugResponse(response, TiebaMapper.SOURCE_ID)
        }
        assertEquals("签到失败", error.message)
    }
}
