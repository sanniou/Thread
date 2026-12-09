package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Activity-slice and owner-queue behaviour of the profile reducer.
 *
 * These are the tests the old gap needed: before the plugin slices existed, the activity tab had
 * one chip row with a hard-coded "已解决" chip that sent action filter `15` — a filter no
 * reference client sends — and the owner's moderation queue had no surface at all.
 */
class ProfileExtrasReducerTest {

    private fun stateWithSlices(
        slices: List<UserHistorySlice> = UserHistorySlice.entries,
    ): ProfileState = testLoadedProfileState(
        profile = testProfile(
            supportsActionFilters = true,
            activitySlices = slices,
            canViewPendingPosts = true,
            isCurrentUser = true,
            canEditProfile = true,
        ),
        activeTab = ProfileTab.Activity,
    )

    // ---- activity slices ---------------------------------------------------------------------

    @Test
    fun onlySlicesTheSourceCanServeBecomeChips() {
        val state = stateWithSlices(slices = listOf(UserHistorySlice.Reactions, UserHistorySlice.Votes))

        val labels = state.activityFilters.map { it.label }

        assertEquals(listOf("全部", "点赞", "表情回应", "投票"), labels)
        assertTrue(
            ProfileActivityFilter.Boosts !in state.activityFilters,
            "a slice the connector did not advertise must not render a chip",
        )
        assertTrue(ProfileActivityFilter.Solved !in state.activityFilters)
    }

    @Test
    fun aSourceWithoutSlicesKeepsThePlainStreamOnly() {
        val state = stateWithSlices(slices = emptyList())

        assertEquals(
            listOf("全部", "点赞"),
            state.activityFilters.map { it.label },
        )
    }

    @Test
    fun selectingAReactionChipReadsTheReactionSliceNotAnActionFilter() {
        val state = stateWithSlices()

        val reduction = ProfileReducer.reduce(
            state,
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Reactions),
        )

