package ai.saniou.forum.workflow.home

import ai.saniou.forum.workflow.home.ChannelContract.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Composition root of the Channel presentation logic: builds the three narrow holders over one
 * shared state store and routes user events to the holder that owns them.
 *
 * The ViewModel only constructs this class and delegates. There is no business decision here
 * beyond routing; all state transitions happen in [ChannelReducer].
 */
class ChannelStateHolder(
    dependencies: ChannelDependencies,
    scope: CoroutineScope,
) {
    private val store = ChannelStateStore()

    private val catalog = ChannelCatalogStateHolder(
        dependencies = ChannelCatalogDependencies(
            sources = dependencies.sources,
            catalog = dependencies.catalog,
            initialize = dependencies.initialize,
            text = dependencies.text,
        ),
        store = store,
        scope = scope,
    )

    private val workspace = ChannelWorkspaceStateHolder(
        workspace = dependencies.workspace,
        store = store,
        now = dependencies.clock,
        scope = scope,
    )

    private val actions = ChannelActionsStateHolder(
        dependencies = ChannelActionsDependencies(
            notice = dependencies.notice,
            favorites = dependencies.favorites,
            workspace = dependencies.workspace,
            text = dependencies.text,
            clock = dependencies.clock,
        ),
        store = store,
        scope = scope,
    )

    val state: StateFlow<ChannelUiState> = store.state

    init {
        actions.start()
        scope.launch {
            val restored = workspace.restore()
            catalog.start(restored)
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.LoadCategories -> catalog.reload()
            is Event.SelectSource -> {
                if (catalog.selectSource(event.sourceId)) {
                    workspace.onSourceSelected(event.sourceId)
                }
            }

            is Event.SelectChannel -> workspace.selectChannel(event.channel)
            Event.SelectHome -> workspace.selectHome()
            is Event.ToggleCategory -> workspace.toggleCategory(event.groupId)
            is Event.ListPositionChanged -> workspace.updateListPosition(
                contextKey = event.contextKey,
                index = event.index,
                offset = event.offset,
            )

            is Event.ToggleFavorite -> actions.toggleFavorite(event.channel)
            Event.ToastShown -> actions.toastShown()
            Event.MarkNoticeRead -> actions.markNoticeRead()
            Event.SignFavorites -> actions.signFavorites()
            Event.OpenImport -> actions.openImport()
            Event.OpenHealth -> actions.openHealth()
        }
    }
}