package ai.saniou.forum.workflow.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelActionsStateHolderTest {

    @Test
    fun noticeEmissionUpdatesStateAndReadAcknowledgesIt() = runTest {
        val notice = testNotice()
        val noticePort = FakeChannelNotice().apply { notices.value = notice }
        val (holder, store) = createHolder(noticePort)
        holder.start()
        runCurrent()

        assertSame(notice, store.state.value.notice)

        holder.markNoticeRead()
        runCurrent()
        assertEquals(listOf(notice.id), noticePort.markedRead)
    }

    @Test
    fun togglingAFavoriteCallsRepositoryAndRaisesAddedMessage() = runTest {
        val favorites = FakeChannelFavoriteActions()
        val (holder, store) = createHolder(
            favorites = favorites,
            initial = ChannelUiState(currentSourceId = "a"),
        )
        val channel = testChannel(id = "c1")

        holder.toggleFavorite(channel)
        runCurrent()

        assertEquals(listOf("a" to channel), favorites.toggles)
        assertEquals("added:${channel.name}", store.state.value.toastMessage)

        holder.toastShown()
        assertNull(store.state.value.toastMessage)
    }

    @Test
    fun togglingAnExistingFavoriteRaisesRemovedMessage() = runTest {
        val favorites = FakeChannelFavoriteActions()
        val (holder, store) = createHolder(
            favorites = favorites,
            initial = ChannelUiState(
                currentSourceId = "a",
                favoriteChannelIds = setOf("c1"),
            ),
        )
        val channel = testChannel(id = "c1")

        holder.toggleFavorite(channel)
        runCurrent()

        assertEquals("removed:${channel.name}", store.state.value.toastMessage)
    }

    @Test
    fun signFavoritesShowsRepositoryMessage() = runTest {
        val favorites = FakeChannelFavoriteActions().apply { signResult = Result.success("Signed!") }
        val (holder, store) = createHolder(
            favorites = favorites,
            initial = ChannelUiState(currentSourceId = "a"),
        )

        holder.signFavorites()
        runCurrent()

        assertEquals(listOf("a"), favorites.signedSourceIds)
        assertEquals("Signed!", store.state.value.toastMessage)
    }

    @Test
    fun signFavoritesFailureShowsLocalizedError() = runTest {
        val favorites = FakeChannelFavoriteActions().apply {
            signResult = Result.failure(IllegalStateException("no session"))
        }
        val (holder, store) = createHolder(
            favorites = favorites,
            initial = ChannelUiState(currentSourceId = "a"),
        )

        holder.signFavorites()
        runCurrent()

        assertEquals("failed:no session", store.state.value.toastMessage)
    }

    @Test
    fun signFavoritesWithoutSourceDoesNothing() = runTest {
        val favorites = FakeChannelFavoriteActions()
        val (holder, store) = createHolder(
            favorites = favorites,
            initial = ChannelUiState(currentSourceId = ""),
        )

        holder.signFavorites()
        runCurrent()

        assertTrue(favorites.signedSourceIds.isEmpty())
        assertNull(store.state.value.toastMessage)
    }

    @Test
    fun openImportRoutesTheWorkspaceToSettings() = runTest {
        val workspace = FakeChannelWorkspace()
        val (holder, _) = createHolder(workspace = workspace)

        holder.openImport()
        runCurrent()

        val updated = workspace.updates.single()
        assertEquals(WorkspaceDestination.SETTINGS, updated.destination)
        assertNull(updated.lastContent)
        assertEquals(1_000L, updated.updatedAtEpochMillis)
    }

    @Test
    fun openHealthRoutesTheWorkspaceToOperations() = runTest {
        val workspace = FakeChannelWorkspace()
        val (holder, _) = createHolder(workspace = workspace)

        holder.openHealth()
        runCurrent()

        val updated = workspace.updates.single()
        assertEquals(WorkspaceDestination.OPERATIONS, updated.destination)
        assertNull(updated.lastContent)
        assertEquals(1_000L, updated.updatedAtEpochMillis)
    }

    @Test
    fun workspaceShortcutsClearAnyRestorableContent() = runTest {
        val workspace = FakeChannelWorkspace(
            initial = ai.saniou.thread.domain.model.workspace.WorkspaceSession(
                lastContent = ai.saniou.thread.domain.model.workspace.RestorableContentReference(
                    kind = ai.saniou.thread.domain.model.workspace.RestorableContentKind.ARTICLE,
                    id = "article-1",
                    workspace = WorkspaceDestination.READER,
                ),
            ),
        )
        val (holder, _) = createHolder(workspace = workspace)

        holder.openImport()
        runCurrent()

        assertNull(workspace.updates.single().lastContent)
    }

    private fun TestScope.createHolder(
        notice: FakeChannelNotice = FakeChannelNotice(),
        favorites: FakeChannelFavoriteActions = FakeChannelFavoriteActions(),
        workspace: FakeChannelWorkspace = FakeChannelWorkspace(),
        initial: ChannelUiState = ChannelUiState(),
    ): Pair<ChannelActionsStateHolder, ChannelStateStore> {
        val store = ChannelStateStore(initial)
        val holder = ChannelActionsStateHolder(
            dependencies = ChannelActionsDependencies(
                notice = notice,
                favorites = favorites,
                workspace = workspace,
                text = FakeChannelText(),
                clock = { 1_000L },
            ),
            store = store,
            scope = backgroundScope,
        )
        return holder to store
    }
}