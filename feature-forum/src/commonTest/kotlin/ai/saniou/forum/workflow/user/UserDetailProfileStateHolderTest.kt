package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserDetailProfileStateHolderTest {

    @Test
    fun openEditIsIgnoredWhenNotEditable() = runTest {
        val store = UserDetailStore(
            UserDetailUiState(
                userHash = DETAIL_USER_HASH,
                supportsProfileEdit = true,
                isSelf = false,
                profile = testProfile(),
            ),
        )
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(Event.OpenEditProfile)
        runCurrent()

        assertFalse(store.state.value.isEditDialogOpen)
    }

    @Test
    fun openEditPrefillsFromProfileAndClearsPendingPortrait() = runTest {
        val store = editableStore(
            profile = testProfile(name = "alice", intro = "hello", sex = 1),
        )
        store.dispatch(UserDetailAction.PortraitSelected("old.png"))
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(Event.OpenEditProfile)
        runCurrent()

        val state = store.state.value
        assertTrue(state.isEditDialogOpen)
        assertEquals("alice", state.editNickName)
        assertEquals("hello", state.editIntro)
        assertEquals(1, state.editSex)
        assertNull(state.pendingPortraitFileName)
    }

    @Test
    fun dismissClearsPendingPortraitAndBusyFlags() = runTest {
        val store = editableStore()
        store.dispatch(UserDetailAction.PortraitSelected("avatar.png"))
        store.dispatch(UserDetailAction.SavingProfile(true))
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(Event.DismissEditProfile)
        runCurrent()

        val state = store.state.value
        assertFalse(state.isEditDialogOpen)
        assertFalse(state.isSavingProfile)
        assertNull(state.pendingPortraitFileName)
    }

    @Test
    fun blankNickNameBlocksSubmit() = runTest {
        val relation = FakeUserRelationRepository()
        val store = editableStore()
        val holder = createHolder(store, profileDependencies(relation))
        holder.onEvent(Event.OpenEditProfile)
        runCurrent()
        holder.onEvent(Event.EditNickNameChanged("   "))
        runCurrent()

        holder.onEvent(Event.SubmitEditProfile)
        runCurrent()

        assertTrue(relation.updates.isEmpty())
        assertEquals(UserDetailMessage.NickNameRequired, store.state.value.actionMessage)
        assertTrue(store.state.value.isEditDialogOpen)
    }

    @Test
    fun submitSendsTrimmedRequestPatchesProfileAndRefreshes() = runTest {
        val relation = FakeUserRelationRepository().apply {
            updateResult = Result.success("saved!")
        }
        val store = editableStore(
            profile = testProfile(name = "old", intro = "old intro", sex = 0),
        )
        var refreshes = 0
        val holder = createHolder(store, profileDependencies(relation)) { refreshes++ }
        holder.onEvent(Event.OpenEditProfile)
        runCurrent()
        holder.onEvent(Event.EditNickNameChanged("  new name  "))
        holder.onEvent(Event.EditIntroChanged("  new intro  "))
        holder.onEvent(Event.EditSexChanged(9))
        runCurrent()

        holder.onEvent(Event.SubmitEditProfile)
        runCurrent()

        val request = relation.updates.single()
        assertEquals("new name", request.nickName)
        assertEquals("new intro", request.intro)
        assertEquals(2, request.sex)

        val state = store.state.value
        assertEquals("new name", state.profile?.name)
        assertEquals("new intro", state.profile?.intro)
        assertEquals(2, state.profile?.sex)
        assertFalse(state.isEditDialogOpen)
        assertFalse(state.isSavingProfile)
        assertEquals(UserDetailMessage.Text("saved!"), state.actionMessage)
        assertEquals(1, refreshes)
    }

    @Test
    fun introIsCappedAtFiveHundredCharacters() = runTest {
        val relation = FakeUserRelationRepository()
        val store = editableStore()
        val holder = createHolder(store, profileDependencies(relation))
        holder.onEvent(Event.OpenEditProfile)
        runCurrent()
        holder.onEvent(Event.EditNickNameChanged("nick"))
        holder.onEvent(Event.EditIntroChanged("x".repeat(600)))
        runCurrent()

        holder.onEvent(Event.SubmitEditProfile)
        runCurrent()

        assertEquals(500, relation.updates.single().intro.length)
    }

    @Test
    fun submitFailureKeepsDialogOpenAndShowsMessage() = runTest {
        val relation = FakeUserRelationRepository().apply {
            updateResult = Result.failure(IllegalStateException("rejected"))
        }
        val store = editableStore()
        val holder = createHolder(store, profileDependencies(relation))
        holder.onEvent(Event.OpenEditProfile)
        runCurrent()
        holder.onEvent(Event.EditNickNameChanged("nick"))
        runCurrent()

        holder.onEvent(Event.SubmitEditProfile)
        runCurrent()

        val state = store.state.value
        assertTrue(state.isEditDialogOpen)
        assertFalse(state.isSavingProfile)
        assertEquals(UserDetailMessage.Text("rejected"), state.actionMessage)
    }

    @Test
    fun pickPortraitEmitsPickerEffect() = runTest {
        val store = editableStore()
        val holder = createHolder(store, profileDependencies())
        val effects = backgroundScope.collectDetailEffects(store)

        holder.onEvent(Event.PickPortrait)
        runCurrent()

        assertEquals(
            listOf<UserDetailContract.Effect>(UserDetailContract.Effect.RequestPortraitPicker),
            effects,
        )
    }

    @Test
    fun pickPortraitIsBlockedWhileBusy() = runTest {
        val store = editableStore()
        store.dispatch(UserDetailAction.UploadingPortrait(true))
        val holder = createHolder(store, profileDependencies())
        val effects = backgroundScope.collectDetailEffects(store)

        holder.onEvent(Event.PickPortrait)
        runCurrent()

        assertTrue(effects.isEmpty())
    }

    @Test
    fun emptyPortraitSelectionShowsMessage() = runTest {
        val store = editableStore()
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(portraitPicked(bytes = ByteArray(0)))
        runCurrent()

        assertEquals(UserDetailMessage.PortraitEmpty, store.state.value.actionMessage)
        assertNull(store.state.value.pendingPortraitFileName)
    }

    @Test
    fun oversizedPortraitSelectionShowsMessage() = runTest {
        val store = editableStore()
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(
            portraitPicked(bytes = ByteArray(UserDetailProfileStateHolder.MAX_PORTRAIT_BYTES + 1)),
        )
        runCurrent()

        assertEquals(UserDetailMessage.PortraitTooLarge, store.state.value.actionMessage)
        assertNull(store.state.value.pendingPortraitFileName)
    }

    @Test
    fun portraitSelectionStoresFileName() = runTest {
        val store = editableStore()
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(portraitPicked(fileName = "avatar.png", bytes = byteArrayOf(1, 2)))
        runCurrent()

        assertEquals("avatar.png", store.state.value.pendingPortraitFileName)
        assertNull(store.state.value.actionMessage)
    }

    @Test
    fun uploadWithoutSelectionShowsMessage() = runTest {
        val relation = FakeUserRelationRepository()
        val store = editableStore()
        val holder = createHolder(store, profileDependencies(relation))

        holder.onEvent(Event.UploadPortrait)
        runCurrent()

        assertEquals(UserDetailMessage.PortraitNotSelected, store.state.value.actionMessage)
        assertTrue(relation.uploads.isEmpty())
    }

    @Test
    fun uploadSuccessClearsPendingPortraitAndRefreshes() = runTest {
        val relation = FakeUserRelationRepository().apply {
            uploadResult = Result.success("uploaded!")
        }
        val store = editableStore()
        var refreshes = 0
        val holder = createHolder(store, profileDependencies(relation)) { refreshes++ }
        holder.onEvent(portraitPicked(fileName = "avatar.png", bytes = byteArrayOf(1, 2, 3)))
        runCurrent()

        holder.onEvent(Event.UploadPortrait)
        runCurrent()

        val upload = relation.uploads.single()
        assertEquals("avatar.png", upload.fileName)
        assertEquals(3, upload.size)
        assertEquals("image/png", upload.contentType)

        val state = store.state.value
        assertFalse(state.isUploadingPortrait)
        assertNull(state.pendingPortraitFileName)
        assertEquals(UserDetailMessage.Text("uploaded!"), state.actionMessage)
        assertEquals(1, refreshes)
    }

    @Test
    fun uploadFailureKeepsPendingPortraitAndShowsMessage() = runTest {
        val relation = FakeUserRelationRepository().apply {
            uploadResult = Result.failure(IllegalStateException("too big"))
        }
        val store = editableStore()
        val holder = createHolder(store, profileDependencies(relation))
        holder.onEvent(portraitPicked(fileName = "avatar.png", bytes = byteArrayOf(1)))
        runCurrent()

        holder.onEvent(Event.UploadPortrait)
        runCurrent()

        val state = store.state.value
        assertFalse(state.isUploadingPortrait)
        assertEquals("avatar.png", state.pendingPortraitFileName)
        assertEquals(UserDetailMessage.Text("too big"), state.actionMessage)
    }

    @Test
    fun consumeActionMessageClearsIt() = runTest {
        val store = editableStore()
        store.dispatch(UserDetailAction.MessageSet(UserDetailMessage.Text("hi")))
        val holder = createHolder(store, profileDependencies())

        holder.onEvent(Event.ConsumeActionMessage)
        runCurrent()

        assertNull(store.state.value.actionMessage)
    }

    @Test
    fun profileMessageTextMapsLogicalMessages() {
        assertEquals("昵称不能为空", UserDetailMessage.NickNameRequired.text())
        assertEquals("头像图片不能为空", UserDetailMessage.PortraitEmpty.text())
        assertEquals("头像不能超过 5 MB", UserDetailMessage.PortraitTooLarge.text())
        assertEquals("请先选择头像图片", UserDetailMessage.PortraitNotSelected.text())
        assertEquals("server", UserDetailMessage.Text("server").text())
    }

    private fun portraitPicked(
        fileName: String = "avatar.png",
        bytes: ByteArray,
        contentType: String = "image/png",
    ): Event = Event.PortraitPicked(fileName = fileName, bytes = bytes, contentType = contentType)

    private fun TestScope.createHolder(
        store: UserDetailStore,
        dependencies: UserDetailProfileDependencies,
        onProfileChanged: () -> Unit = {},
    ): UserDetailProfileStateHolder = UserDetailProfileStateHolder(
        dependencies = dependencies,
        store = store,
        scope = backgroundScope,
        onProfileChanged = onProfileChanged,
    )

    private fun CoroutineScope.collectDetailEffects(
        store: UserDetailStore,
    ): MutableList<UserDetailContract.Effect> {
        val effects = mutableListOf<UserDetailContract.Effect>()
        launch { store.effects.collect { effects += it } }
        return effects
    }
}
