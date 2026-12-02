package ai.saniou.forum.workflow.home

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelCatalogStateHolderTest {

    @Test
    fun emptySourcesClearStateAndSkipCatalogWork() = runTest {
        val sources = FakeChannelSources()
        val catalog = FakeChannelCatalog()
        val (holder, store) = createHolder(
            sources = sources,
            catalog = catalog,
            initial = ChannelUiState(
                categoriesState = UiStateWrapper.Success(
                    listOf(ChannelCategoryUiState("g", "Group", emptyList())),
                ),
                currentChannel = testChannel(),
            ),
        )

        holder.start(ForumWorkspaceState())
        runCurrent()

        assertEquals("", store.state.value.currentSourceId)
        assertTrue(store.state.value.availableSources.isEmpty())
        assertEquals(UiStateWrapper.Success(emptyList()), store.state.value.categoriesState)
        assertTrue(catalog.refreshes.isEmpty())
    }

    @Test
    fun firstSourceEmissionSelectsSavedSourceAndLoadsCatalog() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "b" }
        val catalog = FakeChannelCatalog()
        val channel = testChannel(id = "bc", groupId = "bg", groupName = "B Group")
        catalog.channelsFor("b").emit(listOf(channel))
        catalog.favoritesFor("b").emit(listOf(testChannel(id = "fav", groupId = "f", groupName = "F")))
        catalog.recentFor("b").emit(emptyList())

        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"), testSource("b"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        assertEquals("b", store.state.value.currentSourceId)
        assertEquals(listOf("b"), catalog.refreshes)
        val groups = assertIs<UiStateWrapper.Success<List<ChannelCategoryUiState>>>(
            store.state.value.categoriesState,
        ).value
        assertEquals(
            listOf(ChannelReducer.FAVORITE_GROUP_ID, "bg"),
            groups.map { it.id },
        )
        assertEquals(setOf("fav"), store.state.value.favoriteChannelIds)
    }

    @Test
    fun catalogStartsInLoadingBeforeAnyDataArrives() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        val (holder, store) = createHolder(sources, catalog)

        sources.available.value = listOf(testSource("a"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        assertIs<UiStateWrapper.Loading>(store.state.value.categoriesState)
    }

    @Test
    fun selectSourcePersistsPreferenceAndReloadsCatalog() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        catalog.channelsFor("a").emit(listOf(testChannel(id = "ac", groupName = "A Group")))
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"), testSource("b"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        assertTrue(holder.selectSource("b"))
        runCurrent()
        assertEquals(listOf("b"), sources.savedSourceIds)
        assertEquals(listOf("a", "b"), catalog.refreshes)
        assertEquals("b", store.state.value.currentSourceId)
        assertIs<UiStateWrapper.Loading>(store.state.value.categoriesState)

        catalog.channelsFor("b").emit(listOf(testChannel(id = "bc", groupName = "B Group")))
        catalog.favoritesFor("b").emit(emptyList())
        catalog.recentFor("b").emit(emptyList())
        runCurrent()

        val groups = assertIs<UiStateWrapper.Success<List<ChannelCategoryUiState>>>(
            store.state.value.categoriesState,
        ).value
        assertEquals(listOf("Favorites", "B Group"), groups.map { it.name })
    }

    @Test
    fun selectingTheCurrentSourceIsIgnored() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        assertFalse(holder.selectSource("a"))
        assertTrue(sources.savedSourceIds.isEmpty())
        assertEquals(1, catalog.refreshes.size)
        assertEquals("a", store.state.value.currentSourceId)
    }

    @Test
    fun refreshFailureWhileLoadingRaisesRetryableError() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog().apply {
            refreshHandler = { Result.failure(IllegalStateException("catalog offline")) }
        }
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        val error = assertIs<UiStateWrapper.Error>(store.state.value.categoriesState)
        assertNotNull(error.error.onRetry)

        catalog.refreshHandler = { Result.success(Unit) }
        catalog.channelsFor("a").emit(emptyList())
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        error.error.onRetry?.invoke()
        runCurrent()

        assertTrue(store.state.value.categoriesState is UiStateWrapper.Success)
        assertEquals(2, catalog.refreshes.size)
    }

    @Test
    fun refreshFailureAfterCatalogSuccessIsIgnored() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val gate = CompletableDeferred<Result<Unit>>()
        val catalog = FakeChannelCatalog().apply { refreshHandler = { gate.await() } }
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        catalog.channelsFor("a").emit(listOf(testChannel(groupName = "A Group")))
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        runCurrent()
        assertTrue(store.state.value.categoriesState is UiStateWrapper.Success)

        gate.complete(Result.failure(IllegalStateException("late failure")))
        runCurrent()

        assertTrue(store.state.value.categoriesState is UiStateWrapper.Success)
    }

    @Test
    fun staleCatalogFromPreviousSourceDoesNotOverwriteNewSource() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        catalog.channelsFor("a").emit(listOf(testChannel(id = "a1", groupName = "A Group")))
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"), testSource("b"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        assertTrue(holder.selectSource("b"))
        catalog.channelsFor("b").emit(listOf(testChannel(id = "b1", groupName = "B Group")))
        catalog.favoritesFor("b").emit(emptyList())
        catalog.recentFor("b").emit(emptyList())
        runCurrent()

        catalog.channelsFor("a").emit(listOf(testChannel(id = "a2", groupName = "Stale A")))
        runCurrent()

        val groups = assertIs<UiStateWrapper.Success<List<ChannelCategoryUiState>>>(
            store.state.value.categoriesState,
        ).value
        assertEquals("B Group", groups.last().name)
        assertEquals("b1", groups.last().channels.single().id)
    }

    @Test
    fun sourceInitializationIsObservedForTheSelectedSource() = runTest {
        val sources = FakeChannelSources().apply {
            storedSourceId = "a"
            initialized.value = false
        }
        val catalog = FakeChannelCatalog()
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"))
        holder.start(ForumWorkspaceState())
        runCurrent()
        assertFalse(store.state.value.isCurrentSourceInitialized)

        sources.initialized.value = true
        runCurrent()
        assertTrue(store.state.value.isCurrentSourceInitialized)
    }

    @Test
    fun refreshDiagnosticsAreFilteredBySelectedSource() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"))
        holder.start(ForumWorkspaceState())
        runCurrent()

        catalog.refreshFailures.value = mapOf(
            "forum:a:catalog" to testRefreshTask("forum:a:catalog"),
            "forum:b:catalog" to testRefreshTask("forum:b:catalog"),
        )
        runCurrent()

        assertEquals(
            listOf("forum:a:catalog"),
            store.state.value.refreshFailures.map { it.key },
        )
    }

    @Test
    fun restoredSourceIsUsedBeforeSavedPreference() = runTest {
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        val (holder, store) = createHolder(sources, catalog)
        sources.available.value = listOf(testSource("a"), testSource("b"))
        holder.start(ForumWorkspaceState(sourceId = "b"))
        runCurrent()

        assertEquals("b", store.state.value.currentSourceId)
        assertEquals(listOf("b"), catalog.refreshes)
    }

    private fun TestScope.createHolder(
        sources: FakeChannelSources,
        catalog: FakeChannelCatalog,
        initial: ChannelUiState = ChannelUiState(),
    ): Pair<ChannelCatalogStateHolder, ChannelStateStore> {
        val store = ChannelStateStore(initial)
        val holder = ChannelCatalogStateHolder(
            dependencies = ChannelCatalogDependencies(
                sources = sources,
                catalog = catalog,
                initialize = {},
                text = FakeChannelText(),
            ),
            store = store,
            scope = backgroundScope,
        )
        return holder to store
    }
}