package ai.saniou.thread.v2.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProfileReducerV2Test {

    @Test
    fun loadSuccessPopulatesHeaderAndRequestsSummary() {
        val reduction = ProfileReducerV2.reduce(
            ProfileStateV2(sourceId = "discourse", userId = "alice"),
            ProfileEventV2.ProfileLoaded(testProfileV2()),
        )

        assertEquals(ProfilePhaseV2.Ready, reduction.state.phase)
        assertEquals("Alice", reduction.state.displayName)
        assertEquals(12, reduction.state.profile?.topicCount)
        assertEquals(90, reduction.state.profile?.followerCount)
        assertFalse(reduction.state.isFollowing)
        assertTrue(reduction.state.canFollow)
        assertEquals(
            listOf(ProfileEffectV2.LoadSummary("discourse", "alice")),
            reduction.effects,
        )
    }

    @Test
    fun loadFailureSurfacesErrorAndRetryReloads() {
        val failed = ProfileReducerV2.reduce(
            ProfileStateV2(sourceId = "discourse", userId = "alice"),
            ProfileEventV2.ProfileLoadFailed("网络不可用"),
        )

        assertEquals(ProfilePhaseV2.Error, failed.state.phase)
        assertEquals("网络不可用", failed.state.errorMessage)
        assertTrue(failed.state.profile == null)

        val retry = ProfileReducerV2.reduce(failed.state, ProfileEventV2.Retry)

        assertEquals(ProfilePhaseV2.Loading, retry.state.phase)
        assertEquals(
            listOf(ProfileEffectV2.LoadProfile("discourse", "alice")),
            retry.effects,
        )
    }

    @Test
    fun refreshFailureKeepsTheLoadedProfileAndShowsABanner() {
        val initial = testLoadedProfileState()
        val refreshing = ProfileReducerV2.reduce(initial, ProfileEventV2.Refresh)
        assertEquals(ProfilePhaseV2.Refreshing, refreshing.state.phase)

        val failed = ProfileReducerV2.reduce(
            refreshing.state,
            ProfileEventV2.ProfileLoadFailed("刷新失败"),
        )

        assertEquals(ProfilePhaseV2.Ready, failed.state.phase)
        assertEquals("Alice", failed.state.displayName)
        assertEquals("刷新失败", failed.state.bannerMessage)
    }

    @Test
    fun blankProfileIsAnHonestEmptyState() {
        val blank = testProfileV2(displayName = "").copy(
            username = "",
            avatarUrl = null,
            bio = null,
            title = null,
        )

        val reduction = ProfileReducerV2.reduce(
            ProfileStateV2(sourceId = "discourse", userId = "alice"),
            ProfileEventV2.ProfileLoaded(blank),
        )

        assertEquals(ProfilePhaseV2.Empty, reduction.state.phase)
        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.showsTabs)
    }

    @Test
    fun unsupportedSourceRendersUnsupportedPhase() {
        val reduction = ProfileReducerV2.reduce(
            ProfileStateV2(sourceId = "nmb", userId = "anon"),
            ProfileEventV2.ProfileUnsupported,
        )

        assertEquals(ProfilePhaseV2.Unsupported, reduction.state.phase)
        assertTrue(reduction.effects.isEmpty())

        val retry = ProfileReducerV2.reduce(reduction.state, ProfileEventV2.Retry)
        assertEquals(ProfilePhaseV2.Loading, retry.state.phase)
        assertEquals(
            listOf(ProfileEffectV2.LoadProfile("nmb", "anon")),
            retry.effects,
        )
    }

    @Test
    fun tabSwitchLoadsOneBoundedSectionPerTab() {
        val base = testLoadedProfileState(summary = null).copy(
            topics = ProfileTopicListV2(),
            replies = ProfileActionListV2(),
            activity = ProfileActionListV2(),
        )

        val topics = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.SelectTab(ProfileTabV2.Topics),
        )
        assertEquals(ProfileTabV2.Topics, topics.state.activeTab)
        assertEquals(
            listOf(ProfileEffectV2.LoadTopics("discourse", "alice", page = 0, append = false)),
            topics.effects,
        )

        val replies = ProfileReducerV2.reduce(
            topics.state,
            ProfileEventV2.SelectTab(ProfileTabV2.Replies),
        )
        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Replies,
                    filter = "5",
                    offset = 0,
                    append = false,
                ),
            ),
            replies.effects,
        )

        val activity = ProfileReducerV2.reduce(
            replies.state,
            ProfileEventV2.SelectTab(ProfileTabV2.Activity),
        )
        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Activity,
                    filter = null,
                    offset = 0,
                    append = false,
                ),
            ),
            activity.effects,
        )
    }

    @Test
    fun switchingBackToAnAlreadyLoadedTabDoesNotReload() {
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics)

        val reduction = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.SelectTab(ProfileTabV2.Summary),
        )

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun followIsOptimisticAndRollsBackOnFailure() {
        val initial = testLoadedProfileState(following = false)

        val pending = ProfileReducerV2.reduce(initial, ProfileEventV2.ToggleFollow)

        assertTrue(pending.state.isFollowing)
        assertTrue(pending.state.followPending)
        assertEquals(91, pending.state.profile?.followerCount)
        assertNotNull(pending.state.followRollback)
        assertEquals(
            listOf(ProfileEffectV2.Follow("discourse", "alice")),
            pending.effects,
        )

        val failed = ProfileReducerV2.reduce(
            pending.state,
            ProfileEventV2.FollowFailed("关注接口失败"),
        )

        assertFalse(failed.state.isFollowing)
        assertFalse(failed.state.followPending)
        assertEquals(90, failed.state.profile?.followerCount)
        assertEquals("关注接口失败", failed.state.bannerMessage)
        assertTrue(failed.effects.isEmpty())
    }

    @Test
    fun unfollowIsOptimisticAndRollsBackOnFailure() {
        val profile = testProfileV2(isFollowing = true, followerCount = 90)
        val initial = testLoadedProfileState(profile = profile, following = true)

        val pending = ProfileReducerV2.reduce(initial, ProfileEventV2.ToggleFollow)

        assertFalse(pending.state.isFollowing)
        assertEquals(89, pending.state.profile?.followerCount)
        assertEquals(
            listOf(ProfileEffectV2.Unfollow("discourse", "alice")),
            pending.effects,
        )

        val failed = ProfileReducerV2.reduce(
            pending.state,
            ProfileEventV2.FollowFailed("取消关注失败"),
        )

        assertTrue(failed.state.isFollowing)
        assertEquals(90, failed.state.profile?.followerCount)
        assertEquals("取消关注失败", failed.state.bannerMessage)
    }

    @Test
    fun followSuccessKeepsOptimisticStateAndUsesConnectorMessage() {
        val initial = testLoadedProfileState(following = false)
        val pending = ProfileReducerV2.reduce(initial, ProfileEventV2.ToggleFollow)

        val succeeded = ProfileReducerV2.reduce(
            pending.state,
            ProfileEventV2.FollowSucceeded("关注成功"),
        )

        assertTrue(succeeded.state.isFollowing)
        assertFalse(succeeded.state.followPending)
        assertEquals("关注成功", succeeded.state.bannerMessage)
        assertTrue(succeeded.state.followRollback == null)
    }

    @Test
    fun blockIsLocalOnlyAndCannotBeRepeated() {
        val initial = testLoadedProfileState()

        val pending = ProfileReducerV2.reduce(initial, ProfileEventV2.BlockClicked)
        assertEquals(
            listOf(ProfileEffectV2.Block("discourse", "alice")),
            pending.effects,
        )

        val blocked = ProfileReducerV2.reduce(pending.state, ProfileEventV2.BlockSucceeded)

        assertTrue(blocked.state.isBlocked)
        assertFalse(blocked.state.blockPending)
        assertTrue(blocked.state.bannerMessage.orEmpty().contains("本地"))
        assertFalse(blocked.state.bannerMessage.orEmpty().contains("服务器"))

        val again = ProfileReducerV2.reduce(blocked.state, ProfileEventV2.BlockClicked)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun copyIdCopiesTheRouteIdentifier() {
        val reduction = ProfileReducerV2.reduce(
            testLoadedProfileState(),
            ProfileEventV2.CopyId,
        )

        assertEquals(
            listOf(ProfileEffectV2.CopyId("alice")),
            reduction.effects,
        )
        assertEquals("已复制用户 ID", reduction.state.bannerMessage)
    }

    @Test
    fun currentUserCannotFollowBlockOrReport() {
        val profile = testProfileV2(
            canFollow = false,
            isCurrentUser = true,
        ).copy(canReport = true)
        val state = testLoadedProfileState(profile = profile)

        assertTrue(ProfileReducerV2.reduce(state, ProfileEventV2.ToggleFollow).effects.isEmpty())
        assertTrue(ProfileReducerV2.reduce(state, ProfileEventV2.BlockClicked).effects.isEmpty())
        assertTrue(ProfileReducerV2.reduce(state, ProfileEventV2.ReportUser).effects.isEmpty())
    }

    @Test
    fun reportOnlyRunsWhenTheProfileDeclaresIt() {
        val withoutReport = testLoadedProfileState()
        assertTrue(
            ProfileReducerV2.reduce(withoutReport, ProfileEventV2.ReportUser).effects.isEmpty(),
        )

        val withReport = testLoadedProfileState(
            profile = testProfileV2().copy(canReport = true),
        )
        val reduction = ProfileReducerV2.reduce(withReport, ProfileEventV2.ReportUser)

        assertEquals(
            listOf(ProfileEffectV2.Report("discourse", "alice")),
            reduction.effects,
        )
    }

    @Test
    fun relationOnlyProfileNeverRequestsUnavailableSections() {
        val state = ProfileStateV2(sourceId = "tieba", userId = "778899")

        val loaded = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.ProfileLoaded(testRelationProfileV2()),
        )

        assertEquals(ProfilePhaseV2.Ready, loaded.state.phase)
        assertTrue(loaded.state.isRelationOnly)
        assertFalse(loaded.state.showsTabs)
        assertTrue(loaded.effects.isEmpty())

        val topics = ProfileReducerV2.reduce(
            loaded.state,
            ProfileEventV2.SelectTab(ProfileTabV2.Topics),
        )
        assertTrue(topics.effects.isEmpty())
        assertEquals(ProfileSectionPhaseV2.Idle, topics.state.topics.phase)
        assertEquals(ProfileSectionPhaseV2.Idle, topics.state.summaryPhase)
    }

    @Test
    fun keepLoadedRowsWhenTheNextPageFails() {
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics).copy(
            topics = ProfileTopicListV2(
                items = testProfileTopics(),
                phase = ProfileSectionPhaseV2.Ready,
                nextPage = 1,
            ),
        )

        val failed = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.TopicsFailed(page = 1, append = true, message = "下一页失败"),
        )

        assertEquals(2, failed.state.topics.items.size)
        assertEquals(ProfileSectionPhaseV2.Ready, failed.state.topics.phase)
        assertEquals("下一页失败", failed.state.topics.error)

        val retry = ProfileReducerV2.reduce(failed.state, ProfileEventV2.LoadMore)
        assertEquals(
            listOf(ProfileEffectV2.LoadTopics("discourse", "alice", page = 1, append = true)),
            retry.effects,
        )
    }

    @Test
    fun loadingMoreAppendsWithoutDuplicates() {
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics).copy(
            topics = ProfileTopicListV2(
                items = testProfileTopics().take(1),
                phase = ProfileSectionPhaseV2.LoadingMore,
                nextPage = 1,
            ),
        )

        val loaded = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.TopicsLoaded(
                page = 1,
                append = true,
                data = ProfileTopicPageV2(
                    items = testProfileTopics(),
                    nextPage = 2,
                ),
            ),
        )

        assertEquals(2, loaded.state.topics.items.size)
        assertEquals(2, loaded.state.topics.nextPage)
        assertEquals(ProfileSectionPhaseV2.Ready, loaded.state.topics.phase)
    }

    @Test
    fun openTopicEmitsTheHostRouteEffect() {
        val reduction = ProfileReducerV2.reduce(
            testLoadedProfileState(),
            ProfileEventV2.OpenTopic("t1"),
        )

        assertEquals(
            listOf(ProfileEffectV2.OpenThread("discourse", "t1")),
            reduction.effects,
        )
    }
}
