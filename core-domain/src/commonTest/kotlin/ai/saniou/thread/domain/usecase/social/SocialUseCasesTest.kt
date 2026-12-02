package ai.saniou.thread.domain.usecase.social

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.usecase.support.FakeSocialRepository
import ai.saniou.thread.domain.usecase.support.SocialInteractCall
import ai.saniou.thread.domain.usecase.support.SocialRefreshCall
import ai.saniou.thread.domain.usecase.support.socialPost
import ai.saniou.thread.domain.usecase.support.socialSource
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SocialUseCasesTest {
    @Test
    fun observeSourcesReturnsRepositoryFlow() = runTest {
        val expected = listOf(socialSource())
        val repository = FakeSocialRepository().apply { sourcesFlow = flowOf(expected) }

        val result = ObserveSocialSourcesUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
    }

    @Test
    fun saveSourceDefaultsToNoAccessToken() = runTest {
        val repository = FakeSocialRepository()
        val source = socialSource(id = "bluesky", displayName = "Bluesky")

        SaveSocialSourceUseCase(repository)(source)

        assertEquals(listOf<Pair<ai.saniou.thread.domain.model.social.SocialSourceDescriptor, String?>>(source to null), repository.upserted)
    }

    @Test
    fun saveSourceForwardsAccessToken() = runTest {
        val repository = FakeSocialRepository()
        val source = socialSource()

        SaveSocialSourceUseCase(repository)(source, accessToken = "token-1")

        assertEquals(listOf<Pair<ai.saniou.thread.domain.model.social.SocialSourceDescriptor, String?>>(source to "token-1"), repository.upserted)
    }

    @Test
    fun removeSourceForwardsId() = runTest {
        val repository = FakeSocialRepository()

        RemoveSocialSourceUseCase(repository)("mastodon")

        assertEquals(listOf("mastodon"), repository.removedIds)
    }

    @Test
    fun loadOlderRequestsOlderCursorDirection() = runTest {
        val report = SocialRefreshReport(refreshedSourceIds = setOf("mastodon"))
        val repository = FakeSocialRepository().apply { refreshReport = report }

        val result = LoadOlderSocialTimelineUseCase(repository)(setOf("mastodon"))

        assertEquals(report, result)
        assertEquals(
            listOf(SocialRefreshCall(setOf("mastodon"), CursorDirection.OLDER)),
            repository.refreshCalls,
        )
    }

    @Test
    fun loadOlderDefaultsToAllSources() = runTest {
        val repository = FakeSocialRepository()

        LoadOlderSocialTimelineUseCase(repository)()

        assertEquals(listOf(SocialRefreshCall(null, CursorDirection.OLDER)), repository.refreshCalls)
    }

    @Test
    fun interactForwardsPostIdentityAndState() = runTest {
        val post = socialPost(id = "sp7", sourceId = "mastodon")
        val updated = socialPost(id = "sp7", sourceId = "mastodon")
        val repository = FakeSocialRepository().apply { interactResult = Result.success(updated) }

        val result = InteractWithSocialPostUseCase(repository)(
            post = post,
            interaction = SocialInteraction.LIKE,
            enabled = true,
        )

        assertSame(updated, result.getOrThrow())
        assertEquals(
            listOf(SocialInteractCall("mastodon", "sp7", SocialInteraction.LIKE, true)),
            repository.interactCalls,
        )
    }

    @Test
    fun interactPropagatesFailure() = runTest {
        val repository = FakeSocialRepository().apply {
            interactResult = Result.failure(IllegalStateException("rate limited"))
        }

        val result = InteractWithSocialPostUseCase(repository)(
            post = socialPost(),
            interaction = SocialInteraction.REPOST,
            enabled = false,
        )

        assertEquals("rate limited", result.exceptionOrNull()?.message)
        assertTrue(!repository.interactCalls.single().enabled)
    }

    @Test
    fun getPostForwardsIdsAndCanReturnNull() = runTest {
        val repository = FakeSocialRepository().apply { post = null }

        val result = GetSocialPostUseCase(repository)("mastodon", "missing")

        assertNull(result)
        assertEquals(listOf("mastodon" to "missing"), repository.postCalls)
    }
}
