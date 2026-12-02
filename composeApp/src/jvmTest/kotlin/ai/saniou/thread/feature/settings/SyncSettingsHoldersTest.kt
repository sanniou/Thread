package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.collection.SmartCollectionGroup
import ai.saniou.thread.domain.model.collection.SmartCollectionSort
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.refresh.RefreshStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SyncSettingsHoldersTest {

    @Test
    fun observedWebDavConfigPopulatesTheForm() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.sync.webDavConfig.value = WebDavConfig(
            endpoint = "https://dav.example.com/backup.json",
            username = "bob",
            password = "pw",
        )

        runCurrent()

        assertEquals("https://dav.example.com/backup.json", harness.state.endpoint)
        assertEquals("bob", harness.state.username)
        assertEquals("pw", harness.state.password)
    }

    @Test
    fun saveWebDavPersistsTrimmedEndpointAndShowsSuccess() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.transfer.onEndpointChanged("  https://dav.example.com/backup.json  ")
        harness.transfer.onUsernameChanged("alice")
        harness.transfer.onPasswordChanged("secret")
        harness.transfer.saveWebDav()
        runCurrent()

        assertEquals(
            listOf<WebDavConfig?>(WebDavConfig("https://dav.example.com/backup.json", "alice", "secret")),
            harness.sync.savedConfigs,
        )
        assertFalse(harness.state.isWorking)
        assertEquals(WEB_DAV_SAVED_MESSAGE, harness.state.message)
    }

    @Test
    fun saveWebDavFailureClearsWorkingAndShowsFailure() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.sync.saveFailure = IllegalStateException("disk full")

        harness.transfer.onEndpointChanged("https://dav.example.com")
        harness.transfer.saveWebDav()
        runCurrent()

        assertFalse(harness.state.isWorking)
        assertEquals("disk full", harness.state.message)
    }

    @Test
    fun clearWebDavSavesNullConfig() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.transfer.clearWebDav()
        runCurrent()

        assertEquals(listOf<WebDavConfig?>(null), harness.sync.savedConfigs)
        assertEquals(WEB_DAV_CLEARED_MESSAGE, harness.state.message)
    }

    @Test
    fun exportLocalOpensDialogWithTheExportedPayload() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.executor.handler = {
            Result.success(ProductActionResult(message = "exported", output = "{\"data\":1}"))
        }

        harness.transfer.exportLocal()
        runCurrent()

        assertEquals(
            listOf(ProductActionType.EXPORT_USER_DATA),
            harness.executor.requests.map { it.type },
        )
        assertEquals(UserDataDialog(isImport = false, payload = "{\"data\":1}"), harness.state.dialog)
        assertFalse(harness.state.isWorking)
    }

    @Test
    fun importLocalClosesDialogAndShowsResultMessage() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.executor.handler = { Result.success(ProductActionResult(message = "imported 3")) }
        harness.transfer.showImportLocal()
        assertEquals(UserDataDialog(isImport = true), harness.state.dialog)

        harness.transfer.importLocal("{\"data\":1}")
        runCurrent()

        val request = harness.executor.requests.single()
        assertEquals(ProductActionType.IMPORT_USER_DATA, request.type)
        assertEquals("{\"data\":1}", request.payload)
        assertNull(harness.state.dialog)
        assertEquals("imported 3", harness.state.message)
    }

    @Test
    fun exportFailureShowsFailureAndStopsWorking() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.executor.handler = {
            Result.failure(IllegalStateException("network down"))
        }

        harness.transfer.exportLocal()
        runCurrent()

        assertFalse(harness.state.isWorking)
        assertEquals("network down", harness.state.message)
    }

    @Test
    fun backupAndRestoreUseTheirProductActions() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.executor.handler = { Result.success(ProductActionResult(message = "ok")) }

        harness.transfer.backupWebDav()
        harness.transfer.restoreWebDav()
        runCurrent()

        assertEquals(
            listOf(ProductActionType.BACKUP_TO_WEBDAV, ProductActionType.RESTORE_FROM_WEBDAV),
            harness.executor.requests.map { it.type },
        )
        assertEquals("ok", harness.state.message)
    }

    @Test
    fun unhandledProductActionFailureUsesResolverFallback() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.executor.handler = { Result.failure(IllegalStateException()) }

        harness.transfer.backupWebDav()
        runCurrent()

        assertEquals(ACTION_FAILED_MESSAGE, harness.state.message)
    }

    @Test
    fun diagnosticsCountRunningAndFailedRefreshes() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.diagnostics.states.value = mapOf(
            "a" to refreshTask("a", RefreshStatus.RUNNING),
            "b" to refreshTask("b", RefreshStatus.RUNNING),
            "c" to refreshTask("c", RefreshStatus.FAILED),
            "d" to refreshTask("d", RefreshStatus.SUCCEEDED),
        )

        runCurrent()

        assertEquals(2, harness.state.activeRefreshCount)
        assertEquals(1, harness.state.failedRefreshCount)
    }

    @Test
    fun readerSchedulerStateIsObserved() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.scheduler.state.value = ReaderSchedulerState(
            isRunning = true,
            dueCount = 5,
        )

        runCurrent()

        assertEquals(5, harness.state.scheduler.dueCount)
        assertTrue(harness.state.scheduler.isRunning)
    }

    @Test
    fun appearanceChangesArePersistedAndResettable() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        val dark = AppearancePreferences(themeMode = ThemeMode.DARK)

        harness.appearanceHolder.changeAppearance(dark)
        runCurrent()
        harness.appearanceHolder.resetAppearance()
        runCurrent()

        assertEquals(listOf(dark), harness.appearance.saved)
        assertEquals(1, harness.appearance.resetCount)
    }

    @Test
    fun blankNameRejectsSmartCollection() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.appearanceHolder.saveSmartCollection(
            name = "   ",
            query = "kotlin",
            unreadOnly = false,
            bookmarkedOnly = false,
            sort = SmartCollectionSort.NEWEST,
            groupBy = SmartCollectionGroup.NONE,
        )
        runCurrent()

        assertTrue(harness.collections.saved.isEmpty())
        assertEquals(COLLECTION_INVALID_MESSAGE, harness.state.message)
    }

    @Test
    fun collectionWithoutAnyRuleIsRejected() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.appearanceHolder.saveSmartCollection(
            name = "News",
            query = "  ",
            unreadOnly = false,
            bookmarkedOnly = false,
            sort = SmartCollectionSort.NEWEST,
            groupBy = SmartCollectionGroup.NONE,
        )
        runCurrent()

        assertTrue(harness.collections.saved.isEmpty())
        assertEquals(COLLECTION_INVALID_MESSAGE, harness.state.message)
    }

    @Test
    fun validCollectionIsSavedWithFormattedDescription() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.appearanceHolder.saveSmartCollection(
            name = "  Kotlin news  ",
            query = "  kotlin  ",
            unreadOnly = true,
            bookmarkedOnly = true,
            sort = SmartCollectionSort.OLDEST,
            groupBy = SmartCollectionGroup.SOURCE,
        )
        runCurrent()

        val saved = harness.collections.saved.single()
        assertEquals("Kotlin news", saved.name)
        assertEquals("kotlin", saved.rules.query)
        assertTrue(saved.rules.unreadOnly)
        assertTrue(saved.rules.bookmarkedOnly)
        assertEquals(
            "query:kotlin · text:SmartCollectionUnreadLabel · text:SmartCollectionBookmarkedLabel",
            saved.description,
        )
        assertEquals(SmartCollectionSort.OLDEST, saved.sort)
        assertEquals(SmartCollectionGroup.SOURCE, saved.groupBy)
        assertEquals(0, saved.position)
        assertEquals("collection-$SYNC_SETTINGS_NOW", saved.id)
        assertEquals(SYNC_SETTINGS_NOW, saved.createdAtEpochMillis)
        assertEquals(SYNC_SETTINGS_NOW, saved.updatedAtEpochMillis)
        assertEquals(COLLECTION_SAVED_MESSAGE, harness.state.message)
    }

    @Test
    fun newCollectionPositionFollowsLoadedCollections() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.collections.collections.value = listOf(
            testSmartCollection("collection-1"),
            testSmartCollection("collection-2"),
        )
        runCurrent()

        harness.appearanceHolder.saveSmartCollection(
            name = "Third",
            query = "arch",
            unreadOnly = false,
            bookmarkedOnly = false,
            sort = SmartCollectionSort.NEWEST,
            groupBy = SmartCollectionGroup.NONE,
        )
        runCurrent()

        assertEquals(2, harness.collections.saved.single().position)
    }

    @Test
    fun movingCollectionReordersIdsWithinBounds() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.collections.collections.value = listOf(
            testSmartCollection("a"),
            testSmartCollection("b"),
            testSmartCollection("c"),
        )
        runCurrent()

        harness.appearanceHolder.moveSmartCollection("a", 10)
        runCurrent()

        assertEquals(listOf(listOf("b", "c", "a")), harness.collections.reorders)
    }

    @Test
    fun movingUnknownCollectionIsIgnored() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.appearanceHolder.moveSmartCollection("missing", 1)
        runCurrent()

        assertTrue(harness.collections.reorders.isEmpty())
    }

    @Test
    fun pinnedAndDeletedCollectionsReachTheRepository() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.appearanceHolder.toggleSmartCollectionPinned("collection-1", true)
        harness.appearanceHolder.deleteSmartCollection("collection-1")
        runCurrent()

        assertEquals(listOf("collection-1" to true), harness.collections.pinned)
        assertEquals(listOf("collection-1"), harness.collections.deleted)
    }

    @Test
    fun invalidSocialSourceUrlIsRejected() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.sourcesHolder.saveSource("Example", "ftp://example.com", "token")
        runCurrent()

        assertTrue(harness.social.savedSources.isEmpty())
        assertEquals(SOCIAL_INVALID_MESSAGE, harness.state.message)
    }

    @Test
    fun socialSourceWithoutTokenIsRejected() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.sourcesHolder.saveSource("Example", "https://social.example.com", "   ")
        runCurrent()

        assertTrue(harness.social.savedSources.isEmpty())
        assertEquals(SOCIAL_INVALID_MESSAGE, harness.state.message)
    }

    @Test
    fun validSocialSourceDerivesStableIdFromHost() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.sourcesHolder.saveSource(
            name = "  Example  ",
            baseUrl = "  https://social.example.com/  ",
            accessToken = "token",
        )
        runCurrent()

        val (saved, token) = harness.social.savedSources.single()
        assertEquals("social-example-com", saved.id)
        assertEquals("Example", saved.displayName)
        assertEquals("https://social.example.com", saved.baseUrl)
        assertTrue(saved.enabled)
        assertEquals("token", token)
        assertEquals(SOCIAL_SAVED_MESSAGE, harness.state.message)
    }

    @Test
    fun resavingTheSameHostReusesTheExistingId() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.social.sources.value = listOf(
            testSocialSource(id = "custom-account", baseUrl = "https://social.example.com"),
        )
        runCurrent()

        harness.sourcesHolder.saveSource(
            name = "Renamed",
            baseUrl = "https://social.example.com/",
            accessToken = "token",
        )
        runCurrent()

        assertEquals("custom-account", harness.social.savedSources.single().first.id)
    }

    @Test
    fun togglingSourcePersistsTheInverseEnabledFlag() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        val source = testSocialSource(enabled = true)

        harness.sourcesHolder.toggleSource(source)
        runCurrent()

        val saved = harness.social.savedSources.single().first
        assertFalse(saved.enabled)
        assertEquals(source.id, saved.id)
    }

    @Test
    fun deletingSourceShowsRemovedMessage() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.sourcesHolder.deleteSource("social-example-com")
        runCurrent()

        assertEquals(listOf("social-example-com"), harness.social.removedSources)
        assertEquals(SOCIAL_REMOVED_MESSAGE, harness.state.message)
    }

    @Test
    fun collidingSocialSourceIdSuffixUsesTheInjectedClock() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.social.sources.value = listOf(
            testSocialSource(id = "social-example-com", baseUrl = "https://other.example.com"),
        )
        runCurrent()

        harness.sourcesHolder.saveSource("Example", "https://social.example.com", "token")
        runCurrent()

        assertEquals(
            "social-example-com-654321",
            harness.social.savedSources.single().first.id,
        )
    }

    @Test
    fun socialSourceSaveFailureShowsFailure() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.social.saveFailure = IllegalStateException("token rejected")

        harness.sourcesHolder.saveSource("Example", "https://social.example.com", "token")
        runCurrent()

        assertEquals("token rejected", harness.state.message)
    }

    @Test
    fun keywordBlockSplitsOnEverySupportedSeparator() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.blocksHolder.addKeywordBlock("spam, ads，推广、foo\tbar\nbaz")
        runCurrent()

        assertEquals(
            listOf(listOf("spam", "ads", "推广", "foo", "bar", "baz")),
            harness.blocks.keywordCalls,
        )
        assertEquals(BLOCK_ADDED_MESSAGE, harness.state.message)
    }

    @Test
    fun userBlockIsAddedWithIdAndName() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.blocksHolder.addUserBlock("42", "troll")
        runCurrent()

        assertEquals(listOf<Pair<String?, String?>>("42" to "troll"), harness.blocks.userCalls)
        assertEquals(BLOCK_ADDED_MESSAGE, harness.state.message)
    }

    @Test
    fun removingBlockShowsRemovedMessage() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.blocksHolder.removeBlock(7L)
        runCurrent()

        assertEquals(listOf(7L), harness.blocks.removed)
        assertEquals(BLOCK_REMOVED_MESSAGE, harness.state.message)
    }

    @Test
    fun blockFailureShowsFailureWithoutTouchingWorkingState() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()
        harness.blocks.addFailure = IllegalStateException("database locked")

        harness.blocksHolder.addKeywordBlock("spam")
        runCurrent()

        assertEquals("database locked", harness.state.message)
        assertFalse(harness.state.isWorking)
        assertTrue(harness.blocks.keywordCalls.isEmpty())
    }

    @Test
    fun contentBlocksAreObservedIntoState() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.blocks.blocks.value = listOf(
            ai.saniou.thread.domain.model.block.ContentBlock(
                id = 3L,
                type = ai.saniou.thread.domain.model.block.ContentBlockType.KEYWORD,
                keywords = listOf("spam"),
            ),
        )

        runCurrent()

        assertEquals(listOf(3L), harness.state.contentBlocks.map { it.id })
    }

    @Test
    fun socialSourcesAreObservedIntoState() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        harness.social.sources.value = listOf(testSocialSource())

        runCurrent()

        assertEquals(listOf("social-example-com"), harness.state.socialSources.map { it.id })
    }

    @Test
    fun exportRequestCarriesNoUserPayload() = runTest {
        val harness = SyncSettingsHarness(backgroundScope)
        runCurrent()

        harness.transfer.exportLocal()
        runCurrent()

        assertEquals(
            ProductActionRequest(ProductActionType.EXPORT_USER_DATA),
            harness.executor.requests.single(),
        )
    }
}
