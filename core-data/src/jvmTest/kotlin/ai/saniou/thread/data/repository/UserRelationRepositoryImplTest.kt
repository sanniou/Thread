package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UserRelationRepositoryImplTest {
    @Test
    fun supportedSourceRoutesEveryOperationToItsConnector() = runBlocking {
        val connector = RecordingUserRelationConnector()
        val repository = UserRelationRepositoryImpl(
            DefaultConnectorRegistry(
                sources = emptySet(),
                userRelationConnectors = setOf(connector),
            )
        )
        val request = ProfileEditRequest(nickName = "Alice", intro = "hello")

        assertEquals("u1", repository.getProfile("tieba", "u1").getOrThrow().userId)
        assertEquals("followed u1", repository.follow("tieba", "u1").getOrThrow())
        assertEquals("unfollowed u1", repository.unfollow("tieba", "u1").getOrThrow())
        assertEquals("updated", repository.updateProfile("tieba", request).getOrThrow())
        assertEquals("https://avatar.test/u1", repository.uploadPortrait("tieba", "a.png", byteArrayOf(1)).getOrThrow())

        assertEquals(listOf("profile:u1", "follow:u1", "unfollow:u1", "update:Alice", "portrait:a.png"), connector.calls)
    }

    @Test
    fun unsupportedSourceReturnsTypedFailuresForEveryOperation() = runBlocking {
        val repository = UserRelationRepositoryImpl(DefaultConnectorRegistry(sources = emptySet()))
        val request = ProfileEditRequest(nickName = "Alice", intro = "")

        val profile = repository.getProfile("ghost", "u1").exceptionOrNull()
        assertTrue(profile is UnsupportedOperationException)
        assertTrue(profile.message.orEmpty().contains("user relation"))

        val follow = repository.follow("ghost", "u1").exceptionOrNull()
        assertTrue(follow is UnsupportedOperationException)
        assertTrue(follow.message.orEmpty().contains("user follow"))

        assertTrue(repository.unfollow("ghost", "u1").exceptionOrNull() is UnsupportedOperationException)
        assertTrue(repository.updateProfile("ghost", request).exceptionOrNull() is UnsupportedOperationException)
        assertTrue(
            repository.uploadPortrait("ghost", "a.png", byteArrayOf(1)).exceptionOrNull()
                is UnsupportedOperationException,
        )
    }
}

private class RecordingUserRelationConnector : UserRelationConnector {
    override val sourceId: String = "tieba"
    val calls = mutableListOf<String>()

    override suspend fun getProfile(userId: String): Result<UserRelationProfile> {
        calls += "profile:$userId"
        return Result.success(UserRelationProfile(userId = userId, name = "Alice"))
    }

    override suspend fun follow(userId: String): Result<String> {
        calls += "follow:$userId"
        return Result.success("followed $userId")
    }

    override suspend fun unfollow(userId: String): Result<String> {
        calls += "unfollow:$userId"
        return Result.success("unfollowed $userId")
    }

    override suspend fun updateProfile(request: ProfileEditRequest): Result<String> {
        calls += "update:${request.nickName}"
        return Result.success("updated")
    }

    override suspend fun uploadPortrait(
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        calls += "portrait:$fileName"
        return Result.success("https://avatar.test/u1")
    }
}
