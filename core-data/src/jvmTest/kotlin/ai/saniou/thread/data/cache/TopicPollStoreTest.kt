package ai.saniou.thread.data.cache

import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The poll sidecar: `Topic` rows have no poll column, so a cached read must get the poll
 * back from [TopicPollStore] or the reader would show `hasPoll = true` with no card.
 */
class TopicPollStoreTest {

    private fun poll(id: String = "tieba:thread:t1:poll") = Poll(
        id = id,
        title = "标题",
        options = listOf(
            PollOption(id = "1", text = "A", votes = 3, percent = 60f),
            PollOption(id = "2", text = "B", votes = 2, percent = 40f, imageUrl = "https://img.example/b.png"),
        ),
        totalVotes = 5,
        isMultiSelect = true,
        isExpired = true,
        userVotedOptions = listOf("1", "2"),
    )

    @Test
    fun roundTripsEveryFieldTheReaderDraws() = runBlocking {
        TestDb().use { db ->
            val store = TopicPollStore(db.database)
            store.save("tieba", "t1", poll())

            val restored = store.get("tieba", "t1")

            assertEquals(poll(), restored)
        }
    }

    @Test
    fun savingNullClearsTheEntrySoARemovedPollDoesNotLinger() = runBlocking {
        TestDb().use { db ->
            val store = TopicPollStore(db.database)
            store.save("tieba", "t1", poll())
            store.save("tieba", "t1", null)

            assertNull(store.get("tieba", "t1"))
        }
    }

    @Test
    fun pollsAreKeptPerSourceAndTopic() = runBlocking {
        TestDb().use { db ->
            val store = TopicPollStore(db.database)
            store.save("tieba", "t1", poll("tieba:thread:t1:poll"))

            assertNull(store.get("tieba", "t2"))
            assertNull(store.get("nmb", "t1"))
        }
    }

    @Test
    fun corruptStoredJsonReadsAsNoPollInsteadOfThrowing() = runBlocking {
        TestDb().use { db ->
            val store = TopicPollStore(db.database)
            store.save("tieba", "t1", poll())
            db.database.keyValueQueries.insertKeyValue("topic-poll:tieba:t1", "{not json")

            assertNull(store.get("tieba", "t1"))
        }
    }

    @Test
    fun theStoredKeyIsNamespacedUnderTopicPoll() = runBlocking {
        TestDb().use { db ->
            TopicPollStore(db.database).save("tieba", "t1", poll())

            val keys = db.database.keyValueQueries
                .getKeyValue("topic-poll:tieba:t1")
                .executeAsOneOrNull()

            assertTrue(keys != null && keys.content.contains("\"totalVotes\":5"))
        }
    }
}
