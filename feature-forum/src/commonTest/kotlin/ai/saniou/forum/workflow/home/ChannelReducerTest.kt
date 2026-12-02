package ai.saniou.forum.workflow.home

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ChannelReducerTest {

    private val labels = ChannelGroupLabels(favorites = "Favorites", recent = "Recent")

    @Test
    fun emptySourcesResetCatalogSelectionAndInitialization() {
        val previous = ChannelUiState(
            currentSourceId = "a",
            categoriesState = UiStateWrapper.Success(listOf(ChannelCategoryUiState("g", "G", emptyList()))),
            currentChannel = testChannel(),
            isCurrentSourceInitialized = false,
        )

        val state = ChannelReducer.reduce(
            previous,
            ChannelAction.SourcesChanged(
                sources = emptyList(),
                restoredSourceId = "a",
                savedSourceId = "a",
            ),
        )

        assertEquals("", state.currentSourceId)
        assertTrue(state.availableSources.isEmpty())
        assertEquals(UiStateWrapper.Success(emptyList()), state.categoriesState)
        assertNull(state.currentChannel)
        assertTrue(state.isCurrentSourceInitialized)
    }

    @Test
    fun sourcesChangedPrefersCurrentSourceWhenStillAvailable() {
        val state = ChannelReducer.reduce(
            ChannelUiState(currentSourceId = "b"),
            ChannelAction.SourcesChanged(
                sources = listOf(testSource("a"), testSource("b")),
                restoredSourceId = "a",
                savedSourceId = "a",
            ),
        )

        assertEquals("b", state.currentSourceId)
        assertEquals(listOf("a", "b"), state.availableSources.map { it.id })
    }

    @Test
    fun sourcesChangedFallsBackToRestoredSourceFirst() {
        val state = ChannelReducer.reduce(
            ChannelUiState(currentSourceId = "gone"),
            ChannelAction.SourcesChanged(
                sources = listOf(testSource("a"), testSource("b")),
                restoredSourceId = "b",
                savedSourceId = "a",
            ),
        )

        assertEquals("b", state.currentSourceId)
    }

    @Test
    fun sourcesChangedFallsBackToSavedSourceWhenRestoreIsGone() {
        val state = ChannelReducer.reduce(
            ChannelUiState(currentSourceId = ""),
            ChannelAction.SourcesChanged(
                sources = listOf(testSource("a"), testSource("b")),
                restoredSourceId = "gone",
                savedSourceId = "b",
            ),
        )

        assertEquals("b", state.currentSourceId)
    }

    @Test
    fun sourcesChangedFallsBackToFirstSource() {
        val state = ChannelReducer.reduce(
            ChannelUiState(currentSourceId = "gone"),
            ChannelAction.SourcesChanged(
                sources = listOf(testSource("a"), testSource("b")),
                restoredSourceId = null,
                savedSourceId = null,
            ),
        )

        assertEquals("a", state.currentSourceId)
    }

    @Test
    fun firstCatalogLoadRestoresLastOpenedChannelAndGroup() {
        val restored = testChannel(id = "c2", groupId = "g2", groupName = "Group 2")
        val state = ChannelReducer.reduce(
            ChannelUiState(categoriesState = UiStateWrapper.Loading, expandedGroupId = "g1"),
            ChannelAction.CatalogLoaded(
                groups = emptyList(),
                favoriteChannelIds = setOf("c2"),
                restoredChannel = restored,
            ),
        )

        assertEquals(restored, state.currentChannel)
        assertEquals("g2", state.expandedGroupId)
        assertEquals(setOf("c2"), state.favoriteChannelIds)
        assertEquals(UiStateWrapper.Success(emptyList()), state.categoriesState)
    }

    @Test
    fun firstCatalogLoadWithoutLastOpenedClearsChannel() {
        val state = ChannelReducer.reduce(
            ChannelUiState(
                categoriesState = UiStateWrapper.Error(AppError(message = "boom")),
                currentChannel = testChannel(id = "stale"),
            ),
            ChannelAction.CatalogLoaded(
                groups = emptyList(),
                favoriteChannelIds = emptySet(),
                restoredChannel = null,
            ),
        )

        assertNull(state.currentChannel)
    }

    @Test
    fun catalogLoadAfterSuccessKeepsSelectionAndGroup() {
        val current = testChannel(id = "c1", groupId = "g1")
        val loaded = testChannel(id = "c2", groupId = "g2")
        val state = ChannelReducer.reduce(
            ChannelUiState(
                categoriesState = UiStateWrapper.Success(emptyList()),
                currentChannel = current,
                expandedGroupId = "g1",
            ),
            ChannelAction.CatalogLoaded(
                groups = emptyList(),
                favoriteChannelIds = emptySet(),
                restoredChannel = loaded,
            ),
        )

        assertSame(current, state.currentChannel)
        assertEquals("g1", state.expandedGroupId)
    }

    @Test
    fun catalogFailureKeepsRetryCallback() {
        var retries = 0
        val appError = AppError(message = "offline", onRetry = { retries++ })

        val state = ChannelReducer.reduce(
            ChannelUiState(),
            ChannelAction.CatalogFailed(appError),
        )

        val error = state.categoriesState as UiStateWrapper.Error
        assertSame(appError, error.error)
        error.error.onRetry?.invoke()
        assertEquals(1, retries)
    }

    @Test
    fun buildGroupsOrdersRecentFavoritesThenForumGroups() {
        val forums = listOf(
            testChannel(id = "c1", groupId = "g1", groupName = "Group 1"),
            testChannel(id = "c2", groupId = "g1", groupName = "Group 1"),
            testChannel(id = "c3", groupId = "g2", groupName = "Group 2"),
        )
        val favorites = listOf(testChannel(id = "f1", groupId = "f", groupName = "Fav"))
        val recent = listOf(testChannel(id = "r1", groupId = "g1", groupName = "Group 1"))

        val groups = ChannelReducer.buildGroups(forums, favorites, recent, labels)

        assertEquals(
            listOf(ChannelReducer.RECENT_GROUP_ID, ChannelReducer.FAVORITE_GROUP_ID, "g1", "g2"),
            groups.map { it.id },
        )
        assertEquals(listOf("Recent", "Favorites", "Group 1", "Group 2"), groups.map { it.name })
        assertEquals(listOf("c1", "c2"), groups[2].channels.map { it.id })
    }

    @Test
    fun buildGroupsSkipsBlankGroupNamesAndEmptyRecentGroup() {
        val forums = listOf(
            testChannel(id = "c1", groupId = "g1", groupName = ""),
            testChannel(id = "c2", groupId = "g2", groupName = "Group 2"),
        )

        val groups = ChannelReducer.buildGroups(
            forums = forums,
            favorites = emptyList(),
            recent = emptyList(),
            labels = labels,
        )

        assertEquals(listOf(ChannelReducer.FAVORITE_GROUP_ID, "g2"), groups.map { it.id })
    }

    @Test
    fun toggleCategoryCollapsesOnlyTheSameGroup() {
        val expanded = ChannelReducer.reduce(
            ChannelUiState(expandedGroupId = "g1"),
            ChannelAction.ExpandedGroupToggled("g2"),
        )
        assertEquals("g2", expanded.expandedGroupId)

        val collapsed = ChannelReducer.reduce(
            expanded,
            ChannelAction.ExpandedGroupToggled("g2"),
        )
        assertNull(collapsed.expandedGroupId)
    }

    @Test
    fun channelSelectionExpandsItsGroupAndHomeClearsIt() {
        val channel = testChannel(id = "c9", groupId = "g9")
        val selected = ChannelReducer.reduce(
            ChannelUiState(),
            ChannelAction.ChannelSelected(channel),
        )
        assertSame(channel, selected.currentChannel)
        assertEquals("g9", selected.expandedGroupId)

        val home = ChannelReducer.reduce(selected, ChannelAction.HomeSelected)
        assertNull(home.currentChannel)
        assertEquals("g9", home.expandedGroupId)
    }

    @Test
    fun listAnchorIsStoredInState() {
        val anchor = ListAnchor("a:c1", 4, 12)
        val state = ChannelReducer.reduce(
            ChannelUiState(),
            ChannelAction.ListAnchorChanged(anchor),
        )
        assertSame(anchor, state.listAnchor)
    }

    @Test
    fun refreshDiagnosticsKeepOnlyFailedCatalogTasksOfCurrentSource() {
        val state = ChannelReducer.reduce(
            ChannelUiState(currentSourceId = "a"),
            ChannelAction.RefreshDiagnosticsChanged(
                listOf(
                    testRefreshTask("forum:a:catalog"),
                    testRefreshTask("forum:b:catalog"),
                    testRefreshTask("forum:a:catalog", status = RefreshStatus.SUCCEEDED),
                    testRefreshTask("feed:a:timeline"),
                ),
            ),
        )

        assertEquals(listOf("forum:a:catalog"), state.refreshFailures.map { it.key })
    }

    @Test
    fun workspaceRestoreAppliesGroupAndAnchorOnly() {
        val anchor = ListAnchor("a:c1", 2, 3)
        val state = ChannelReducer.reduce(
            ChannelUiState(currentChannel = testChannel()),
            ChannelAction.WorkspaceRestored(
                ForumWorkspaceState(
                    sourceId = "a",
                    channelId = "c1",
                    expandedGroupId = "g1",
                    listAnchor = anchor,
                ),
            ),
        )

        assertEquals("g1", state.expandedGroupId)
        assertSame(anchor, state.listAnchor)
        assertEquals("c1", state.currentChannel?.id)
    }

    @Test
    fun toastAndNoticeLifecycle() {
        val notice = testNotice()
        val raised = ChannelReducer.reduce(
            ChannelUiState(),
            ChannelAction.ToastRaised("hello"),
        )
        assertEquals("hello", raised.toastMessage)

        val shown = ChannelReducer.reduce(raised, ChannelAction.ToastShown)
        assertNull(shown.toastMessage)

        val loaded = ChannelReducer.reduce(shown, ChannelAction.NoticeLoaded(notice))
        assertSame(notice, loaded.notice)
    }
}