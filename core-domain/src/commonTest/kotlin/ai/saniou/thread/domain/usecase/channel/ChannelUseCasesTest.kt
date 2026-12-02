package ai.saniou.thread.domain.usecase.channel

import ai.saniou.thread.domain.usecase.support.ChannelTopicsPagingCall
import ai.saniou.thread.domain.usecase.support.FakeChannelActionRepository
import ai.saniou.thread.domain.usecase.support.FakeChannelRepository
import ai.saniou.thread.domain.usecase.support.FakeFavoriteRepository
import ai.saniou.thread.domain.usecase.support.RecentChannelsCall
import ai.saniou.thread.domain.usecase.support.channel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ChannelQueryUseCasesTest {
    @Test
    fun channelsDelegatesSourceIdAndReturnsFlow() = runTest {
        val expected = listOf(channel())
        val repository = FakeChannelRepository().apply { channelsFlow = flowOf(expected) }

        val result = GetChannelsUseCase(repository)("nmb").toList()

        assertEquals(listOf(expected), result)
        assertEquals(listOf("nmb"), repository.channelsCalls)
    }

    @Test
    fun channelDetailForwardsIds() = runTest {
        val expected = channel(id = "c7")
        val repository = FakeChannelRepository().apply { channelDetailFlow = flowOf(expected) }

        val result = GetChannelDetailUseCase(repository)("nmb", "c7").toList()

        assertEquals(listOf(expected), result)
        assertEquals(listOf("nmb" to "c7"), repository.channelDetailCalls)
    }

    @Test
    fun channelNameForwardsIds() = runTest {
        val repository = FakeChannelRepository().apply { channelNameFlow = flowOf("测试吧") }

        val result = GetChannelNameUseCase(repository)("tieba", "42").toList()

        assertEquals(listOf("测试吧"), result)
        assertEquals(listOf("tieba" to "42"), repository.channelNameCalls)
    }

    @Test
    fun channelTopicsPagingForwardsDefaults() = runTest {
        val repository = FakeChannelRepository()

        val flow = GetChannelTopicsPagingUseCase(repository)(
            sourceId = "nmb",
            channelId = "c1",
            isTimeline = false,
        )

        assertSame(repository.topicsPagingFlow, flow)
        assertEquals(
            listOf(ChannelTopicsPagingCall("nmb", "c1", isTimeline = false, initialPage = 1)),
            repository.topicsPagingCalls,
        )
    }

    @Test
    fun channelTopicsPagingForwardsExplicitPageAndTimelineFlag() = runTest {
        val repository = FakeChannelRepository()

        GetChannelTopicsPagingUseCase(repository)(
            sourceId = "tieba",
            channelId = "42",
            isTimeline = true,
            initialPage = 5,
        )

        assertEquals(
            listOf(ChannelTopicsPagingCall("tieba", "42", isTimeline = true, initialPage = 5)),
            repository.topicsPagingCalls,
        )
    }

    @Test
    fun recentChannelsForwardsDefaultLimit() = runTest {
        val expected = listOf(channel())
        val repository = FakeChannelRepository().apply { recentChannelsFlow = flowOf(expected) }

        val result = GetRecentChannelsUseCase(repository)("nmb").toList()

        assertEquals(listOf(expected), result)
        assertEquals(listOf(RecentChannelsCall("nmb", 5)), repository.recentCalls)
    }

    @Test
    fun recentChannelsForwardsCustomLimit() = runTest {
        val repository = FakeChannelRepository()

        GetRecentChannelsUseCase(repository)("nmb", limit = 12)

        assertEquals(listOf(RecentChannelsCall("nmb", 12)), repository.recentCalls)
    }

    @Test
    fun lastOpenedChannelReturnsRepositoryValue() = runTest {
        val expected = channel(id = "c8")
        val repository = FakeChannelRepository().apply { lastOpenedChannel = expected }

        assertEquals(expected, GetLastOpenedChannelUseCase(repository)())
    }

    @Test
    fun lastOpenedChannelCanBeNull() = runTest {
        val repository = FakeChannelRepository().apply { lastOpenedChannel = null }

        assertNull(GetLastOpenedChannelUseCase(repository)())
    }

    @Test
    fun saveLastOpenedChannelForwardsValueAndNull() = runTest {
        val repository = FakeChannelRepository()
        val target = channel(id = "c2")

        SaveLastOpenedChannelUseCase(repository)(target)
        SaveLastOpenedChannelUseCase(repository)(null)

        assertEquals(listOf(target, null), repository.savedLastOpened)
    }

    @Test
    fun fallbackModeForwardsEveryArgument() = runTest {
        val repository = FakeChannelRepository()

        SetChannelFallbackModeUseCase(repository)("nmb", "c1", enabled = true)

        assertEquals(listOf(Triple("nmb", "c1", true)), repository.fallbackCalls)
    }

    @Test
    fun fetchChannelsDefaultsToCachedLoad() = runTest {
        val repository = FakeChannelRepository()

        val result = FetchChannelsUseCase(repository)("nmb")

        assertTrue(result.isSuccess)
        assertEquals(listOf("nmb" to false), repository.fetchCalls)
    }

    @Test
    fun fetchChannelsForwardsForceRefreshAndFailure() = runTest {
        val repository = FakeChannelRepository().apply {
            fetchResult = Result.failure(IllegalStateException("refresh failed"))
        }

        val result = FetchChannelsUseCase(repository)("nmb", forceRefresh = true)

        assertEquals("refresh failed", result.exceptionOrNull()?.message)
        assertEquals(listOf("nmb" to true), repository.fetchCalls)
    }

    @Test
    fun favoriteChannelsDelegatesSource() = runTest {
        val expected = listOf(channel(id = "fav"))
        val repository = FakeFavoriteRepository().apply { favoriteChannelsFlow = flowOf(expected) }

        val result = GetFavoriteChannelsUseCase(repository)("nmb").toList()

        assertEquals(listOf(expected), result)
        assertEquals(listOf("nmb"), repository.favoriteCalls)
    }
}

/** Guards that the channel-action use cases keep their thin forwarding contract. */
class ChannelActionUseCaseTest {
    private val repository = FakeChannelActionRepository()

    @Test
    fun signChannelForwardsSourceAndChannel() = runTest {
        val target = channel(id = "c1")

        val result = SignChannelUseCase(repository)("tieba", target)

        assertEquals("sign-ok", result)
        assertEquals(listOf("tieba" to target), repository.signCalls)
    }

    @Test
    fun signFavoriteChannelsForwardsSource() = runTest {
        val result = SignFavoriteChannelsUseCase(repository)("tieba")

        assertEquals("favorite-sign-ok", result)
        assertEquals(listOf("tieba"), repository.favoriteSignCalls)
    }

    @Test
    fun forumRulesForwardsSourceAndChannel() = runTest {
        val result = GetForumRulesUseCase(repository)("tieba", "42")

        assertEquals("吧规", result.title)
        assertEquals(listOf("tieba" to "42"), repository.rulesCalls)
    }
}
