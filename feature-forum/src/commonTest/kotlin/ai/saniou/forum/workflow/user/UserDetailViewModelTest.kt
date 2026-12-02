package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.thread.domain.usecase.user.FollowUserUseCase
import ai.saniou.thread.domain.usecase.user.GetUserRelationProfileUseCase
import ai.saniou.thread.domain.usecase.user.UnfollowUserUseCase
import ai.saniou.thread.domain.usecase.user.UpdateUserProfileUseCase
import ai.saniou.thread.domain.usecase.user.UploadUserPortraitUseCase
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [UserDetailViewModel]. The adapter composes three concern holders over one
 * store and owns navigation delegation for `Event.Back`; assertions target that seam.
 */
class UserDetailViewModelTest {

    @Test
    fun initialStateComesFromTheStoreAndCapabilities() = runForumViewModelTest {
        val harness = UserDetailViewModelHarness()

        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals(DETAIL_USER_HASH, viewModel.state.value.userHash)
        assertEquals(UserDetailContract.Tab.Topics, viewModel.state.value.currentTab)
        assertTrue(viewModel.state.value.supportsUserFollow)
        assertTrue(viewModel.state.value.supportsProfileEdit)
        assertTrue(viewModel.state.value.isSelf)
    }

    @Test
    fun switchTabIsRoutedToTheContentHolder() = runForumViewModelTest {
        val viewModel = UserDetailViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(UserDetailContract.Event.SwitchTab(UserDetailContract.Tab.Comments))

        assertEquals(UserDetailContract.Tab.Comments, viewModel.state.value.currentTab)
    }

    @Test
    fun profileEditEventsAreRoutedToTheProfileHolder() = runForumViewModelTest {
        val viewModel = UserDetailViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(UserDetailContract.Event.OpenEditProfile)
        assertTrue(viewModel.state.value.isEditDialogOpen)

        viewModel.onEvent(UserDetailContract.Event.EditNickNameChanged("Alice"))
        assertEquals("Alice", viewModel.state.value.editNickName)

        viewModel.onEvent(UserDetailContract.Event.DismissEditProfile)
        assertFalse(viewModel.state.value.isEditDialogOpen)
    }

    @Test
    fun backDelegatesNavigationThroughTheEffectChannel() = runForumViewModelTest {
        val viewModel = UserDetailViewModelHarness().createViewModel()
        val effects = mutableListOf<UserDetailContract.Effect>()
        backgroundScope.launch { viewModel.effect.collect { effects += it } }
        runCurrent()

        viewModel.onEvent(UserDetailContract.Event.Back)
        runCurrent()

        assertEquals(1, effects.size)
        assertEquals(UserDetailContract.Effect.NavigateBack, effects.single())
    }
}

private class UserDetailViewModelHarness {
    private val content = FakeUserContentRepository()
    private val relations = FakeUserRelationRepository()
    private val sources = FakeDetailSourceRepository(detailTestSource())
    private val accounts = FakeDetailAccountRepository(detailTestAccount(DETAIL_USER_HASH))

    fun createViewModel(): UserDetailViewModel = UserDetailViewModel(
        sourceId = DETAIL_SOURCE_ID,
        userHash = DETAIL_USER_HASH,
        userContentRepository = content,
        getUserRelationProfileUseCase = GetUserRelationProfileUseCase(relations),
        followUserUseCase = FollowUserUseCase(relations),
        unfollowUserUseCase = UnfollowUserUseCase(relations),
        updateUserProfileUseCase = UpdateUserProfileUseCase(relations),
        uploadUserPortraitUseCase = UploadUserPortraitUseCase(relations),
        sourceRepository = sources,
        accountRepository = accounts,
    )
}
