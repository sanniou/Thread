package ai.saniou.thread.v2.profile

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
    ): ProfileStateV2 = testLoadedProfileState(
        profile = testProfileV2(
            supportsActionFilters = true,
            activitySlices = slices,
            canViewPendingPosts = true,
            isCurrentUser = true,
            canEditProfile = true,
        ),
        activeTab = ProfileTabV2.Activity,
    )

    // ---- activity slices ---------------------------------------------------------------------

    @Test
    fun onlySlicesTheSourceCanServeBecomeChips() {
        val state = stateWithSlices(slices = listOf(UserHistorySlice.Reactions, UserHistorySlice.Votes))

        val labels = state.activityFilters.map { it.label }

        assertEquals(listOf("全部", "点赞", "表情回应", "投票"), labels)
        assertTrue(
            ProfileActivityFilterV2.Boosts !in state.activityFilters,
            "a slice the connector did not advertise must not render a chip",
        )
        assertTrue(ProfileActivityFilterV2.Solved !in state.activityFilters)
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

        val reduction = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Reactions),
        )

        val effect = reduction.effects.filterIsInstance<ProfileEffectV2.LoadActions>().single()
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
            activity = ProfileActionListV2(
                phase = ProfileSectionPhaseV2.Loading,
                filter = null,
                slice = UserHistorySlice.Solved,
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            onSolved,
            ProfileEventV2.ActionsLoaded(
                tab = ProfileTabV2.Activity,
                append = false,
                filter = null,
                data = ProfileActionPageV2(items = testProfileActions()),
                slice = UserHistorySlice.Reactions,
            ),
        )

        assertEquals(onSolved.activity, reduction.state.activity)
        assertTrue(reduction.state.activity.items.isEmpty())
    }

    @Test
    fun aPageForTheSelectedSliceLands() {
        val onReactions = stateWithSlices().copy(
            activity = ProfileActionListV2(
                phase = ProfileSectionPhaseV2.Loading,
                filter = null,
                slice = UserHistorySlice.Reactions,
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            onReactions,
            ProfileEventV2.ActionsLoaded(
                tab = ProfileTabV2.Activity,
                append = false,
                filter = null,
                data = ProfileActionPageV2(items = testProfileActions()),
                slice = UserHistorySlice.Reactions,
            ),
        )

        assertEquals(2, reduction.state.activity.items.size)
        assertEquals(ProfileSectionPhaseV2.Ready, reduction.state.activity.phase)
        assertEquals(UserHistorySlice.Reactions, reduction.state.activity.slice)
    }

    @Test
    fun loadMoreKeepsTheSliceItWasReading() {
        val onBoosts = stateWithSlices().copy(
            activity = ProfileActionListV2(
                items = testProfileActions(),
                phase = ProfileSectionPhaseV2.Ready,
                filter = null,
                slice = UserHistorySlice.Boosts,
                nextToken = ai.saniou.thread.domain.paging.PageToken("opaque"),
            ),
        )

        val reduction = ProfileReducerV2.reduce(onBoosts, ProfileEventV2.LoadMore)

        val effect = reduction.effects.filterIsInstance<ProfileEffectV2.LoadActions>().single()
        assertEquals(UserHistorySlice.Boosts, effect.slice)
        assertEquals(ProfileSectionPhaseV2.LoadingMore, reduction.state.activity.phase)
    }

    @Test
    fun anUnrenderableChipIsIgnoredInsteadOfRequested() {
        val state = stateWithSlices(slices = listOf(UserHistorySlice.Reactions))

        val reduction = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Solved),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(state.activity, reduction.state.activity)
    }

    // ---- owner moderation queue --------------------------------------------------------------

    @Test
    fun openingTheQueueReadsItOnlyForTheOwner() {
        val owner = stateWithSlices()

        val reduction = ProfileReducerV2.reduce(owner, ProfileEventV2.OpenPendingPosts)

        val effect = reduction.effects.filterIsInstance<ProfileEffectV2.LoadPendingPosts>().single()
        assertEquals(owner.sourceId, effect.sourceId)
        assertEquals(owner.userId, effect.userId)
        assertEquals(ProfileSectionPhaseV2.Loading, reduction.state.pending.phase)
    }

    @Test
    fun anotherUsersProfileCannotOpenTheQueue() {
        val other = testLoadedProfileState(
            profile = testProfileV2(canViewPendingPosts = true, isCurrentUser = false),
        )

        val reduction = ProfileReducerV2.reduce(other, ProfileEventV2.OpenPendingPosts)

        assertTrue(
            reduction.effects.none { it is ProfileEffectV2.LoadPendingPosts },
            "the server refuses another user's queue, so the page must not even ask",
        )
        assertEquals(ProfileSectionPhaseV2.Idle, reduction.state.pending.phase)
    }

    @Test
    fun withdrawingARowKeepsItUntilTheServerConfirms() {
        val loaded = stateWithSlices().copy(
            pending = ProfilePendingListV2(
                items = testPendingPosts(),
                phase = ProfileSectionPhaseV2.Ready,
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            loaded,
            ProfileEventV2.WithdrawPendingPost("7001"),
        )

        assertEquals(2, reduction.state.pending.items.size, "no optimistic removal")
        assertEquals("7001", reduction.state.pending.withdrawingId)
        val effect = reduction.effects
            .filterIsInstance<ProfileEffectV2.WithdrawPendingPost>()
            .single()
        assertEquals("7001", effect.reviewableId)
    }

    @Test
    fun aConfirmedWithdrawRemovesExactlyThatRow() {
        val withdrawing = stateWithSlices().copy(
            pending = ProfilePendingListV2(
                items = testPendingPosts(),
                phase = ProfileSectionPhaseV2.Ready,
                withdrawingId = "7001",
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            withdrawing,
            ProfileEventV2.PendingPostWithdrawn("7001"),
        )

        assertEquals(listOf("7002"), reduction.state.pending.items.map { it.id })
        assertNull(reduction.state.pending.withdrawingId)
        assertEquals("已撤回待审内容", reduction.state.bannerMessage)
    }

    @Test
    fun aFailedWithdrawKeepsTheRowAndReportsWhy() {
        val withdrawing = stateWithSlices().copy(
            pending = ProfilePendingListV2(
                items = testPendingPosts(),
                phase = ProfileSectionPhaseV2.Ready,
                withdrawingId = "7001",
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            withdrawing,
            ProfileEventV2.PendingPostWithdrawFailed("7001", "该内容已被处理"),
        )

        assertEquals(2, reduction.state.pending.items.size)
        assertNull(reduction.state.pending.withdrawingId)
        assertEquals("该内容已被处理", reduction.state.pending.error)
    }

    @Test
    fun aSecondWithdrawTapWhileOneIsInFlightIsIgnored() {
        val withdrawing = stateWithSlices().copy(
            pending = ProfilePendingListV2(
                items = testPendingPosts(),
                phase = ProfileSectionPhaseV2.Ready,
                withdrawingId = "7001",
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            withdrawing,
            ProfileEventV2.WithdrawPendingPost("7002"),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals("7001", reduction.state.pending.withdrawingId)
    }

    @Test
    fun navigatingToAnotherProfileDropsTheOwnersQueue() {
        val withQueue = stateWithSlices().copy(
            pending = ProfilePendingListV2(
                items = testPendingPosts(),
                phase = ProfileSectionPhaseV2.Ready,
            ),
        )

        val reduction = ProfileReducerV2.reduce(
            withQueue,
            ProfileEventV2.ProfileLoaded(
                testProfileV2(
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
        val opened = stateWithSlices().copy(statsEditor = ProfileStatsEditorV2())

        val reduction = ProfileReducerV2.reduce(
            opened,
            ProfileEventV2.ToggleStat(ProfileStatKeyV2.LikesReceived),
        )

        val prefs = assertNotNull(reduction.state.statsEditor).prefs
        assertTrue(ProfileStatKeyV2.LikesReceived !in prefs.hero)
        assertEquals(
            ProfileStatKeyV2.of(ProfileStatGroupV2.Summary),
            prefs.summary,
            "a hero toggle must not touch the summary card",
        )
    }

    @Test
    fun savingAnUnchangedPreferenceJustClosesTheSheet() {
        val prefs = ProfileStatsPrefsV2.Default
        val opened = stateWithSlices().copy(
            statsPrefs = prefs,
            statsEditor = ProfileStatsEditorV2(prefs = prefs),
        )

        val reduction = ProfileReducerV2.reduce(opened, ProfileEventV2.SaveStats)

        assertTrue(reduction.effects.isEmpty(), "nothing changed, so nothing is written")
        assertNull(reduction.state.statsEditor)
    }

    @Test
    fun savingAChangedPreferenceWritesItAndKeepsTheSheetOpenUntilItLands() {
        val changed = ProfileStatsPrefsV2.Default.toggle(ProfileStatKeyV2.Bookmarks)
        val opened = stateWithSlices().copy(
            statsEditor = ProfileStatsEditorV2(prefs = changed),
        )

        val saving = ProfileReducerV2.reduce(opened, ProfileEventV2.SaveStats)
        val effect = saving.effects.filterIsInstance<ProfileEffectV2.SaveStatsPrefs>().single()
        assertEquals(changed, effect.prefs)
        assertEquals(true, assertNotNull(saving.state.statsEditor).saving)

        val saved = ProfileReducerV2.reduce(
            saving.state,
            ProfileEventV2.StatsSaved(changed),
        )
        assertEquals(changed, saved.state.statsPrefs)
        assertNull(saved.state.statsEditor)
    }

    @Test
    fun aFailedSaveKeepsTheSheetAndShowsTheReason() {
        val changed = ProfileStatsPrefsV2.Default.toggle(ProfileStatKeyV2.Topics)
        val saving = stateWithSlices().copy(
            statsEditor = ProfileStatsEditorV2(prefs = changed, saving = true),
        )

        val reduction = ProfileReducerV2.reduce(
            saving,
            ProfileEventV2.StatsSaveFailed("本机存储不可用"),
        )

        val editor = assertNotNull(reduction.state.statsEditor)
        assertEquals(false, editor.saving)
        assertEquals("本机存储不可用", editor.error)
        assertEquals(ProfileStatsPrefsV2.Default, reduction.state.statsPrefs)
    }

    @Test
    fun hiddenStatsAreDroppedFromTheCardWithoutInventingZeros() {
        val prefs = ProfileStatsPrefsV2.Default.toggle(ProfileStatKeyV2.Followers)

        val kept = filterStatsV2(
            listOf("主题" to "12", "关注者" to "90", "回复" to "34"),
            { it.first },
            prefs,
        )

        assertEquals(listOf("主题", "回复"), kept.map { it.first })
    }

    @Test
    fun storedNamesDecodeInDeclarationOrderAndUnknownNamesAreDropped() {
        val prefs = ProfileStatsPrefsV2.fromStored(
            hero = listOf("Following", "RemovedStat", "Topics"),
            summary = null,
        )

        assertEquals(
            listOf(ProfileStatKeyV2.Topics, ProfileStatKeyV2.Following),
            prefs.hero,
        )
        assertEquals(ProfileStatKeyV2.of(ProfileStatGroupV2.Summary), prefs.summary)
    }

    @Test
    fun anEmptyStoredGroupStaysEmptyInsteadOfFallingBackToDefaults() {
        val prefs = ProfileStatsPrefsV2.fromStored(hero = emptyList(), summary = null)

        assertTrue(prefs.hero.isEmpty(), "hiding every hero stat is a real choice")
    }
}
