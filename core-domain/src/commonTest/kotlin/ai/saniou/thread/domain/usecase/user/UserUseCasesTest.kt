package ai.saniou.thread.domain.usecase.user

import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.domain.usecase.support.FakeLoginRepository
import ai.saniou.thread.domain.usecase.support.FakeUserRelationRepository
import ai.saniou.thread.domain.usecase.support.FollowCall
import ai.saniou.thread.domain.usecase.support.account
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LoginSourceUseCaseTest {
    @Test
    fun forwardsSourceAndInputsAndReturnsAccount() = runTest {
        val expected = account(id = "acc9")
        val repository = FakeLoginRepository().apply { account = expected }
        val inputs = mapOf("username" to "a", "password" to "b")

        val result = LoginSourceUseCase(repository)("tieba", inputs)

        assertSame(expected, result)
        assertEquals(listOf("tieba" to inputs), repository.calls)
    }

    @Test
    fun propagatesLoginFailure() = runTest {
        val repository = object : ai.saniou.thread.domain.repository.LoginRepository {
            override suspend fun login(
                sourceId: String,
                inputs: Map<String, String>,
            ): ai.saniou.thread.domain.model.forum.Account = throw IllegalStateException("bad credentials")
        }

        val error = kotlin.test.assertFailsWith<IllegalStateException> {
            LoginSourceUseCase(repository)("nmb", emptyMap())
        }

        assertEquals("bad credentials", error.message)
    }
}

class UserRelationUseCasesTest {
    @Test
    fun profileReturnsSuccessAndForwardsIds() = runTest {
        val expected = UserRelationProfile(userId = "u9", name = "阿宅")
        val repository = FakeUserRelationRepository().apply { profileResult = Result.success(expected) }

        val result = GetUserRelationProfileUseCase(repository)("tieba", "u9")

        assertEquals(expected, result.getOrThrow())
        assertEquals(listOf("tieba" to "u9"), repository.profileCalls)
    }

    @Test
    fun profilePropagatesFailure() = runTest {
        val repository = FakeUserRelationRepository().apply {
            profileResult = Result.failure(IllegalStateException("profile private"))
        }

        val result = GetUserRelationProfileUseCase(repository)("tieba", "u9")

        assertEquals("profile private", result.exceptionOrNull()?.message)
    }

    @Test
    fun followForwardsAndReturnsResult() = runTest {
        val repository = FakeUserRelationRepository()

        val result = FollowUserUseCase(repository)("tieba", "u2")

        assertTrue(result.isSuccess)
        assertEquals(listOf(FollowCall("tieba", "u2")), repository.followCalls)
    }

    @Test
    fun followPropagatesFailure() = runTest {
        val repository = FakeUserRelationRepository().apply {
            followResult = Result.failure(IllegalStateException("blocked"))
        }

        assertEquals("blocked", FollowUserUseCase(repository)("tieba", "u2").exceptionOrNull()?.message)
    }

    @Test
    fun unfollowForwardsAndReturnsResult() = runTest {
        val repository = FakeUserRelationRepository().apply { unfollowResult = Result.success("unfollowed") }

        val result = UnfollowUserUseCase(repository)("tieba", "u3")

        assertEquals("unfollowed", result.getOrThrow())
        assertEquals(listOf(FollowCall("tieba", "u3")), repository.unfollowCalls)
    }

    @Test
    fun updateProfileForwardsRequest() = runTest {
        val repository = FakeUserRelationRepository()
        val request = ProfileEditRequest(nickName = "新昵称", intro = "简介")

        val result = UpdateUserProfileUseCase(repository)("tieba", request)

        assertTrue(result.isSuccess)
        assertEquals(listOf("tieba" to request), repository.updateCalls)
    }

    @Test
    fun uploadPortraitDefaultsContentType() = runTest {
        val repository = FakeUserRelationRepository()
        val bytes = byteArrayOf(1, 2, 3)

        UploadUserPortraitUseCase(repository)("tieba", "avatar.png", bytes)

        val call = repository.portraitCalls.single()
        assertEquals("tieba", call.sourceId)
        assertEquals("avatar.png", call.fileName)
        assertContentEquals(bytes, call.bytes)
        assertEquals("application/octet-stream", call.contentType)
    }

    @Test
    fun uploadPortraitForwardsCustomContentTypeAndFailure() = runTest {
        val repository = FakeUserRelationRepository().apply {
            portraitResult = Result.failure(IllegalArgumentException("too large"))
        }

        val result = UploadUserPortraitUseCase(repository)(
            sourceId = "tieba",
            fileName = "avatar.jpg",
            bytes = byteArrayOf(9),
            contentType = "image/jpeg",
        )

        assertEquals("too large", result.exceptionOrNull()?.message)
        assertEquals("image/jpeg", repository.portraitCalls.single().contentType)
    }
}
