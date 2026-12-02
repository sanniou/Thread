package ai.saniou.forum.workflow.home

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.state.toAppError
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.repository.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Narrow dependency set of the sources/catalog holder. */
data class ChannelCatalogDependencies(
    val sources: ChannelSources,
    val catalog: ChannelCatalog,
    val initialize: suspend () -> Unit,
    val text: ChannelText,
)

/**
 * Owns source availability, source switching and the drawer catalog.
 *
 * The holder reads/writes the shared [ChannelStateStore] and never touches Compose, Voyager,
 * Kodein or Android APIs, so it can run on a test scheduler with fake ports.
 */
class ChannelCatalogStateHolder(
    private val dependencies: ChannelCatalogDependencies,
    private val store: ChannelStateStore,
    private val scope: CoroutineScope,
) {
    private var categoriesJob: Job? = null
    private var initCheckJob: Job? = null
    private var restoredForum = ForumWorkspaceState()
    private var started = false

    /** Starts the long-lived collectors after the workspace restore completed. */
    fun start(restored: ForumWorkspaceState) {
        if (started) return
        started = true
        restoredForum = restored
        scope.launch {
            dependencies.catalog.refreshFailures().collect { tasks ->
                store.dispatch(ChannelAction.RefreshDiagnosticsChanged(tasks.values))
            }
        }
        scope.launch {
            dependencies.sources.available().collect(::onSources)
        }
    }

    /** Re-runs the catalog load; used by the retry banner and [ChannelContract.Event.LoadCategories]. */
    fun reload() {
        loadCategories()
    }

    /**
     * Switches the active source. Returns whether the selection actually changed, so the
     * caller can persist the workspace only for a real switch.
     */
    fun selectSource(sourceId: String): Boolean {
        if (store.state.value.currentSourceId == sourceId) return false
        scope.launch { dependencies.sources.saveCurrentSourceId(sourceId) }
        store.dispatch(ChannelAction.SourceSelected(sourceId))
        observeSourceInitialization(sourceId)
        loadCategories()
        return true
    }

    private suspend fun onSources(sources: List<Source>) {
        if (sources.isEmpty()) {
            store.dispatch(
                ChannelAction.SourcesChanged(
                    sources = sources,
                    restoredSourceId = restoredForum.sourceId,
                    savedSourceId = null,
                ),
            )
            return
        }
        val savedSourceId = dependencies.sources.currentSourceId()
        val previousSourceId = store.state.value.currentSourceId
        store.dispatch(
            ChannelAction.SourcesChanged(
                sources = sources,
                restoredSourceId = restoredForum.sourceId,
                savedSourceId = savedSourceId,
            ),
        )
        val current = store.state.value
        if (current.currentSourceId != previousSourceId ||
            current.categoriesState is UiStateWrapper.Loading
        ) {
            observeSourceInitialization(current.currentSourceId)
            loadCategories()
        }
    }

    private fun observeSourceInitialization(sourceId: String) {
        initCheckJob?.cancel()
        initCheckJob = scope.launch {
            val source = store.state.value.availableSources.find { it.id == sourceId }
                ?: return@launch
            dependencies.sources.isInitialized(source).collect { isInitialized ->
                store.dispatch(ChannelAction.SourceInitializationChanged(isInitialized))
            }
        }
    }

    private fun loadCategories() {
        categoriesJob?.cancel()
        categoriesJob = scope.launch {
            store.dispatch(ChannelAction.CatalogLoading)
            dependencies.initialize()

            val lastOpenedForum = dependencies.catalog.lastOpenedChannel()
            val currentSourceId = store.state.value.currentSourceId
            val restoredChannelId = when {
                restoredForum.sourceId == currentSourceId -> restoredForum.channelId
                lastOpenedForum?.sourceId == currentSourceId -> lastOpenedForum.id
                else -> null
            }

            val forumsFlow = dependencies.catalog.channels(currentSourceId)
            val favoritesFlow = dependencies.catalog.favorites(currentSourceId)
            val recentFlow = dependencies.catalog.recent(currentSourceId)

            launch {
                dependencies.catalog.refresh(currentSourceId)
                    .onFailure { error ->
                        if (store.state.value.categoriesState is UiStateWrapper.Loading) {
                            store.dispatch(
                                ChannelAction.CatalogFailed(error.toAppError(::loadCategories)),
                            )
                        }
                    }
            }

            combine(forumsFlow, favoritesFlow, recentFlow) { forums, favorites, recent ->
                Triple(forums, favorites, recent)
            }.catch { error ->
                store.dispatch(ChannelAction.CatalogFailed(error.toAppError(::loadCategories)))
            }.collect { (forums, favorites, recent) ->
                val groups = ChannelReducer.buildGroups(
                    forums = forums,
                    favorites = favorites,
                    recent = recent,
                    labels = dependencies.text.groupLabels(),
                )
                val restoredChannel: Channel? = restoredChannelId?.let { id ->
                    (forums + favorites).find { it.id == id }
                }
                store.dispatch(
                    ChannelAction.CatalogLoaded(
                        groups = groups,
                        favoriteChannelIds = favorites.map { it.id }.toSet(),
                        restoredChannel = restoredChannel,
                    ),
                )
            }
        }
    }
}