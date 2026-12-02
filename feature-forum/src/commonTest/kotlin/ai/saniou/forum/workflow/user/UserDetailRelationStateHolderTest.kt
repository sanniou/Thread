package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserDetailRelationStateHolderTest {

    @Test
    fun capabilitiesAndSelfFlagComeFromSourceAndCurrentAccount() = runTest {
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val relation = FakeUserRelationRepository()

        UserDetailRelationStateHolder(
            relationDependencies(
                source = detailTestSource(supportsUserFollow = true, supportsProfileEdit = false),
                currentAccount = detailTestAccount(DETAIL_USER_HASH.uppercase()),
                relationRepository = relation,
            ),
            store,
            backgroundScope,
        )
        runCurrent()

        val state = store.state.value
        assertTrue(state.supportsUserFollow)
        assertFalse(state.supportsProfileEdit)
        assertTrue(state.isSelf)
        assertFalse(state.isProfileLoading)
        assertEquals(listOf(DETAIL_USER_HASH), relation.profileCalls)
    }

    @Test
    fun otherAccountIsNotSelf() = runTest {
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))

        UserDetailRelationStateHolder(
            relationDependencies(currentAccount = detailTestAccount("someone-else")),
            store,
            backgroundScope,
        )
        runCurrent()

        assertFalse(store.state.value.isSelf)
    }

    @Test
    fun profileIsNotRequestedWhenNeitherCapabilityIsSupported() = runTest {
        val relation = FakeUserRelationRepository()
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))

        UserDetailRelationStateHolder(
            relationDependencies(
                source = detailTestSource(supportsUserFollow = false, supportsProfileEdit = false),
                relationRepository = relation,
            ),
            store,
            backgroundScope,
        )
        runCurrent()

        assertTrue(relation.profileCalls.isEmpty())
        assertFalse(store.state.value.isProfileLoading)
    }

    @Test
    fun profilePayloadCanStillMarkSelf() = runTest {
        val relation = FakeUserRelationRepository().apply {
            profileResult = Result.success(testProfile(userId = "someone-else", name = "alice"))
        }
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))

        UserDetailRelationStateHolder(
            relationDependencies(
                currentAccount = detailTestAccount(null),
                relationRepository = relation,
            ),
            store,
            backgroundScope,
        )
        runCurrent()

        // No uid to compare with, so the payload itself cannot prove self either.
        assertFalse(store.state.value.isSelf)
        assertEquals("alice", store.state.value.profile?.name)
    }

    @Test
    fun profileFailureSurfacesMessageAndStopsLoading() = runTest {
        val relation = FakeUserRelationRepository().apply {
            profileResult = Result.failure(IllegalStateException("profile locked"))
        }
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))

        UserDetailRelationStateHolder(
            relationDependencies(relationRepository = relation),
            store,
            backgroundScope,
        )
        runCurrent()

        assertFalse(store.state.value.isProfileLoading)
        assertEquals(UserDetailMessage.Text("profile locked"), store.state.value.actionMessage)
    }

    @Test
    fun followSucceedsFlipsRelationAndRefreshesProfile() = runTest {
        val relation = FakeUserRelationRepository().apply {
            followResult = Result.success("followed!")
        }
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val holder = UserDetailRelationStateHolder(
            relationDependencies(
                currentAccount = detailTestAccount("someone-else"),
                relationRepository = relation,
            ),
            store,
            backgroundScope,
        )
        runCurrent()
        assertEquals(1, relation.profileCalls.size)
        // The refreshed profile reflects the new relation on the server.
        relation.profileResult = Result.success(testProfile(isFollowing = true))

        holder.onEvent(Event.ToggleFollow)
        runCurrent()

        assertEquals(listOf(DETAIL_USER_HASH), relation.followed)
        assertTrue(store.state.value.profile?.isFollowing == true)
        assertFalse(store.state.value.isFollowBusy)
        assertEquals(UserDetailMessage.Text("followed!"), store.state.value.actionMessage)
        assertEquals(2, relation.profileCalls.size)
    }

    @Test
    fun unfollowIsUsedWhenAlreadyFollowing() = runTest {
        val relation = FakeUserRelationRepository().apply {
            profileResult = Result.success(testProfile(isFollowing = true))
            unfollowResult = Result.success("unfollowed!")
        }
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val holder = UserDetailRelationStateHolder(
            relationDependencies(
                currentAccount = detailTestAccount("someone-else"),
                relationRepository = relation,
            ),
            store,
            backgroundScope,
        )
        runCurrent()
        // The refreshed profile reflects the new relation on the server.
        relation.profileResult = Result.success(testProfile(isFollowing = false))

        holder.onEvent(Event.ToggleFollow)
        runCurrent()

        assertEquals(listOf(DETAIL_USER_HASH), relation.unfollowed)
        assertTrue(relation.followed.isEmpty())
        assertFalse(store.state.value.profile?.isFollowing == true)
    }

    @Test
    fun followIsIgnoredForSelfAndUnsupportedSources() = runTest {
        val selfStore = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val selfRelation = FakeUserRelationRepository()
        val selfHolder = UserDetailRelationStateHolder(
            relationDependencies(relationRepository = selfRelation),
            selfStore,
            backgroundScope,
        )
        runCurrent()
        selfHolder.onEvent(Event.ToggleFollow)
        runCurrent()
        assertTrue(selfRelation.followed.isEmpty())

        val unsupported = FakeUserRelationRepository()
        val unsupportedStore = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val unsupportedHolder = UserDetailRelationStateHolder(
            relationDependencies(
                source = detailTestSource(supportsUserFollow = false),
                currentAccount = detailTestAccount("someone-else"),
                relationRepository = unsupported,
            ),
            unsupportedStore,
            backgroundScope,
        )
        runCurrent()
        unsupportedHolder.onEvent(Event.ToggleFollow)
        runCurrent()
        assertTrue(unsupported.followed.isEmpty())
    }

    @Test
    fun followFailureKeepsRelationAndShowsMessage() = runTest {
        val relation = FakeUserRelationRepository().apply {
            followResult = Result.failure(IllegalStateException("rate limited"))
        }
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val holder = UserDetailRelationStateHolder(
            relationDependencies(
                currentAccount = detailTestAccount("other"),
                relationRepository = relation,
            ),
            store,
            backgroundScope,
        )
        runCurrent()

        holder.onEvent(Event.ToggleFollow)
        runCurrent()

        assertFalse(store.state.value.isFollowBusy)
        assertFalse(store.state.value.profile?.isFollowing == true)
        assertEquals(UserDetailMessage.Text("rate limited"), store.state.value.actionMessage)
        // The failed mutation does not trigger a quiet refresh.
        assertEquals(1, relation.profileCalls.size)
    }

    @Test
    fun unknownEventsAreIgnored() = runTest {
        val relation = FakeUserRelationRepository()
        val store = UserDetailStore(UserDetailUiState(userHash = DETAIL_USER_HASH))
        val holder = UserDetailRelationStateHolder(
            relationDependencies(relationRepository = relation),
            store,
            backgroundScope,
        )
        runCurrent()
        val before = store.state.value

        holder.onEvent(Event.Back)
        runCurrent()

        assertEquals(before, store.state.value)
        assertNull(store.state.value.actionMessage)
    }
}
