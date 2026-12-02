package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import ai.saniou.forum.workflow.user.UserDetailContract.Tab
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserDetailContentStateHolderTest {

    @Test
    fun createsBothPagersForTheRouteAuthor() = runTest {
        val repository = FakeUserContentRepository()
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))

        UserDetailContentStateHolder(
            UserDetailContentDependencies(
                sourceId = DETAIL_SOURCE_ID,
                userHash = DETAIL_USER_HASH,
                userContentRepository = repository,
            ),
            store,
            backgroundScope,
        )

        assertEquals(listOf(DETAIL_SOURCE_ID to DETAIL_USER_HASH), repository.topicRequests)
        assertEquals(listOf(DETAIL_SOURCE_ID to DETAIL_USER_HASH), repository.commentRequests)
        assertEquals(DETAIL_USER_HASH, store.state.value.userHash)
    }

    @Test
    fun switchTabUpdatesStateAndOtherEventsAreIgnored() = runTest {
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val holder = UserDetailContentStateHolder(
            UserDetailContentDependencies(
                sourceId = DETAIL_SOURCE_ID,
                userHash = DETAIL_USER_HASH,
                userContentRepository = FakeUserContentRepository(),
            ),
            store,
            backgroundScope,
        )
        val topicsBefore = store.state.value.topics

        holder.onEvent(Event.SwitchTab(Tab.Comments))
        holder.onEvent(Event.ToggleFollow)
        runCurrent()

        assertEquals(Tab.Comments, store.state.value.currentTab)
        assertSame(topicsBefore, store.state.value.topics)
        assertTrue(store.state.value.actionMessage == null)
    }

    @Test
    fun backEmitsNavigateBackThroughTheEffectChannel() = runTest {
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val holder = UserDetailContentStateHolder(
            UserDetailContentDependencies(
                sourceId = DETAIL_SOURCE_ID,
                userHash = DETAIL_USER_HASH,
                userContentRepository = FakeUserContentRepository(),
            ),
            store,
            backgroundScope,
        )
        val effects = mutableListOf<UserDetailContract.Effect>()
        backgroundScope.launch { store.effects.collect { effects += it } }
        runCurrent()

        holder.onEvent(Event.Back)
        runCurrent()

        assertEquals(
            listOf<UserDetailContract.Effect>(UserDetailContract.Effect.NavigateBack),
            effects,
        )
    }
}
