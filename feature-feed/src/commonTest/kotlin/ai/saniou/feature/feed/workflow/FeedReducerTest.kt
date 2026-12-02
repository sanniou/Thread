package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.workspace.FeedWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshStatus
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeedReducerTest {

    private val forumSources = listOf(
        FeedContract.SourceOption("source-1", "Alpha"),
        FeedContract.SourceOption("source-2", "Beta"),
    )
    private val socialSources = listOf(
        FeedContract.SocialSourceOption("social-1", "Mastodon", "mastodon.test"),
    )

    @Test
    fun firstLoadSelectsEveryAvailableSource() {
        val reduced = FeedReducer.reduce(
            FeedUiState(),
            FeedAction.SourcesLoaded(forumSources, socialSources, FeedWorkspaceState()),
        )

        assertEquals(setOf("source-1", "source-2"), reduced.selectedSourceIds)
        assertEquals(setOf("social-1"), reduced.selectedSocialSourceIds)
        assertEquals(forumSources, reduced.sources)
        assertEquals(socialSources, reduced.socialSources)
    }

    @Test
    fun explicitPersistedSelectionIsIntersectedWithAvailability() {
        val reduced = FeedReducer.reduce(
            FeedUiState(),
            FeedAction.SourcesLoaded(
                forumSources,
                socialSources,
                FeedWorkspaceState(
                    selectedSourceIds = setOf("source-1", "removed"),
                    hasExplicitSourceSelection = true,
                    selectedSocialSourceIds = setOf("removed-social"),
                    hasExplicitSocialSourceSelection = true,
                ),
            ),
        )

        assertEquals(setOf("source-1"), reduced.selectedSourceIds)
        assertEquals(emptySet(), reduced.selectedSocialSourceIds)
    }

    @Test
    fun laterLoadsKeepTheCurrentSelectionInsteadOfResetting() {
        val state = FeedUiState(
            sources = forumSources,
            selectedSourceIds = setOf("source-2"),
            socialSources = socialSources,
            selectedSocialSourceIds = emptySet(),
        )

        val reduced = FeedReducer.reduce(
            state,
            FeedAction.SourcesLoaded(forumSources, socialSources, FeedWorkspaceState()),
        )

        assertEquals(setOf("source-2"), reduced.selectedSourceIds)
        assertEquals(emptySet(), reduced.selectedSocialSourceIds)
    }

    @Test
    fun restoredFlagsAndAnchorAreApplied() {
        val anchor = ListAnchor("source-1,source-2:reader=false:social=:social-1", 3, 0)

        val reduced = FeedReducer.reduce(
            FeedUiState(),
            FeedAction.SourcesLoaded(
                forumSources,
                socialSources,
                FeedWorkspaceState(includeReader = false, includeSocial = false, listAnchor = anchor),
            ),
        )

        assertEquals(false, reduced.includeReader)
        assertEquals(false, reduced.includeSocial)
        assertEquals(anchor, reduced.listAnchor)
    }

    @Test
    fun sourceToggledAddsThenRemoves() {
        val state = FeedUiState(selectedSourceIds = setOf("source-1"))

        val removed = FeedReducer.reduce(state, FeedAction.SourceToggled("source-1"))
        assertEquals(emptySet(), removed.selectedSourceIds)

        val added = FeedReducer.reduce(removed, FeedAction.SourceToggled("source-2"))
        assertEquals(setOf("source-2"), added.selectedSourceIds)
    }

    @Test
    fun selectAllAndClearCoverEveryForumSource() {
        val state = FeedUiState(sources = forumSources, selectedSourceIds = setOf("source-1"))

        val all = FeedReducer.reduce(state, FeedAction.AllSourcesSelected)
        assertEquals(setOf("source-1", "source-2"), all.selectedSourceIds)

        val cleared = FeedReducer.reduce(all, FeedAction.ForumSourcesCleared)
        assertEquals(emptySet(), cleared.selectedSourceIds)
    }

    @Test
    fun socialSourceTogglesAndBulkSelection() {
        val state = FeedUiState(socialSources = socialSources, selectedSocialSourceIds = emptySet())

        val toggled = FeedReducer.reduce(state, FeedAction.SocialSourceToggled("social-1"))
        assertEquals(setOf("social-1"), toggled.selectedSocialSourceIds)

        val all = FeedReducer.reduce(toggled, FeedAction.AllSocialSourcesSelected)
        assertEquals(setOf("social-1"), all.selectedSocialSourceIds)

        val cleared = FeedReducer.reduce(all, FeedAction.SocialSourcesCleared)
        assertEquals(emptySet(), cleared.selectedSocialSourceIds)
    }

    @Test
    fun inclusionTogglesFlipIndependently() {
        val reduced = FeedReducer.reduce(
            FeedReducer.reduce(FeedUiState(), FeedAction.ReaderInclusionToggled),
            FeedAction.SocialInclusionToggled,
        )

        assertEquals(false, reduced.includeReader)
        assertEquals(false, reduced.includeSocial)
    }

    @Test
    fun refreshStartedClearsTheMessageAndFinishedSetsIt() {
        val started = FeedReducer.reduce(
            FeedUiState(message = "old"),
            FeedAction.RefreshStarted,
        )
        assertTrue(started.isRefreshing)
        assertNull(started.message)

        val finished = FeedReducer.reduce(started, FeedAction.RefreshFinished("refreshed 2"))
        assertEquals(false, finished.isRefreshing)
        assertEquals("refreshed 2", finished.message)
    }

    @Test
    fun olderPostsTransitionsClearAndSetTheMessage() {
        val started = FeedReducer.reduce(
            FeedUiState(message = "old"),
            FeedAction.OlderPostsStarted,
        )
        assertTrue(started.isRefreshing)
        assertNull(started.message)

        val finished = FeedReducer.reduce(started, FeedAction.OlderPostsFinished("older loaded"))
        assertEquals(false, finished.isRefreshing)
        assertEquals("older loaded", finished.message)
    }

    @Test
    fun messageChangedAndConsumed() {
        val changed = FeedReducer.reduce(FeedUiState(), FeedAction.MessageChanged("post updated"))
        assertEquals("post updated", changed.message)

        val consumed = FeedReducer.reduce(changed, FeedAction.MessageConsumed)
        assertNull(consumed.message)
    }

    @Test
    fun diagnosticsKeepOnlyFailedForumAndReaderTasksNewestFirst() {
        val reduced = FeedReducer.reduce(
            FeedUiState(),
            FeedAction.RefreshDiagnosticsChanged(
                mapOf(
                    "forum:old" to testRefreshTask("forum:old", RefreshStatus.FAILED, 10),
                    "reader:new" to testRefreshTask("reader:new", RefreshStatus.FAILED, 40),
                    "social:ignored" to testRefreshTask("social:ignored", RefreshStatus.FAILED, 50),
                    "forum:ok" to testRefreshTask("forum:ok", RefreshStatus.SUCCEEDED, 60),
                ),
            ),
        )

        assertEquals(listOf("reader:new", "forum:old"), reduced.refreshFailures.map { it.key })
    }

    @Test
    fun listAnchorChangedStoresTheAnchor() {
        val anchor = ListAnchor("source-1:reader=true:social=:social-1", 8, 2)

        val reduced = FeedReducer.reduce(FeedUiState(), FeedAction.ListAnchorChanged(anchor))

        assertEquals(anchor, reduced.listAnchor)
    }

    @Test
    fun timelinePagingReplacementIsPureAndKeepsEverythingElse() {
        val pager: Flow<PagingData<TimelineItem>> = flowOf(PagingData.empty())
        val state = FeedUiState(selectedSourceIds = setOf("source-1"), message = "hello")

        val reduced = FeedReducer.reduce(state, FeedAction.TimelinePagingChanged(pager))

        assertSame(pager, reduced.timeline)
        assertEquals(state.copy(timeline = pager), reduced)

        // Every unrelated transition keeps the installed pager unchanged.
        val toggled = FeedReducer.reduce(reduced, FeedAction.ReaderInclusionToggled)
        assertSame(pager, toggled.timeline)
        assertSame(emptyFlow<PagingData<TimelineItem>>(), FeedUiState().timeline)
    }

}
