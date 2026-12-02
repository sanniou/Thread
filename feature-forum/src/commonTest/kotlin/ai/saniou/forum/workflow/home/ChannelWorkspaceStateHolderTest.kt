package ai.saniou.forum.workflow.home

import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelWorkspaceStateHolderTest {

    @Test
    fun restoreAppliesGroupAndListAnchor() = runTest {
        val anchor = ListAnchor("a:c1", 2, 7)
        val workspace = FakeChannelWorkspace(
            WorkspaceSession(
                forumSourceId = "a",
                forum = ForumWorkspaceState(
                    sourceId = "a",
                    channelId = "c1",
                    expandedGroupId = "g1",
                    listAnchor = anchor,
                ),
            ),
        )
        val (holder, store) = createHolder(workspace)

        val restored = holder.restore()

        assertEquals("a", restored.sourceId)
        assertEquals("g1", store.state.value.expandedGroupId)
        assertSame(anchor, store.state.value.listAnchor)
    }

    @Test
    fun selectChannelUpdatesStateAndPersistsForumContext() = runTest {
        val workspace = FakeChannelWorkspace()
        val (holder, store) = createHolder(workspace, ChannelUiState(currentSourceId = "a"))
        val channel = testChannel(id = "c2", groupId = "g2", sourceId = "a")

        holder.selectChannel(channel)
        runCurrent()

        assertSame(channel, store.state.value.currentChannel)
        assertEquals("g2", store.state.value.expandedGroupId)
        assertEquals(listOf<Any?>(channel), workspace.lastOpenedSaved)
        val persisted = workspace.updates.last()
        assertEquals("a", persisted.forumSourceId)
        assertEquals("c2", persisted.forum.channelId)
        assertEquals("g2", persisted.forum.expandedGroupId)
        assertNull(persisted.forum.listAnchor)
        assertEquals(CHANNEL_NOW, persisted.updatedAtEpochMillis)
    }

    @Test
    fun selectChannelKeepsAnchorOnlyForTheSameChannelContext() = runTest {
        val anchor = ListAnchor("a:c1", 3, 4)
        val workspace = FakeChannelWorkspace()
        val (holder, store) = createHolder(
            workspace,
            ChannelUiState(currentSourceId = "a", listAnchor = anchor),
        )
        val channel = testChannel(id = "c1", groupId = "g1", sourceId = "a")

        holder.selectChannel(channel)
        runCurrent()

        assertEquals(anchor, workspace.updates.last().forum.listAnchor)
        assertSame(anchor, store.state.value.listAnchor)
    }

    @Test
    fun selectHomeClearsChannelAndAnchorButKeepsSourceAndGroup() = runTest {
        val workspace = FakeChannelWorkspace()
        val anchor = ListAnchor("a:c1", 1, 0)
        val (holder, store) = createHolder(
            workspace,
            ChannelUiState(
                currentSourceId = "a",
                currentChannel = testChannel(id = "c1"),
                expandedGroupId = "g1",
                listAnchor = anchor,
            ),
        )

        holder.selectHome()
        runCurrent()

        assertNull(store.state.value.currentChannel)
        val persisted = workspace.updates.last()
        assertEquals("a", persisted.forumSourceId)
        assertNull(persisted.forum.channelId)
        assertEquals("g1", persisted.forum.expandedGroupId)
        assertNull(persisted.forum.listAnchor)
    }

    @Test
    fun toggleCategoryExpandsAndPersistsIt() = runTest {
        val workspace = FakeChannelWorkspace()
        val (holder, store) = createHolder(workspace, ChannelUiState(currentSourceId = "a"))

        holder.toggleCategory("g3")
        runCurrent()
        assertEquals("g3", store.state.value.expandedGroupId)
        assertEquals("g3", workspace.updates.last().forum.expandedGroupId)

        holder.toggleCategory("g3")
        runCurrent()
        assertNull(store.state.value.expandedGroupId)
        assertNull(workspace.updates.last().forum.expandedGroupId)
    }

    @Test
    fun listPositionUpdatesStateAndPersistsAnchor() = runTest {
        val workspace = FakeChannelWorkspace()
        val (holder, store) = createHolder(workspace, ChannelUiState(currentSourceId = "a"))

        holder.updateListPosition("a:c1", 5, 11)
        runCurrent()

        assertEquals(ListAnchor("a:c1", 5, 11), store.state.value.listAnchor)
        assertEquals(ListAnchor("a:c1", 5, 11), workspace.updates.last().forum.listAnchor)
    }

    @Test
    fun sourceSelectionPersistsEmptyChannelAndAnchor() = runTest {
        val workspace = FakeChannelWorkspace()
        val (holder, _) = createHolder(
            workspace,
            ChannelUiState(
                currentSourceId = "a",
                currentChannel = testChannel(id = "c1"),
                listAnchor = ListAnchor("a:c1", 1, 1),
            ),
        )

        holder.onSourceSelected("b")
        runCurrent()

        val persisted = workspace.updates.last()
        assertEquals("b", persisted.forumSourceId)
        assertEquals("b", persisted.forum.sourceId)
        assertNull(persisted.forum.channelId)
        assertNull(persisted.forum.listAnchor)
    }

    private fun TestScope.createHolder(
        workspace: FakeChannelWorkspace,
        initial: ChannelUiState = ChannelUiState(),
    ): Pair<ChannelWorkspaceStateHolder, ChannelStateStore> {
        val store = ChannelStateStore(initial)
        val holder = ChannelWorkspaceStateHolder(
            workspace = workspace,
            store = store,
            now = { CHANNEL_NOW },
            scope = backgroundScope,
        )
        return holder to store
    }
}