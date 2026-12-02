package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.collection.SmartCollectionSort
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncSettingsReducerTest {

    private val initial = SyncSettingsUiState()

    @Test
    fun formFieldsAreEditedIndependently() {
        val endpoint = SyncSettingsReducer.reduce(
            initial,
            SyncSettingsAction.EndpointChanged("https://dav.example.com"),
        )
        val withUser = SyncSettingsReducer.reduce(
            endpoint,
            SyncSettingsAction.UsernameChanged("alice"),
        )
        val withPassword = SyncSettingsReducer.reduce(
            withUser,
            SyncSettingsAction.PasswordChanged("secret"),
        )

        assertEquals("https://dav.example.com", withPassword.endpoint)
        assertEquals("alice", withPassword.username)
        assertEquals("secret", withPassword.password)
    }

    @Test
    fun webDavLoadedReplacesAllFormFields() {
        val edited = initial.copy(endpoint = "draft", username = "draft", password = "draft")

        val state = SyncSettingsReducer.reduce(
            edited,
            SyncSettingsAction.WebDavLoaded("https://dav.example.com", "alice", "secret"),
        )

        assertEquals("https://dav.example.com", state.endpoint)
        assertEquals("alice", state.username)
        assertEquals("secret", state.password)
    }

    @Test
    fun workStartedThenSucceededClearsWorkingAndShowsMessage() {
        val working = SyncSettingsReducer.reduce(initial, SyncSettingsAction.WorkStarted)
        val done = SyncSettingsReducer.reduce(
            working,
            SyncSettingsAction.WorkSucceeded(WEB_DAV_SAVED_MESSAGE),
        )

        assertEquals(true, working.isWorking)
        assertEquals(false, done.isWorking)
        assertEquals(WEB_DAV_SAVED_MESSAGE, done.message)
    }

    @Test
    fun workFailureClearsWorkingAndShowsFailure() {
        val working = SyncSettingsReducer.reduce(initial, SyncSettingsAction.WorkStarted)

        val failed = SyncSettingsReducer.reduce(
            working,
            SyncSettingsAction.WorkFailed("disk full"),
        )

        assertEquals(false, failed.isWorking)
        assertEquals("disk full", failed.message)
    }

    @Test
    fun exportFinishedOpensPayloadDialogWithoutTouchingMessage() {
        val working = initial.copy(isWorking = true, message = "previous")

        val finished = SyncSettingsReducer.reduce(
            working,
            SyncSettingsAction.ExportFinished("{\"userData\":true}"),
        )

        assertEquals(false, finished.isWorking)
        assertEquals(UserDataDialog(isImport = false, payload = "{\"userData\":true}"), finished.dialog)
        assertEquals("previous", finished.message)
    }

    @Test
    fun importFinishedClosesDialogAndShowsResultMessage() {
        val imported = initial.copy(
            isWorking = true,
            dialog = UserDataDialog(isImport = true),
        )

        val finished = SyncSettingsReducer.reduce(
            imported,
            SyncSettingsAction.ImportFinished("imported 3 items"),
        )

        assertEquals(false, finished.isWorking)
        assertNull(finished.dialog)
        assertEquals("imported 3 items", finished.message)
    }

    @Test
    fun dialogAndMessageCanBeDismissed() {
        val shown = initial.copy(
            dialog = UserDataDialog(isImport = true),
            message = "hello",
        )

        val dismissed = SyncSettingsReducer.reduce(
            SyncSettingsReducer.reduce(shown, SyncSettingsAction.DialogChanged(null)),
            SyncSettingsAction.MessageChanged(null),
        )

        assertNull(dismissed.dialog)
        assertNull(dismissed.message)
    }

    @Test
    fun observeResultsReplaceTheirSliceOnly() {
        val scheduler = ReaderSchedulerState(isRunning = true, dueCount = 4)
        val appearance = AppearancePreferences(themeMode = ThemeMode.DARK)
        val block = ContentBlock(id = 7L, type = ContentBlockType.KEYWORD, keywords = listOf("spam"))

        val state = listOf(
            SyncSettingsAction.SchedulerLoaded(scheduler),
            SyncSettingsAction.DiagnosticsLoaded(activeRefreshCount = 2, failedRefreshCount = 1),
            SyncSettingsAction.AppearanceLoaded(appearance),
            SyncSettingsAction.SmartCollectionsLoaded(listOf(testSmartCollection("collection-1"))),
            SyncSettingsAction.SocialSourcesLoaded(listOf(testSocialSource())),
            SyncSettingsAction.ContentBlocksLoaded(listOf(block)),
        ).fold(initial) { state, action -> SyncSettingsReducer.reduce(state, action) }

        assertEquals(scheduler, state.scheduler)
        assertEquals(2, state.activeRefreshCount)
        assertEquals(1, state.failedRefreshCount)
        assertEquals(appearance, state.appearance)
        assertEquals(listOf("collection-1"), state.smartCollections.map { it.id })
        assertEquals(listOf("social-example-com"), state.socialSources.map { it.id })
        assertEquals(listOf(block), state.contentBlocks)
        assertEquals("", state.endpoint)
    }

    @Test
    fun smartCollectionLoadedKeepsSortOptionUntouched() {
        // Guards the reducer against accidentally rebuilding collections while observing.
        val collection = testSmartCollection("collection-1").copy(sort = SmartCollectionSort.OLDEST)

        val state = SyncSettingsReducer.reduce(
            initial,
            SyncSettingsAction.SmartCollectionsLoaded(listOf(collection)),
        )

        assertEquals(SmartCollectionSort.OLDEST, state.smartCollections.single().sort)
    }
}
