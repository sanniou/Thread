package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.UserContentConnector
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Boundary tests for [UserContentRepositoryImpl]: user topics/comments are routed through the
 * connector registry by source id, with an empty page for sources without the capability.
 */
class UserContentRepositoryImplTest {

    @Test
    fun userContentIsRoutedToTheRegisteredConnector() = runBlocking {
        val connector = UserContentFakeConnector("tieba")
        val repository = UserContentRepositoryImpl(
            DefaultConnectorRegistry(sources = emptySet(), userContentConnectors = setOf(connector)),
        )

        val topics = repository.getUserTopics("tieba", "user-1").first()
        val comments = repository.getUserComments("tieba", "user-1").first()

        assertEquals(listOf("tieba" to "user-1"), connector.topicCalls)
        assertEquals(listOf("tieba" to "user-1"), connector.commentCalls)
        assertTrue(topics === connector.topics)
        assertTrue(comments === connector.comments)
    }

    @Test
    fun unknownSourcesFallBackToAnEmptyPage() = runBlocking {
        val repository = UserContentRepositoryImpl(
            DefaultConnectorRegistry(
                sources = emptySet(),
                userContentConnectors = setOf(UserContentFakeConnector("tieba")),
            ),
        )

        // The fallback emits exactly one empty page instead of failing.
        val pages = mutableListOf<PagingData<Topic>>()
        repository.getUserTopics("nmb", "user-1").collect { pages += it }
        repository.getUserComments("nmb", "user-1").first()

        assertEquals(1, pages.size)
    }

    private class UserContentFakeConnector(
        override val sourceId: String,
    ) : UserContentConnector {
        val topics = PagingData.empty<Topic>()
        val comments = PagingData.empty<Comment>()
        val topicCalls = mutableListOf<Pair<String, String>>()
        val commentCalls = mutableListOf<Pair<String, String>>()

        override fun getUserTopics(userId: String): Flow<PagingData<Topic>> {
            topicCalls += sourceId to userId
            return flowOf(topics)
        }

        override fun getUserComments(userId: String): Flow<PagingData<Comment>> {
            commentCalls += sourceId to userId
            return flowOf(comments)
        }
    }
}
