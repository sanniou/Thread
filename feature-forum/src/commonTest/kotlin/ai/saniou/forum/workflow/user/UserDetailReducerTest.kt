package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Tab
import kotlinx.coroutines.flow.flowOf
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class UserDetailReducerTest {

    private fun reduce(state: UserDetailUiState, action: UserDetailAction) =
        UserDetailReducer.reduce(state, action)

    private fun state() = UserDetailUiState(userHash = DETAIL_USER_HASH)

    @Test
    fun contentLoadedReplacesBothPagers() {
        val topics = flowOf(PagingData.empty<ai.saniou.thread.domain.model.forum.Topic>())
        val comments = flowOf(PagingData.empty<ai.saniou.thread.domain.model.forum.Comment>())

        val loaded = reduce(state(), UserDetailAction.ContentLoaded(topics, comments))

        assertSame(topics, loaded.topics)
        assertSame(comments, loaded.comments)
    }

    @Test
    fun tabChangedUpdatesSelection() {
        val switched = reduce(state(), UserDetailAction.TabChanged(Tab.Comments))

        assertEquals(Tab.Comments, switched.currentTab)
    }

    @Test
    fun capabilitiesLoadedStoresGates() {
        val loaded = reduce(
            state(),
            UserDetailAction.CapabilitiesLoaded(
                supportsUserFollow = true,
                supportsProfileEdit = false,
                isSelf = true,
            ),
        )

        assertTrue(loaded.supportsUserFollow)
        assertFalse(loaded.supportsProfileEdit)
        assertTrue(loaded.isSelf)
    }

    @Test
    fun profileLoadingOnlyTouchesLoadingFlag() {
        val loading = reduce(state(), UserDetailAction.ProfileLoading)

        assertTrue(loading.isProfileLoading)
        assertNull(loading.profile)
    }

    @Test
    fun profileLoadedKeepsSelfFlagFromAccountMatch() {
        val state = state().copy(isSelf = true)

        val loaded = reduce(
            state,
            UserDetailAction.ProfileLoaded(
                profile = testProfile(),
                isSelfByProfile = false,
            ),
        )

        assertTrue(loaded.isSelf)
        assertFalse(loaded.isProfileLoading)
        assertEquals("bob", loaded.profile?.name)
    }

    @Test
    fun profileLoadedCanBecomeSelfThroughProfilePayload() {
        val loaded = reduce(
            state(),
            UserDetailAction.ProfileLoaded(
                profile = testProfile(),
                isSelfByProfile = true,
            ),
        )

        assertTrue(loaded.isSelf)
    }

    @Test
    fun profileRefreshedOnlyReplacesProfilePayload() {
        val state = state().copy(isSelf = false, isProfileLoading = true)

        val refreshed = reduce(
            state,
            UserDetailAction.ProfileRefreshed(testProfile(name = "renamed")),
        )

        assertEquals("renamed", refreshed.profile?.name)
        assertTrue(refreshed.isProfileLoading)
        assertFalse(refreshed.isSelf)
    }

    @Test
    fun profileLoadFailedStopsLoadingAndShowsMessage() {
        val failed = reduce(
            state().copy(isProfileLoading = true),
            UserDetailAction.ProfileLoadFailed(UserDetailMessage.Text("network")),
        )

        assertFalse(failed.isProfileLoading)
        assertEquals(UserDetailMessage.Text("network"), failed.actionMessage)
    }

    @Test
    fun followBusyTogglesFlag() {
        assertTrue(reduce(state(), UserDetailAction.FollowBusy(true)).isFollowBusy)
        assertFalse(
            reduce(state().copy(isFollowBusy = true), UserDetailAction.FollowBusy(false)).isFollowBusy,
        )
    }

    @Test
    fun followSucceededFlipsFollowingAndClearsBusy() {
        val state = state().copy(profile = testProfile(isFollowing = false), isFollowBusy = true)

        val followed = reduce(
            state,
            UserDetailAction.FollowSucceeded(
                isFollowing = true,
                message = UserDetailMessage.Text("ok"),
            ),
        )

        assertTrue(followed.profile?.isFollowing == true)
        assertFalse(followed.isFollowBusy)
        assertEquals(UserDetailMessage.Text("ok"), followed.actionMessage)
    }

    @Test
    fun followFailedClearsBusyAndShowsMessage() {
        val failed = reduce(
            state().copy(isFollowBusy = true, profile = testProfile()),
            UserDetailAction.FollowFailed(UserDetailMessage.Text("denied")),
        )

        assertFalse(failed.isFollowBusy)
        assertEquals(UserDetailMessage.Text("denied"), failed.actionMessage)
    }

    @Test
    fun editOpenedPrefillsDialogFromProfile() {
        val state = state().copy(
            profile = testProfile(name = "bob", intro = "hi", sex = 2),
        )

        val opened = reduce(
            state,
            UserDetailAction.EditOpened(nickName = "bob", intro = "hi", sex = 2),
        )

        assertTrue(opened.isEditDialogOpen)
        assertEquals("bob", opened.editNickName)
        assertEquals("hi", opened.editIntro)
        assertEquals(2, opened.editSex)
    }

    @Test
    fun editDismissedClosesDialogAndClearsBusyFlags() {
        val dismissed = reduce(
            state().copy(isEditDialogOpen = true, isSavingProfile = true, isUploadingPortrait = true),
            UserDetailAction.EditDismissed,
        )

        assertFalse(dismissed.isEditDialogOpen)
        assertFalse(dismissed.isSavingProfile)
        assertFalse(dismissed.isUploadingPortrait)
    }

    @Test
    fun editFieldsTrackInput() {
        var state = reduce(state(), UserDetailAction.NickNameChanged("nick"))
        state = reduce(state, UserDetailAction.IntroChanged("intro"))
        state = reduce(state, UserDetailAction.SexChanged(1))

        assertEquals("nick", state.editNickName)
        assertEquals("intro", state.editIntro)
        assertEquals(1, state.editSex)
    }

    @Test
    fun savingProfileTogglesFlag() {
        assertTrue(reduce(state(), UserDetailAction.SavingProfile(true)).isSavingProfile)
        assertFalse(
            reduce(
                state().copy(isSavingProfile = true),
                UserDetailAction.SavingProfile(false),
            ).isSavingProfile,
        )
    }

    @Test
    fun editSubmittedPatchesProfileAndClosesDialog() {
        val state = state().copy(
            isEditDialogOpen = true,
            isSavingProfile = true,
            profile = testProfile(name = "old", intro = "old", sex = 0),
        )

        val submitted = reduce(
            state,
            UserDetailAction.EditSubmitted(
                message = UserDetailMessage.Text("saved"),
                nickName = "new",
                intro = "new intro",
                sex = 2,
            ),
        )

        assertFalse(submitted.isEditDialogOpen)
        assertFalse(submitted.isSavingProfile)
        assertEquals("new", submitted.profile?.name)
        assertEquals("new intro", submitted.profile?.intro)
        assertEquals(2, submitted.profile?.sex)
        assertEquals(UserDetailMessage.Text("saved"), submitted.actionMessage)
    }

    @Test
    fun editSubmittedWithNoProfileKeepsProfileNull() {
        val submitted = reduce(
            state().copy(isEditDialogOpen = true, isSavingProfile = true),
            UserDetailAction.EditSubmitted(
                message = null,
                nickName = "new",
                intro = null,
                sex = 0,
            ),
        )

        assertNull(submitted.profile)
        assertFalse(submitted.isEditDialogOpen)
        assertNull(submitted.actionMessage)
    }

    @Test
    fun editSubmitFailedKeepsDialogOpen() {
        val failed = reduce(
            state().copy(isEditDialogOpen = true, isSavingProfile = true),
            UserDetailAction.EditSubmitFailed(UserDetailMessage.Text("rejected")),
        )

        assertTrue(failed.isEditDialogOpen)
        assertFalse(failed.isSavingProfile)
        assertEquals(UserDetailMessage.Text("rejected"), failed.actionMessage)
    }

    @Test
    fun portraitStatesTrackUploadLifecycle() {
        var state = reduce(state(), UserDetailAction.UploadingPortrait(true))
        assertTrue(state.isUploadingPortrait)

        state = reduce(state, UserDetailAction.PortraitUploaded(UserDetailMessage.Text("done")))
        assertFalse(state.isUploadingPortrait)
        assertEquals(UserDetailMessage.Text("done"), state.actionMessage)

        state = reduce(state.copy(isUploadingPortrait = true), UserDetailAction.PortraitUploadFailed(null))
        assertFalse(state.isUploadingPortrait)
        assertNull(state.actionMessage)
    }

    @Test
    fun portraitSelectionTracksFileNameOnly() {
        val selected = reduce(
            state(),
            UserDetailAction.PortraitSelected("avatar.png"),
        )
        assertEquals("avatar.png", selected.pendingPortraitFileName)

        val cleared = reduce(selected, UserDetailAction.PendingPortraitCleared)
        assertNull(cleared.pendingPortraitFileName)
    }

    @Test
    fun messageCanBeSetAndConsumed() {
        val set = reduce(state(), UserDetailAction.MessageSet(UserDetailMessage.NickNameRequired))
        assertEquals(UserDetailMessage.NickNameRequired, set.actionMessage)

        assertNull(reduce(set, UserDetailAction.MessageConsumed).actionMessage)
    }

    @Test
    fun gatesRequireSelfEditCapability() {
        val other = state().copy(supportsProfileEdit = true, isSelf = false)
        assertFalse(other.canEditSelf)
        assertFalse(other.canPickPortrait)

        val busy = state().copy(supportsProfileEdit = true, isSelf = true, isUploadingPortrait = true)
        assertTrue(busy.canEditSelf)
        assertFalse(busy.canPickPortrait)

        val ready = state().copy(supportsProfileEdit = true, isSelf = true)
        assertTrue(ready.canPickPortrait)
    }

    @Test
    fun emptyInitialStateKeepsEmptyPagers() {
        val initial = state()

        assertNull(initial.topics)
        assertNull(initial.comments)
        assertEquals(Tab.Topics, initial.currentTab)
        assertNull(initial.actionMessage)
    }
}