        val effect = reduction.effects.filterIsInstance<ProfileEffect.LoadActions>().single()
        assertEquals(UserHistorySlice.Reactions, effect.slice)
        assertNull(effect.filter, "a plugin slice must not send a user_actions filter id")
        assertEquals(PageAnchor.Start, effect.anchor)
        assertEquals(UserHistorySlice.Reactions, reduction.state.activity.slice)
    }

    @Test
    fun aLateReactionPageCannotLandOnTheSolvedChip() {
        // Both plugin chips carry `filter == null`, so the filter id alone cannot tell them
        // apart; the slice is the second half of the page identity.
        val onSolved = stateWithSlices().copy(
            activity = ProfileActionList(
                phase = ProfileSectionPhase.Loading,
                filter = null,
                slice = UserHistorySlice.Solved,
            ),
        )

        val reduction = ProfileReducer.reduce(
            onSolved,
            ProfileEvent.ActionsLoaded(
                tab = ProfileTab.Activity,
                append = false,
                filter = null,
                data = ProfileActionPage(items = testProfileActions()),
                slice = UserHistorySlice.Reactions,
            ),
        )

        assertEquals(onSolved.activity, reduction.state.activity)
        assertTrue(reduction.state.activity.items.isEmpty())
    }

    @Test
    fun aPageForTheSelectedSliceLands() {
        val onReactions = stateWithSlices().copy(
            activity = ProfileActionList(
                phase = ProfileSectionPhase.Loading,
                filter = null,
                slice = UserHistorySlice.Reactions,
            ),
        )

        val reduction = ProfileReducer.reduce(
            onReactions,
            ProfileEvent.ActionsLoaded(
                tab = ProfileTab.Activity,
                append = false,
                filter = null,
                data = ProfileActionPage(items = testProfileActions()),
                slice = UserHistorySlice.Reactions,
            ),
        )

        assertEquals(2, reduction.state.activity.items.size)
        assertEquals(ProfileSectionPhase.Ready, reduction.state.activity.phase)
        assertEquals(UserHistorySlice.Reactions, reduction.state.activity.slice)
    }

    @Test
    fun loadMoreKeepsTheSliceItWasReading() {
        val onBoosts = stateWithSlices().copy(
            activity = ProfileActionList(
                items = testProfileActions(),
                phase = ProfileSectionPhase.Ready,
                filter = null,
                slice = UserHistorySlice.Boosts,
                nextToken = ai.saniou.thread.domain.paging.PageToken("opaque"),
            ),
        )

        val reduction = ProfileReducer.reduce(onBoosts, ProfileEvent.LoadMore)

        val effect = reduction.effects.filterIsInstance<ProfileEffect.LoadActions>().single()
        assertEquals(UserHistorySlice.Boosts, effect.slice)
        assertEquals(ProfileSectionPhase.LoadingMore, reduction.state.activity.phase)
    }

    @Test
    fun anUnrenderableChipIsIgnoredInsteadOfRequested() {
        val state = stateWithSlices(slices = listOf(UserHistorySlice.Reactions))

        val reduction = ProfileReducer.reduce(
            state,
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Solved),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(state.activity, reduction.state.activity)
    }

    // ---- owner moderation queue --------------------------------------------------------------

    @Test
    fun openingTheQueueReadsItOnlyForTheOwner() {
        val owner = stateWithSlices()

        val reduction = ProfileReducer.reduce(owner, ProfileEvent.OpenPendingPosts)

        val effect = reduction.effects.filterIsInstance<ProfileEffect.LoadPendingPosts>().single()
        assertEquals(owner.sourceId, effect.sourceId)
        assertEquals(owner.userId, effect.userId)
        assertEquals(ProfileSectionPhase.Loading, reduction.state.pending.phase)
    }

    @Test
    fun anotherUsersProfileCannotOpenTheQueue() {
        val other = testLoadedProfileState(
            profile = testProfile(canViewPendingPosts = true, isCurrentUser = false),
        )

        val reduction = ProfileReducer.reduce(other, ProfileEvent.OpenPendingPosts)

        assertTrue(
            reduction.effects.none { it is ProfileEffect.LoadPendingPosts },
            "the server refuses another user's queue, so the page must not even ask",
        )
        assertEquals(ProfileSectionPhase.Idle, reduction.state.pending.phase)
    }

    @Test
    fun withdrawingARowKeepsItUntilTheServerConfirms() {
        val loaded = stateWithSlices().copy(
            pending = ProfilePendingList(
                items = testPendingPosts(),
                phase = ProfileSectionPhase.Ready,
            ),
        )

        val reduction = ProfileReducer.reduce(
            loaded,
            ProfileEvent.WithdrawPendingPost("7001"),
        )

        assertEquals(2, reduction.state.pending.items.size, "no optimistic removal")
        assertEquals("7001", reduction.state.pending.withdrawingId)
        val effect = reduction.effects
            .filterIsInstance<ProfileEffect.WithdrawPendingPost>()
            .single()
        assertEquals("7001", effect.reviewableId)
    }

    @Test
    fun aConfirmedWithdrawRemovesExactlyThatRow() {
        val withdrawing = stateWithSlices().copy(
            pending = ProfilePendingList(
                items = testPendingPosts(),
                phase = ProfileSectionPhase.Ready,
                withdrawingId = "7001",
            ),
        )

        val reduction = ProfileReducer.reduce(
            withdrawing,
            ProfileEvent.PendingPostWithdrawn("7001"),
        )

        assertEquals(listOf("7002"), reduction.state.pending.items.map { it.id })
        assertNull(reduction.state.pending.withdrawingId)
        assertEquals("已撤回待审内容", reduction.state.bannerMessage)
    }

    @Test
    fun aFailedWithdrawKeepsTheRowAndReportsWhy() {
        val withdrawing = stateWithSlices().copy(
            pending = ProfilePendingList(
                items = testPendingPosts(),
                phase = ProfileSectionPhase.Ready,
                withdrawingId = "7001",
            ),
        )

        val reduction = ProfileReducer.reduce(
            withdrawing,
            ProfileEvent.PendingPostWithdrawFailed("7001", "该内容已被处理"),
        )

        assertEquals(2, reduction.state.pending.items.size)
        assertNull(reduction.state.pending.withdrawingId)
        assertEquals("该内容已被处理", reduction.state.pending.error)
    }

    @Test
    fun aSecondWithdrawTapWhileOneIsInFlightIsIgnored() {
        val withdrawing = stateWithSlices().copy(
            pending = ProfilePendingList(
                items = testPendingPosts(),
                phase = ProfileSectionPhase.Ready,
                withdrawingId = "7001",
            ),
        )

        val reduction = ProfileReducer.reduce(
            withdrawing,
            ProfileEvent.WithdrawPendingPost("7002"),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals("7001", reduction.state.pending.withdrawingId)
    }

    @Test
    fun navigatingToAnotherProfileDropsTheOwnersQueue() {
        val withQueue = stateWithSlices().copy(
            pending = ProfilePendingList(
                items = testPendingPosts(),
                phase = ProfileSectionPhase.Ready,
            ),
        )

        val reduction = ProfileReducer.reduce(
            withQueue,
            ProfileEvent.ProfileLoaded(
                testProfile(
                    displayName = "Bob",
                    canViewPendingPosts = true,
                    isCurrentUser = false,
                ),
            ),
        )

        assertTrue(reduction.state.pending.items.isEmpty())
    }

    // ---- local stat preference ---------------------------------------------------------------

    @Test
    fun togglingAStatOnlyAffectsItsOwnGroup() {
        val opened = stateWithSlices().copy(statsEditor = ProfileStatsEditor())

        val reduction = ProfileReducer.reduce(
            opened,
            ProfileEvent.ToggleStat(ProfileStatKey.LikesReceived),
        )

        val prefs = assertNotNull(reduction.state.statsEditor).prefs
        assertTrue(ProfileStatKey.LikesReceived !in prefs.hero)
        assertEquals(
            ProfileStatKey.of(ProfileStatGroup.Summary),
            prefs.summary,
            "a hero toggle must not touch the summary card",
        )
    }

    @Test
    fun savingAnUnchangedPreferenceJustClosesTheSheet() {
        val prefs = ProfileStatsPrefs.Default
        val opened = stateWithSlices().copy(
            statsPrefs = prefs,
            statsEditor = ProfileStatsEditor(prefs = prefs),
        )

        val reduction = ProfileReducer.reduce(opened, ProfileEvent.SaveStats)

        assertTrue(reduction.effects.isEmpty(), "nothing changed, so nothing is written")
        assertNull(reduction.state.statsEditor)
    }

    @Test
    fun savingAChangedPreferenceWritesItAndKeepsTheSheetOpenUntilItLands() {
        val changed = ProfileStatsPrefs.Default.toggle(ProfileStatKey.Bookmarks)
        val opened = stateWithSlices().copy(
            statsEditor = ProfileStatsEditor(prefs = changed),
        )

        val saving = ProfileReducer.reduce(opened, ProfileEvent.SaveStats)
        val effect = saving.effects.filterIsInstance<ProfileEffect.SaveStatsPrefs>().single()
        assertEquals(changed, effect.prefs)
        assertEquals(true, assertNotNull(saving.state.statsEditor).saving)

        val saved = ProfileReducer.reduce(
            saving.state,
            ProfileEvent.StatsSaved(changed),
        )
        assertEquals(changed, saved.state.statsPrefs)
        assertNull(saved.state.statsEditor)
    }

    @Test
    fun aFailedSaveKeepsTheSheetAndShowsTheReason() {
        val changed = ProfileStatsPrefs.Default.toggle(ProfileStatKey.Topics)
        val saving = stateWithSlices().copy(
            statsEditor = ProfileStatsEditor(prefs = changed, saving = true),
        )

        val reduction = ProfileReducer.reduce(
            saving,
            ProfileEvent.StatsSaveFailed("本机存储不可用"),
        )

        val editor = assertNotNull(reduction.state.statsEditor)
        assertEquals(false, editor.saving)
        assertEquals("本机存储不可用", editor.error)
        assertEquals(ProfileStatsPrefs.Default, reduction.state.statsPrefs)
    }

    @Test
    fun hiddenStatsAreDroppedFromTheCardWithoutInventingZeros() {
        val prefs = ProfileStatsPrefs.Default.toggle(ProfileStatKey.Followers)

        val kept = filterStats(
            listOf("主题" to "12", "关注者" to "90", "回复" to "34"),
            { it.first },
            prefs,
        )

        assertEquals(listOf("主题", "回复"), kept.map { it.first })
    }

    @Test
    fun storedNamesDecodeInDeclarationOrderAndUnknownNamesAreDropped() {
        val prefs = ProfileStatsPrefs.fromStored(
            hero = listOf("Following", "RemovedStat", "Topics"),
            summary = null,
        )

        assertEquals(
            listOf(ProfileStatKey.Topics, ProfileStatKey.Following),
            prefs.hero,
        )
        assertEquals(ProfileStatKey.of(ProfileStatGroup.Summary), prefs.summary)
    }

    @Test
    fun anEmptyStoredGroupStaysEmptyInsteadOfFallingBackToDefaults() {
        val prefs = ProfileStatsPrefs.fromStored(hero = emptyList(), summary = null)

        assertTrue(prefs.hero.isEmpty(), "hiding every hero stat is a real choice")
    }
}
