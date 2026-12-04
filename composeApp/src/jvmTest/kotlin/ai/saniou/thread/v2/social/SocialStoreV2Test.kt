package ai.saniou.thread.v2.social

import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Store-level routing of a load-more failure: a load-more runs a `Sync` effect,
 * but its failure must be reduced as an append failure. Otherwise a stale token
 * would never restart and a transient failure would lose the retry anchor.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SocialStoreV2Test {

    @Test
    fun aStaleAnchorOnLoadMoreRestartsTheFirstPage() = runTest {
        val dependencies = FakeSocialDependencies(
            onSync = { _, _ ->
                Result.failure(StalePageToken("the cache scope changed"))
            },
        )
        val store = SocialStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = loadedState(),
        )

        store.dispatch(SocialEventV2.LoadMore)
        advanceUntilIdle()

        // The reducer restarted with a non-append Load at Start.
        assertEquals(PageAnchor.Start, dependencies.loads.single().anchor)
        assertNull(store.state.value.nextToken)
    }

    @Test
    fun aTransientLoadMoreFailureKeepsTheTokenForRetry() = runTest {
        val token = PageToken("keep-me")
        val dependencies = FakeSocialDependencies(
            onSync = { _, _ -> Result.failure(IllegalStateException("网络不可用")) },
        )
        val store = SocialStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = loadedState(token),
        )

        store.dispatch(SocialEventV2.LoadMore)
        advanceUntilIdle()

        assertEquals(token, store.state.value.nextToken)
        assertEquals("网络不可用", store.state.value.loadMoreError)
        assertEquals(0, dependencies.loads.size, "a failed append must not restart page one")
    }

    private fun loadedState(token: PageToken = PageToken("initial")) = SocialStateV2(
        sources = listOf(SocialSourceV2(SOCIAL_SOURCE_ID, "Mastodon 实例")),
        items = listOf(testSocialPostV2()),
        phase = SocialLoadPhaseV2.Ready,
        nextToken = token,
        hasMore = true,
    )
}
