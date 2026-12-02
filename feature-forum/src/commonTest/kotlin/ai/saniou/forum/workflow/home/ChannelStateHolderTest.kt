package ai.saniou.forum.workflow.home

import ai.saniou.forum.workflow.home.ChannelContract.Event
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelStateHolderTest {

    @Test
    fun startupRestoresWorkspaceAndLoadsItsSource() = runTest {
        val workspace = FakeChannelWorkspace(
            WorkspaceSession(
                forumSourceId = "a",
                forum = ForumWorkspaceState(
                    sourceId = "a",
                    channelId = "c1",
                    expandedGroupId = "g1",
                ),
            ),
        )
        val sources = FakeChannelSources().apply { storedSourceId = "b" }
        val catalog = FakeChannelCatalog()
        catalog.channelsFor("a").emit(
            listOf(testChannel(id = "c1", groupId = "g1", groupName = "A Group")),
        )
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        sources.available.value = listOf(testSource("a"), testSource("b"))

        val holder = createHolder(sources, catalog, workspace)
        runCurrent()

        assertEquals("a", holder.state.value.currentSourceId)
        assertEquals("g1", holder.state.value.expandedGroupId)
        assertEquals("c1", holder.state.value.currentChannel?.id)
        assertEquals(listOf("a"), catalog.refreshes)
    }

    @Test
    fun selectSourceEventRoutesToCatalogAndWorkspacePersistence() = runTest {
        val workspace = FakeChannelWorkspace()
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        catalog.channelsFor("a").emit(emptyList())
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        sources.available.value = listOf(testSource("a"), testSource("b"))
        val holder = createHolder(sources, catalog, workspace)
        runCurrent()

        holder.onEvent(Event.SelectSource("b"))
        runCurrent()

        assertEquals("b", holder.state.value.currentSourceId)
        assertEquals("b", workspace.updates.last().forumSourceId)
        assertEquals(listOf("b"), sources.savedSourceIds)
    }

    @Test
    fun workspaceShortcutEventsRouteToTheActionsHolder() = runTest {
        val workspace = FakeChannelWorkspace()
        val sources = FakeChannelSources().apply { storedSourceId = "a" }
        val catalog = FakeChannelCatalog()
        catalog.channelsFor("a").emit(emptyList())
        catalog.favoritesFor("a").emit(emptyList())
        catalog.recentFor("a").emit(emptyList())
        sources.available.value = listOf(testSource("a"))
        val holder = createHolder(sources, catalog, workspace)
        runCurrent()

        holder.onEvent(Event.OpenImport)
        runCurrent()
        assertEquals(WorkspaceDestination.SETTINGS, workspace.updates.last().destination)

        holder.onEvent(Event.OpenHealth)
        runCurrent()
        assertEquals(WorkspaceDestination.OPERATIONS, workspace.updates.last().destination)
    }

    private fun kotlinx.coroutines.test.TestScope.createHolder(
        sources: FakeChannelSources,
        catalog: FakeChannelCatalog,
        workspace: FakeChannelWorkspace,
    ): ChannelStateHolder = ChannelStateHolder(
        dependencies = ChannelDependencies(
            sources = sources,
            catalog = catalog,
            initialize = {},
            workspace = workspace,
            notice = FakeChannelNotice(),
            favorites = FakeChannelFavoriteActions(),
            text = FakeChannelText(),
            clock = { CHANNEL_NOW },
        ),
        scope = backgroundScope,
    )
}