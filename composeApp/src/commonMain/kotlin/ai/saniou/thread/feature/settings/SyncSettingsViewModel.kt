package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SmartCollectionRepository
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
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlin.time.Clock
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.content_block_added
import thread.composeapp.generated.resources.content_block_removed
import thread.composeapp.generated.resources.error_action_failed
import thread.composeapp.generated.resources.filter_bookmarked_only
import thread.composeapp.generated.resources.filter_unread_only
import thread.composeapp.generated.resources.s_1ad61173b4
import thread.composeapp.generated.resources.s_521889b79f
import thread.composeapp.generated.resources.s_6da9925ffe
import thread.composeapp.generated.resources.s_790909b45b
import thread.composeapp.generated.resources.s_86cbda7968
import thread.composeapp.generated.resources.s_d85e9647ff
import thread.composeapp.generated.resources.s_e0d57d4e7d
import thread.composeapp.generated.resources.s_f21ab6df37

/**
 * Thin Voyager lifecycle/scope adapter for the Sync settings screen.
 *
 * All behavior lives in four small holders (transfer, appearance, sources, blocks) that share
 * one [SyncSettingsStore]; this class only builds them and maps screen events onto them.
 */
class SyncSettingsViewModel(
    executeProductAction: ExecuteProductActionUseCase,
    observeWebDavConfig: ObserveWebDavConfigUseCase,
    saveWebDavConfig: SaveWebDavConfigUseCase,
    observeReaderScheduler: ObserveReaderSchedulerUseCase,
    observeRefreshDiagnostics: ObserveRefreshDiagnosticsUseCase,
    appearanceRepository: AppearanceRepository,
    smartCollectionRepository: SmartCollectionRepository,
    observeSocialSources: ObserveSocialSourcesUseCase,
    saveSocialSourceUseCase: SaveSocialSourceUseCase,
    removeSocialSourceUseCase: RemoveSocialSourceUseCase,
    observeContentBlocks: ObserveContentBlocksUseCase,
    addContentBlock: AddContentBlockUseCase,
    removeContentBlock: RemoveContentBlockUseCase,
) : ScreenModel {

    private val store = SyncSettingsStore()

    private val texts = SyncSettingsTextResolver { text ->
        when (text) {
            SyncSettingsText.WebDavSaved -> getString(Res.string.s_86cbda7968)
            SyncSettingsText.WebDavCleared -> getString(Res.string.s_521889b79f)
            SyncSettingsText.SmartCollectionSaved -> getString(Res.string.s_1ad61173b4)
            SyncSettingsText.SmartCollectionInvalid -> getString(Res.string.s_e0d57d4e7d)
            is SyncSettingsText.SmartCollectionQueryLabel ->
                getString(Res.string.s_790909b45b, text.query)
            SyncSettingsText.SmartCollectionUnreadLabel -> getString(Res.string.filter_unread_only)
            SyncSettingsText.SmartCollectionBookmarkedLabel ->
                getString(Res.string.filter_bookmarked_only)
            SyncSettingsText.SocialSourceSaved -> getString(Res.string.s_d85e9647ff)
            SyncSettingsText.SocialSourceInvalid -> getString(Res.string.s_6da9925ffe)
            SyncSettingsText.SocialSourceRemoved -> getString(Res.string.s_f21ab6df37)
            SyncSettingsText.ContentBlockAdded -> getString(Res.string.content_block_added)
            SyncSettingsText.ContentBlockRemoved -> getString(Res.string.content_block_removed)
            SyncSettingsText.ActionFailed -> getString(Res.string.error_action_failed)
        }
    }

    private val transfer = SyncSettingsTransferHolder(
        store = store,
        observeWebDavConfig = observeWebDavConfig,
        saveWebDavConfig = saveWebDavConfig,
        executeProductAction = executeProductAction,
        observeReaderScheduler = observeReaderScheduler,
        observeRefreshDiagnostics = observeRefreshDiagnostics,
        texts = texts,
        scope = screenModelScope,
    )

    private val appearance = SyncSettingsAppearanceHolder(
        store = store,
        appearanceRepository = appearanceRepository,
        smartCollectionRepository = smartCollectionRepository,
        texts = texts,
        now = { Clock.System.now().toEpochMilliseconds() },
        scope = screenModelScope,
    )

    private val sources = SyncSettingsSourcesHolder(
        store = store,
        observeSocialSources = observeSocialSources,
        saveSocialSource = saveSocialSourceUseCase,
        removeSocialSource = removeSocialSourceUseCase,
        texts = texts,
        now = { Clock.System.now().toEpochMilliseconds() },
        scope = screenModelScope,
    )

    private val blocks = SyncSettingsBlocksHolder(
        store = store,
        observeContentBlocks = observeContentBlocks,
        addContentBlock = addContentBlock,
        removeContentBlock = removeContentBlock,
        texts = texts,
        scope = screenModelScope,
    )

    val state: StateFlow<SyncSettingsUiState> = store.state

    fun onEvent(event: SyncSettingsContract.Event) {
        when (event) {
            is SyncSettingsContract.Event.EndpointChanged -> transfer.onEndpointChanged(event.value)
            is SyncSettingsContract.Event.UsernameChanged -> transfer.onUsernameChanged(event.value)
            is SyncSettingsContract.Event.PasswordChanged -> transfer.onPasswordChanged(event.value)
            SyncSettingsContract.Event.SaveWebDav -> transfer.saveWebDav()
            SyncSettingsContract.Event.ClearWebDav -> transfer.clearWebDav()
            SyncSettingsContract.Event.ExportLocal -> transfer.exportLocal()
            SyncSettingsContract.Event.ShowImportLocal -> transfer.showImportLocal()
            is SyncSettingsContract.Event.ImportLocal -> transfer.importLocal(event.payload)
            SyncSettingsContract.Event.BackupWebDav -> transfer.backupWebDav()
            SyncSettingsContract.Event.RestoreWebDav -> transfer.restoreWebDav()
            SyncSettingsContract.Event.DismissDialog -> transfer.dismissDialog()
            SyncSettingsContract.Event.MessageShown -> transfer.messageShown()

            is SyncSettingsContract.Event.AppearanceChanged -> appearance.changeAppearance(event.value)
            SyncSettingsContract.Event.ResetAppearance -> appearance.resetAppearance()
            is SyncSettingsContract.Event.SaveSmartCollection -> appearance.saveSmartCollection(
                name = event.name,
                query = event.query,
                unreadOnly = event.unreadOnly,
                bookmarkedOnly = event.bookmarkedOnly,
                sort = event.sort,
                groupBy = event.groupBy,
            )
            is SyncSettingsContract.Event.DeleteSmartCollection ->
                appearance.deleteSmartCollection(event.id)
            is SyncSettingsContract.Event.ToggleSmartCollectionPinned ->
                appearance.toggleSmartCollectionPinned(event.id, event.pinned)
            is SyncSettingsContract.Event.MoveSmartCollection ->
                appearance.moveSmartCollection(event.id, event.delta)

            is SyncSettingsContract.Event.SaveSocialSource ->
                sources.saveSource(event.name, event.baseUrl, event.accessToken)
            is SyncSettingsContract.Event.ToggleSocialSource -> sources.toggleSource(event.source)
            is SyncSettingsContract.Event.DeleteSocialSource -> sources.deleteSource(event.id)

            is SyncSettingsContract.Event.AddKeywordBlock -> blocks.addKeywordBlock(event.raw)
            is SyncSettingsContract.Event.AddUserBlock ->
                blocks.addUserBlock(event.userId, event.userName)
            is SyncSettingsContract.Event.RemoveContentBlock -> blocks.removeBlock(event.id)
        }
    }
}
