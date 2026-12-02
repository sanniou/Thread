package ai.saniou.thread.data.repository

import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.data.source.tieba.TiebaChannelMembership
import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.model.forum.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoriteRepositoryImplTest {
    @Test
    fun favoriteTogglePersistsChannelAndIsFavoriteReflectsIt() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            val channel = channel("4", "综合版")
            db.database.channelQueries.insertChannel(channel.toEntity())

            assertFalse(repository.isFavorite("nmb", "4").first())
            assertTrue(repository.getFavoriteChannels("nmb").first().isEmpty())

            repository.toggleFavorite("nmb", channel)

            assertTrue(repository.isFavorite("nmb", "4").first())
            val favorites = repository.getFavoriteChannels("nmb").first()
            assertEquals(listOf("4"), favorites.map(Channel::id))
            assertEquals("综合版", favorites.single().name)
            assertEquals("nmb", favorites.single().sourceId)

            repository.toggleFavorite("nmb", channel)
            assertFalse(repository.isFavorite("nmb", "4").first())
            assertTrue(repository.getFavoriteChannels("nmb").first().isEmpty())
        }
    }

    @Test
    fun favoritesAreScopedPerSourceAndMissingChannelRowsAreIgnoredByJoin() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            val first = channel("4", "First", sourceId = "nmb")
            val second = channel("5", "Second", sourceId = "other")
            db.database.channelQueries.insertChannel(first.toEntity())
            db.database.channelQueries.insertChannel(second.toEntity())

            repository.toggleFavorite("nmb", first)
            repository.toggleFavorite("other", second)

            assertEquals(listOf("4"), repository.getFavoriteChannels("nmb").first().map { it.id })
            assertEquals(listOf("5"), repository.getFavoriteChannels("other").first().map { it.id })
            assertFalse(repository.isFavorite("nmb", "5").first())
            assertTrue(repository.isFavorite("other", "5").first())
        }
    }

    private fun repository(db: TestDb): FavoriteRepositoryImpl = FavoriteRepositoryImpl(
        db = db.database,
        tiebaMembership = TiebaChannelMembership(
            api = unimplementedProxy<MiniTiebaApi>(),
            webApi = unimplementedProxy<WebTiebaApi>(),
            parameterProvider = TiebaParameterProvider(NoopAccountRepository()),
        ),
    )

    private fun channel(id: String, name: String, sourceId: String = "nmb") = Channel(
        id = id,
        name = name,
        displayName = name,
        description = "description",
        descriptionText = null,
        groupId = "group",
        groupName = "Group",
        sourceName = sourceId,
        sourceId = sourceId,
        sort = 0,
        topicCount = 1,
        postCount = 2,
        autoDelete = 0,
    )
}
