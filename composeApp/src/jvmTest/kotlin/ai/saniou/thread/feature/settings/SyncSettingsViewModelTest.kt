package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.block.AddContentBlockUseCase
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.block.RemoveContentBlockUseCase
import ai.saniou.thread.domain.usecase.reader.ObserveReaderSchedulerUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.social.RemoveSocialSourceUseCase
import ai.saniou.thread.domain.usecase.social.SaveSocialSourceUseCase
import ai.saniou.thread.domain.usecase.sync.ObserveWebDavConfigUseCase
import ai.saniou.thread.domain.usecase.sync.SaveWebDavConfigUseCase
import ai.saniou.thread.feature.runAppViewModelTest
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Adapter tests for [SyncSettingsViewModel]. The single facade routes events to four holders
 * sharing one store; assertions cover construction, state exposure and routing.
 */
class SyncSettingsViewModelTest {

    @Test
    fun exposesTheSharedStoreState() = runAppViewModelTest {
        val harness = SyncSettingsViewModelHarness()

        val viewModel = harness.createViewModel()
        assertEquals("", viewModel.state.value.endpoint)
        assertEquals(emptyList(), viewModel.state.value.smartCollections)

        runCurrent()
        assertEquals(1.0f, viewModel.state.value.appearance.fontScale)
    }

    @Test
    fun transferFieldEventsAreRoutedToTheTransferHolder() = runAppViewModelTest {
        val viewModel = SyncSettingsViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(SyncSettingsContract.Event.EndpointChanged("https://dav.example.com"))
        assertEquals("https://dav.example.com", viewModel.state.value.endpoint)

        viewModel.onEvent(SyncSettingsContract.Event.UsernameChanged("alice"))
        assertEquals("alice", viewModel.state.value.username)

        viewModel.onEvent(SyncSettingsContract.Event.PasswordChanged("secret"))
        assertEquals("secret", viewModel.state.value.password)
    }

    @Test
    fun sourceAndBlockEventsAreRoutedToTheirHolders() = runAppViewModelTest {
        val harness = SyncSettingsViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(
            SyncSettingsContract.Event.SaveSocialSource(
                name = "Example",
                baseUrl = "https://social.example.com",
                accessToken = "token",
            ),
        )
        viewModel.onEvent(SyncSettingsContract.Event.AddKeywordBlock("spoiler"))
        runCurrent()

        assertEquals(1, harness.social.savedSources.size)
        assertEquals(listOf(listOf("spoiler")), harness.blocks.keywordCalls)
    }
}

private class SyncSettingsViewModelHarness {
    val sync = FakeSyncRepository()
    val executor = FakeProductActionExecutor()
    val scheduler = FakeReaderRefreshScheduler()
    val diagnostics = FakeRefreshCoordinator()
    val appearance = FakeAppearanceRepository()
    val collections = FakeSmartCollectionRepository()
    val social = FakeSocialRepository()
    val blocks = FakeContentBlockRepository()

    fun createViewModel(): SyncSettingsViewModel = SyncSettingsViewModel(
        executeProductAction = ExecuteProductActionUseCase(executor),
        observeWebDavConfig = ObserveWebDavConfigUseCase(sync),
        saveWebDavConfig = SaveWebDavConfigUseCase(sync),
        observeReaderScheduler = ObserveReaderSchedulerUseCase(scheduler),
        observeRefreshDiagnostics = ObserveRefreshDiagnosticsUseCase(diagnostics),
        appearanceRepository = appearance,
        smartCollectionRepository = collections,
        observeSocialSources = ObserveSocialSourcesUseCase(social),
        saveSocialSourceUseCase = SaveSocialSourceUseCase(social),
        removeSocialSourceUseCase = RemoveSocialSourceUseCase(social),
        observeContentBlocks = ObserveContentBlocksUseCase(blocks),
        addContentBlock = AddContentBlockUseCase(blocks),
        removeContentBlock = RemoveContentBlockUseCase(blocks),
    )
}
