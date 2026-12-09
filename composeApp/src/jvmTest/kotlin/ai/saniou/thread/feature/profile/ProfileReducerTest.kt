package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileReducerTest {

    @Test
    fun loadSuccessPopulatesHeaderAndRequestsSummary() {
        val reduction = ProfileReducer.reduce(
            ProfileState(sourceId = "discourse", userId = "alice"),
            ProfileEvent.ProfileLoaded(testProfile()),
        )

        assertEquals(ProfilePhase.Ready, reduction.state.phase)
        assertEquals("Alice", reduction.state.displayName)
        assertEquals(12, reduction.state.profile?.topicCount)
        assertEquals(90, reduction.state.profile?.followerCount)
        assertFalse(reduction.state.isFollowing)
        assertTrue(reduction.state.canFollow)
        assertEquals(
            listOf(ProfileEffect.LoadSummary("discourse", "alice")),
            reduction.effects,
        )
    }

    @Test
    fun loadFailureSurfacesErrorAndRetryReloads() {
        val failed = ProfileReducer.reduce(
            ProfileState(sourceId = "discourse", userId = "alice"),
            ProfileEvent.ProfileLoadFailed("网络不可用"),
        )

        assertEquals(ProfilePhase.Error, failed.state.phase)
        assertEquals("网络不可用", failed.state.errorMessage)
        assertTrue(failed.state.profile == null)

        val retry = ProfileReducer.reduce(failed.state, ProfileEvent.Retry)

        assertEquals(ProfilePhase.Loading, retry.state.phase)
        assertEquals(
            listOf(ProfileEffect.LoadProfile("discourse", "alice")),
            retry.effects,
        )
    }

    @Test
    fun refreshFailureKeepsTheLoadedProfileAndShowsABanner() {
        val initial = testLoadedProfileState()
        val refreshing = ProfileReducer.reduce(initial, ProfileEvent.Refresh)
        assertEquals(ProfilePhase.Refreshing, refreshing.state.phase)

        val failed = ProfileReducer.reduce(
            refreshing.state,
            ProfileEvent.ProfileLoadFailed("刷新失败"),
        )

        assertEquals(ProfilePhase.Ready, failed.state.phase)
        assertEquals("Alice", failed.state.displayName)
        assertEquals("刷新失败", failed.state.bannerMessage)
    }

    @Test
    fun blankProfileIsAnHonestEmptyState() {
        val blank = testProfile(displayName = "").copy(
            username = "",
            avatarUrl = null,
            bio = null,
            title = null,
        )

        val reduction = ProfileReducer.reduce(
            ProfileState(sourceId = "discourse", userId = "alice"),
            ProfileEvent.ProfileLoaded(blank),
        )

        assertEquals(ProfilePhase.Empty, reduction.state.phase)
        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.showsTabs)
    }

    @Test
    fun unsupportedSourceRendersUnsupportedPhase() {
        val reduction = ProfileReducer.reduce(
            ProfileState(sourceId = "nmb", userId = "anon"),
            ProfileEvent.ProfileUnsupported,
        )

        assertEquals(ProfilePhase.Unsupported, reduction.state.phase)
        assertTrue(reduction.effects.isEmpty())

        val retry = ProfileReducer.reduce(reduction.state, ProfileEvent.Retry)
        assertEquals(ProfilePhase.Loading, retry.state.phase)
        assertEquals(
            listOf(ProfileEffect.LoadProfile("nmb", "anon")),
            retry.effects,
        )
    }

    @Test
    fun tabSwitchLoadsOneBoundedSectionPerTab() {
        val base = testLoadedProfileState(summary = null).copy(
            topics = ProfileTopicList(),
            replies = ProfileActionList(),
            activity = ProfileActionList(),
        )

        val topics = ProfileReducer.reduce(
            base,
            ProfileEvent.SelectTab(ProfileTab.Topics),
        )
        assertEquals(ProfileTab.Topics, topics.state.activeTab)
        assertEquals(
            listOf(
                ProfileEffect.LoadTopics(
                    sourceId = "discourse",
                    userId = "alice",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            topics.effects,
        )

        val replies = ProfileReducer.reduce(
            topics.state,
            ProfileEvent.SelectTab(ProfileTab.Replies),
        )
        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Replies,
                    filter = "5",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            replies.effects,
        )

        val activity = ProfileReducer.reduce(
            replies.state,
            ProfileEvent.SelectTab(ProfileTab.Activity),
        )
        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Activity,
                    filter = null,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            activity.effects,
        )
    }

    @Test
    fun switchingBackToAnAlreadyLoadedTabDoesNotReload() {
        val state = testLoadedProfileState(activeTab = ProfileTab.Topics)

        val reduction = ProfileReducer.reduce(
            state,
            ProfileEvent.SelectTab(ProfileTab.Summary),
        )

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun followIsOptimisticAndRollsBackOnFailure() {
        val initial = testLoadedProfileState(following = false)

        val pending = ProfileReducer.reduce(initial, ProfileEvent.ToggleFollow)

        assertTrue(pending.state.isFollowing)
        assertTrue(pending.state.followPending)
        assertEquals(91, pending.state.profile?.followerCount)
        assertNotNull(pending.state.followRollback)
        assertEquals(
            listOf(ProfileEffect.Follow("discourse", "alice")),
            pending.effects,
        )

        val failed = ProfileReducer.reduce(
            pending.state,
            ProfileEvent.FollowFailed("关注接口失败"),
        )

        assertFalse(failed.state.isFollowing)
        assertFalse(failed.state.followPending)
        assertEquals(90, failed.state.profile?.followerCount)
        assertEquals("关注接口失败", failed.state.bannerMessage)
        assertTrue(failed.effects.isEmpty())
    }

    @Test
    fun unfollowIsOptimisticAndRollsBackOnFailure() {
        val profile = testProfile(isFollowing = true, followerCount = 90)
        val initial = testLoadedProfileState(profile = profile, following = true)

        val pending = ProfileReducer.reduce(initial, ProfileEvent.ToggleFollow)

        assertFalse(pending.state.isFollowing)
        assertEquals(89, pending.state.profile?.followerCount)
        assertEquals(
            listOf(ProfileEffect.Unfollow("discourse", "alice")),
            pending.effects,
        )

        val failed = ProfileReducer.reduce(
            pending.state,
            ProfileEvent.FollowFailed("取消关注失败"),
        )

        assertTrue(failed.state.isFollowing)
        assertEquals(90, failed.state.profile?.followerCount)
        assertEquals("取消关注失败", failed.state.bannerMessage)
    }

    @Test
    fun followSuccessKeepsOptimisticStateAndUsesConnectorMessage() {
        val initial = testLoadedProfileState(following = false)
        val pending = ProfileReducer.reduce(initial, ProfileEvent.ToggleFollow)

        val succeeded = ProfileReducer.reduce(
            pending.state,
            ProfileEvent.FollowSucceeded("关注成功"),
        )

        assertTrue(succeeded.state.isFollowing)
        assertFalse(succeeded.state.followPending)
        assertEquals("关注成功", succeeded.state.bannerMessage)
        assertTrue(succeeded.state.followRollback == null)
    }

    @Test
    fun blockIsLocalOnlyAndCannotBeRepeated() {
        val initial = testLoadedProfileState()

        val pending = ProfileReducer.reduce(initial, ProfileEvent.BlockClicked)
        assertEquals(
            listOf(ProfileEffect.Block("discourse", "alice")),
            pending.effects,
        )

        val blocked = ProfileReducer.reduce(pending.state, ProfileEvent.BlockSucceeded)

        assertTrue(blocked.state.isBlocked)
        assertFalse(blocked.state.blockPending)
        assertTrue(blocked.state.bannerMessage.orEmpty().contains("本地"))
        assertFalse(blocked.state.bannerMessage.orEmpty().contains("服务器"))

        val again = ProfileReducer.reduce(blocked.state, ProfileEvent.BlockClicked)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun copyIdCopiesTheRouteIdentifier() {
        val reduction = ProfileReducer.reduce(
            testLoadedProfileState(),
            ProfileEvent.CopyId,
        )

        assertEquals(
            listOf(ProfileEffect.CopyId("alice")),
            reduction.effects,
        )
        assertEquals("已复制用户 ID", reduction.state.bannerMessage)
    }

    @Test
    fun currentUserCannotFollowBlockOrReport() {
        val profile = testProfile(
            canFollow = false,
            isCurrentUser = true,
        ).copy(canReport = true)
        val state = testLoadedProfileState(profile = profile)

        assertTrue(ProfileReducer.reduce(state, ProfileEvent.ToggleFollow).effects.isEmpty())
        assertTrue(ProfileReducer.reduce(state, ProfileEvent.BlockClicked).effects.isEmpty())
        assertTrue(ProfileReducer.reduce(state, ProfileEvent.ReportUser).effects.isEmpty())
    }

    @Test
    fun reportOnlyRunsWhenTheProfileDeclaresIt() {
        val withoutReport = testLoadedProfileState()
        assertTrue(
            ProfileReducer.reduce(withoutReport, ProfileEvent.ReportUser).effects.isEmpty(),
        )

        val withReport = testLoadedProfileState(
            profile = testProfile().copy(canReport = true),
        )
        val reduction = ProfileReducer.reduce(withReport, ProfileEvent.ReportUser)

        assertEquals(
            listOf(ProfileEffect.Report("discourse", "alice")),
            reduction.effects,
        )
    }

    @Test
    fun relationOnlyProfileNeverRequestsUnavailableSections() {
        val state = ProfileState(sourceId = "tieba", userId = "778899")

        val loaded = ProfileReducer.reduce(
            state,
            ProfileEvent.ProfileLoaded(testRelationProfile()),
        )

        assertEquals(ProfilePhase.Ready, loaded.state.phase)
        assertTrue(loaded.state.isRelationOnly)
        assertFalse(loaded.state.showsTabs)
        assertTrue(loaded.effects.isEmpty())

        val topics = ProfileReducer.reduce(
            loaded.state,
            ProfileEvent.SelectTab(ProfileTab.Topics),
        )
        assertTrue(topics.effects.isEmpty())
        assertEquals(ProfileSectionPhase.Idle, topics.state.topics.phase)
        assertEquals(ProfileSectionPhase.Idle, topics.state.summaryPhase)
    }

    @Test
    fun anAppendFailureKeepsTheTokenSoRetryRequestsTheSamePage() {
        val anchorToken = PageToken("topics-page-1")
        val state = testLoadedProfileState(activeTab = ProfileTab.Topics).copy(
            topics = ProfileTopicList(
                items = testProfileTopics(),
                phase = ProfileSectionPhase.Ready,
                nextToken = anchorToken,
            ),
        )

        val failed = ProfileReducer.reduce(
            state,
            ProfileEvent.TopicsFailed(append = true, message = "下一页失败"),
        )

        assertEquals(2, failed.state.topics.items.size)
        assertEquals(ProfileSectionPhase.Ready, failed.state.topics.phase)
        assertEquals("下一页失败", failed.state.topics.error)
        assertEquals(anchorToken, failed.state.topics.nextToken)

        val retry = ProfileReducer.reduce(failed.state, ProfileEvent.LoadMore)
        assertEquals(
            listOf(
                ProfileEffect.LoadTopics(
                    sourceId = "discourse",
                    userId = "alice",
                    anchor = PageAnchor.After(anchorToken),
                    append = true,
                ),
            ),
            retry.effects,
        )
    }

    @Test
    fun loadingMoreAppendsAtTheTokenAndHasMoreIsDerivedFromIt() {
        val anchorToken = PageToken("topics-page-1")
        val nextToken = PageToken("topics-page-2")
        val state = testLoadedProfileState(activeTab = ProfileTab.Topics).copy(
            topics = ProfileTopicList(
                items = testProfileTopics().take(1),
                phase = ProfileSectionPhase.LoadingMore,
                nextToken = anchorToken,
            ),
        )

        val loaded = ProfileReducer.reduce(
            state,
            ProfileEvent.TopicsLoaded(
                append = true,
                data = ProfileTopicPage(
                    items = testProfileTopics(),
                    nextToken = nextToken,
                ),
            ),
        )

        assertEquals(2, loaded.state.topics.items.size)
        assertEquals(nextToken, loaded.state.topics.nextToken)
        assertTrue(loaded.state.topics.hasMore)
        assertEquals(ProfileSectionPhase.Ready, loaded.state.topics.phase)
    }

    @Test
    fun hasMoreIsOnlyTheTokenAndAFullPageWithoutOneEndsTheSection() {
        val state = testLoadedProfileState(activeTab = ProfileTab.Topics)

        val loaded = ProfileReducer.reduce(
            state,
            ProfileEvent.TopicsLoaded(
                append = false,
                // 一整页但没有令牌：满页不是“还有”的证据。
                data = ProfileTopicPage(items = testProfileTopics()),
            ),
        )

        assertNull(loaded.state.topics.nextToken)
        assertFalse(loaded.state.topics.hasMore)
        assertEquals(
            ProfileSectionPhase.Ready,
            ProfileReducer.reduce(loaded.state, ProfileEvent.LoadMore).state.topics.phase,
        )
        assertTrue(ProfileReducer.reduce(loaded.state, ProfileEvent.LoadMore).effects.isEmpty())
    }

    @Test
    fun aStaleAppendTokenRestartsOnceFromStart() {
        val state = testLoadedProfileState(activeTab = ProfileTab.Topics).copy(
            topics = ProfileTopicList(
                items = testProfileTopics(),
                phase = ProfileSectionPhase.LoadingMore,
                nextToken = PageToken("topics-page-1"),
            ),
        )

        val restarted = ProfileReducer.reduce(
            state,
            ProfileEvent.TopicsFailed(
                append = true,
                message = "令牌过期",
                staleToken = true,
            ),
        )

        assertTrue(restarted.state.topics.items.isEmpty())
        assertNull(restarted.state.topics.nextToken)
        assertEquals(ProfileSectionPhase.Loading, restarted.state.topics.phase)
        assertEquals(
            listOf(
                ProfileEffect.LoadTopics(
                    sourceId = "discourse",
                    userId = "alice",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            restarted.effects,
        )

        // 重启是非 append 读取：再一次过期就是普通失败，不会循环。
        val secondFailure = ProfileReducer.reduce(
            restarted.state,
            ProfileEvent.TopicsFailed(append = false, message = "还是失败"),
        )
        assertEquals(ProfileSectionPhase.Error, secondFailure.state.topics.phase)
        assertTrue(secondFailure.effects.isEmpty())
    }

    @Test
    fun openTopicEmitsTheHostRouteEffect() {
        val reduction = ProfileReducer.reduce(
            testLoadedProfileState(),
            ProfileEvent.OpenTopic("t1"),
        )

        assertEquals(
            listOf(ProfileEffect.OpenThread("discourse", "t1")),
            reduction.effects,
        )
    }

    // ---- Self-profile editing ---------------------------------------------------

    @Test
    fun editSheetOnlyOpensForTheCurrentUserWithAWriter() {
        val self = testLoadedProfileState(
            profile = testProfile(isCurrentUser = true, canEditProfile = true),
        )
        val opened = ProfileReducer.reduce(self, ProfileEvent.OpenEditProfile)

        val openedDraft = opened.state.edit
        assertNotNull(openedDraft)
        assertEquals("Alice", openedDraft.nickname)
        assertEquals(self.profile?.bio, openedDraft.intro)
        assertTrue(opened.effects.isEmpty())

        val otherUser = testLoadedProfileState(
            profile = testProfile(isCurrentUser = false, canEditProfile = false),
        )
        assertTrue(
            ProfileReducer.reduce(otherUser, ProfileEvent.OpenEditProfile).state.edit == null,
        )

        val noWriter = testLoadedProfileState(
            profile = testProfile(isCurrentUser = true, canEditProfile = false),
        )
        assertTrue(
            ProfileReducer.reduce(noWriter, ProfileEvent.OpenEditProfile).state.edit == null,
        )
    }

    @Test
    fun closingTheEditSheetDropsTheDraft() {
        val opened = ProfileReducer.reduce(
            testLoadedProfileState(
                profile = testProfile(isCurrentUser = true, canEditProfile = true),
            ),
            ProfileEvent.OpenEditProfile,
        ).state

        val changed = ProfileReducer.reduce(
            opened,
            ProfileEvent.EditNicknameChanged("Alice 2"),
        )
        assertEquals("Alice 2", changed.state.edit?.nickname)

        val closed = ProfileReducer.reduce(changed.state, ProfileEvent.CloseEditProfile)
        assertEquals(null, closed.state.edit)
        assertEquals("Alice", closed.state.displayName)
    }

    @Test
    fun submitValidatesNicknameIntroAndBirthdayBeforeAnyWrite() {
        val base = editableState()
        val blank = ProfileReducer.reduce(
            ProfileReducer.reduce(
                base,
                ProfileEvent.EditNicknameChanged("   "),
            ).state,
            ProfileEvent.SubmitProfileEdit,
        )
        assertTrue(blank.effects.isEmpty())
        val blankDraft = blank.state.edit
        assertNotNull(blankDraft)
        assertTrue(blankDraft.showValidation)
        assertFalse(blankDraft.saving)

        val longNickname = ProfileReducer.reduce(
            ProfileReducer.reduce(
                base,
                ProfileEvent.EditNicknameChanged("n".repeat(31)),
            ).state,
            ProfileEvent.SubmitProfileEdit,
        )
        assertTrue(longNickname.effects.isEmpty())
        assertNotNull(
            validateProfileEdit("n".repeat(31), "", "").nickname,
        )

        val longIntro = ProfileReducer.reduce(
            ProfileReducer.reduce(
                base,
                ProfileEvent.EditIntroChanged("i".repeat(501)),
            ).state,
            ProfileEvent.SubmitProfileEdit,
        )
        assertTrue(longIntro.effects.isEmpty())

        val badBirthday = ProfileReducer.reduce(
            ProfileReducer.reduce(
                base,
                ProfileEvent.EditBirthdayChanged("1990-02-31"),
            ).state,
            ProfileEvent.SubmitProfileEdit,
        )
        assertTrue(badBirthday.effects.isEmpty())
        assertTrue(badBirthday.state.edit?.showValidation == true)
    }

    @Test
    fun submitTrimsFieldsAndConvertsBirthdayToEpochSeconds() {
        val state = ProfileReducer.reduce(
            ProfileReducer.reduce(
                ProfileReducer.reduce(
                    editableState(),
                    ProfileEvent.EditNicknameChanged("  Alice  "),
                ).state,
                ProfileEvent.EditIntroChanged("  简介  "),
            ).state,
            ProfileEvent.EditSexChanged(1),
        ).state
        val withBirthday = ProfileReducer.reduce(
            state,
            ProfileEvent.EditBirthdayChanged("1990-05-06"),
        ).state

        val reduction = ProfileReducer.reduce(withBirthday, ProfileEvent.SubmitProfileEdit)

        val effect = reduction.effects.single() as ProfileEffect.SaveProfile
        assertEquals("Alice", effect.nickname)
        assertEquals("简介", effect.intro)
        assertEquals(1, effect.sex)
        assertEquals(parseBirthdayEpochSeconds("1990-05-06"), effect.birthdayTimeSec)
        assertTrue(effect.birthdayTimeSec!! > 0)
        assertTrue(reduction.state.edit?.saving == true)
    }

    @Test
    fun blankBirthdayIsSentAsUnset() {
        val reduction = ProfileReducer.reduce(editableState(), ProfileEvent.SubmitProfileEdit)

        val effect = reduction.effects.single() as ProfileEffect.SaveProfile
        assertEquals(null, effect.birthdayTimeSec)
    }

    @Test
    fun saveSuccessUpdatesTheHeaderAndClosesTheSheet() {
        val pending = ProfileReducer.reduce(
            ProfileReducer.reduce(
                ProfileReducer.reduce(
                    editableState(),
                    ProfileEvent.EditNicknameChanged("Alice New"),
                ).state,
                ProfileEvent.EditIntroChanged("新的简介"),
            ).state,
            ProfileEvent.SubmitProfileEdit,
        ).state

        val succeeded = ProfileReducer.reduce(
            pending,
            ProfileEvent.ProfileEditSucceeded(null),
        )

        assertEquals(null, succeeded.state.edit)
        assertEquals("Alice New", succeeded.state.profile?.displayName)
        assertEquals("新的简介", succeeded.state.profile?.bio)
        assertEquals("资料已更新", succeeded.state.bannerMessage)
    }

    @Test
    fun saveInFlightCannotBeClosedAndLoseItsDraft() {
        val pending = ProfileReducer.reduce(editableState(), ProfileEvent.SubmitProfileEdit)
        assertTrue(pending.state.edit?.saving == true)

        val closed = ProfileReducer.reduce(pending.state, ProfileEvent.CloseEditProfile)

        val closedDraft = closed.state.edit
        assertNotNull(closedDraft)
        assertEquals("Alice", closedDraft.nickname)
    }

    @Test
    fun saveFailureKeepsTheFieldsAndShowsTheRealError() {
        val pending = ProfileReducer.reduce(
            ProfileReducer.reduce(
                editableState(),
                ProfileEvent.EditNicknameChanged("Alice New"),
            ).state,
            ProfileEvent.SubmitProfileEdit,
        ).state

        val failed = ProfileReducer.reduce(
            pending,
            ProfileEvent.ProfileEditFailed("网络不可用"),
        )

        val failedDraft = failed.state.edit
        assertNotNull(failedDraft)
        assertEquals("Alice New", failedDraft.nickname)
        assertEquals("网络不可用", failedDraft.error)
        assertFalse(failedDraft.saving)
        assertEquals("Alice", failed.state.profile?.displayName)
    }

    @Test
    fun avatarUploadReplacesTheUrlOnSuccess() {
        val pending = ProfileReducer.reduce(editableState(), ProfileEvent.UploadAvatar)

        assertEquals(
            listOf(ProfileEffect.UploadAvatar("discourse", "alice")),
            pending.effects,
        )
        assertTrue(pending.state.avatarUploading)

        val succeeded = ProfileReducer.reduce(
            pending.state,
            ProfileEvent.AvatarUploadSucceeded("https://cdn.example.com/new.png"),
        )

        assertFalse(succeeded.state.avatarUploading)
        assertEquals("https://cdn.example.com/new.png", succeeded.state.profile?.avatarUrl)
        assertEquals("头像已更新", succeeded.state.bannerMessage)
        assertEquals(null, succeeded.state.avatarError)
    }

    @Test
    fun cancelledAvatarPickerIsSilent() {
        val pending = ProfileReducer.reduce(editableState(), ProfileEvent.UploadAvatar)
        val before = pending.state.profile?.avatarUrl

        val cancelled = ProfileReducer.reduce(
            pending.state,
            ProfileEvent.AvatarUploadSucceeded(null),
        )

        assertFalse(cancelled.state.avatarUploading)
        assertEquals(before, cancelled.state.profile?.avatarUrl)
        assertEquals(null, cancelled.state.bannerMessage)
        assertEquals(null, cancelled.state.avatarError)
    }

    @Test
    fun avatarFailureShowsABannerAndKeepsTheOldImage() {
        val pending = ProfileReducer.reduce(editableState(), ProfileEvent.UploadAvatar)
        val before = pending.state.profile?.avatarUrl

        val failed = ProfileReducer.reduce(
            pending.state,
            ProfileEvent.AvatarUploadFailed("图片过大"),
        )

        assertFalse(failed.state.avatarUploading)
        assertEquals(before, failed.state.profile?.avatarUrl)
        assertEquals("图片过大", failed.state.avatarError)
        assertEquals("图片过大", failed.state.bannerMessage)
    }

    @Test
    fun editingGateBlocksWritesForOtherUsersAndSourcesWithoutAWriter() {
        val otherUser = testLoadedProfileState(
            profile = testProfile(isCurrentUser = false, canEditProfile = false),
        )
        assertTrue(ProfileReducer.reduce(otherUser, ProfileEvent.UploadAvatar).effects.isEmpty())
        assertTrue(
            ProfileReducer.reduce(otherUser, ProfileEvent.SubmitProfileEdit).effects.isEmpty(),
        )

        val noWriter = testLoadedProfileState(
            profile = testProfile(isCurrentUser = true, canEditProfile = false),
        )
        assertTrue(ProfileReducer.reduce(noWriter, ProfileEvent.UploadAvatar).effects.isEmpty())
    }

    @Test
    fun badgesLoadForSourcesThatAdvertiseThemAndStayHiddenOtherwise() {
        val withBadges = ProfileReducer.reduce(
            ProfileState(sourceId = "discourse", userId = "alice"),
            ProfileEvent.ProfileLoaded(testProfile(supportsBadges = true)),
        )
        assertEquals(
            listOf(
                ProfileEffect.LoadSummary("discourse", "alice"),
                ProfileEffect.LoadBadges("discourse", "alice"),
            ),
            withBadges.effects,
        )
        assertEquals(ProfileSectionPhase.Loading, withBadges.state.badges.phase)
        assertTrue(withBadges.state.showsBadges)

        val withoutBadges = ProfileReducer.reduce(
            ProfileState(sourceId = "discourse", userId = "alice"),
            ProfileEvent.ProfileLoaded(testProfile(supportsBadges = false)),
        )
        assertEquals(
            listOf(ProfileEffect.LoadSummary("discourse", "alice")),
            withoutBadges.effects,
        )
        assertFalse(withoutBadges.state.showsBadges)
    }

    @Test
    fun badgeFailureIsLocalAndRetryReloadsOnlyBadges() {
        val base = testLoadedProfileState(profile = testProfile(supportsBadges = true))

        val failed = ProfileReducer.reduce(base, ProfileEvent.BadgesFailed("徽章接口超时"))
        assertEquals(ProfileSectionPhase.Error, failed.state.badges.phase)
        assertEquals("徽章接口超时", failed.state.badges.error)
        assertEquals(ProfilePhase.Ready, failed.state.phase)
        assertEquals(
            listOf(ProfileEffect.LoadBadges("discourse", "alice")),
            ProfileReducer.reduce(failed.state, ProfileEvent.RetryBadges).effects,
        )

        // A refresh failure with rows on screen keeps the rows and surfaces the error.
        val withRows = failed.state.copy(
            badges = ProfileBadgeList(items = testProfileBadges(), phase = ProfileSectionPhase.Ready),
        )
        val stale = ProfileReducer.reduce(withRows, ProfileEvent.BadgesFailed("刷新失败"))
        assertEquals(2, stale.state.badges.items.size)
        assertEquals(ProfileSectionPhase.Ready, stale.state.badges.phase)
        assertEquals("刷新失败", stale.state.badges.error)
    }

    @Test
    fun badgeDetailOpensAndClosesWithoutAnyConnectorCall() {
        val badge = testProfileBadges().first()
        val opened = ProfileReducer.reduce(
            testLoadedProfileState(profile = testProfile(supportsBadges = true)),
            ProfileEvent.OpenBadge(badge),
        )
        assertEquals(badge, opened.state.badgeDetail)
        assertTrue(opened.effects.isEmpty())

        val closed = ProfileReducer.reduce(opened.state, ProfileEvent.CloseBadge)
        assertNull(closed.state.badgeDetail)
    }

    @Test
    fun badgeCatalogOpensOnlyWhenAdvertisedAndLoadsTheRealPage() {
        val unsupported = testLoadedProfileState(
            profile = testProfile(supportsBadges = true, supportsBadgeCatalog = false),
        )
        assertTrue(
            ProfileReducer.reduce(unsupported, ProfileEvent.OpenBadgeCatalog).effects.isEmpty(),
        )

        val supported = testLoadedProfileState(
            profile = testProfile(supportsBadges = true, supportsBadgeCatalog = true),
        ).copy(
            badges = ProfileBadgeList(
                items = testProfileBadges(),
                phase = ProfileSectionPhase.Ready,
            ),
        )
        val opened = ProfileReducer.reduce(supported, ProfileEvent.OpenBadgeCatalog)
        assertEquals(ProfileSectionPhase.Loading, opened.state.badgeCatalog?.phase)
        assertEquals(
            listOf(ProfileEffect.LoadBadgeCatalog("discourse")),
            opened.effects,
        )

        val loaded = ProfileReducer.reduce(
            opened.state,
            ProfileEvent.BadgeCatalogLoaded(testProfileBadges(), total = 42),
        )
        assertEquals(ProfileSectionPhase.Ready, loaded.state.badgeCatalog?.phase)
        assertEquals(2, loaded.state.badgeCatalog?.items?.size)
        assertEquals(42, loaded.state.badgeCatalog?.total)
        // Ownership is derived from the earned list, not invented by the catalog page.
        assertTrue(loaded.state.ownsBadge("1"))
        assertFalse(loaded.state.ownsBadge("missing"))
    }

    @Test
    fun badgeCatalogFailureKeepsTheSheetAndRetryReloads() {
        val base = testLoadedProfileState(
            profile = testProfile(supportsBadges = true, supportsBadgeCatalog = true),
        ).copy(
            badges = ProfileBadgeList(
                items = testProfileBadges(),
                phase = ProfileSectionPhase.Ready,
            ),
            badgeCatalog = ProfileBadgeCatalog(),
        )

        val failed = ProfileReducer.reduce(
            base,
            ProfileEvent.BadgeCatalogFailed("目录接口超时"),
        )
        assertEquals(ProfileSectionPhase.Error, failed.state.badgeCatalog?.phase)
        assertEquals("目录接口超时", failed.state.badgeCatalog?.error)

        assertEquals(
            listOf(ProfileEffect.LoadBadgeCatalog("discourse")),
            ProfileReducer.reduce(failed.state, ProfileEvent.RetryBadgeCatalog).effects,
        )
        assertNull(
            ProfileReducer.reduce(failed.state, ProfileEvent.CloseBadgeCatalog)
                .state.badgeCatalog,
        )
    }

    @Test
    fun followListLoadsOnlyForSupportedSourcesAndReusesTheOpenSheet() {
        val unsupported = testLoadedProfileState(
            profile = testProfile(supportsFollowLists = false),
        )
        assertTrue(
            ProfileReducer.reduce(
                unsupported,
                ProfileEvent.OpenFollowList(ProfileFollowKind.Followers),
            ).effects.isEmpty(),
        )

        val supported = testLoadedProfileState(
            profile = testProfile(supportsFollowLists = true),
        )
        val opened = ProfileReducer.reduce(
            supported,
            ProfileEvent.OpenFollowList(ProfileFollowKind.Followers),
        )
        assertEquals(ProfileFollowKind.Followers, opened.state.followList?.kind)
        assertEquals(ProfileSectionPhase.Loading, opened.state.followList?.phase)
        assertEquals(
            listOf(
                ProfileEffect.LoadFollowList(
                    sourceId = "discourse",
                    userId = "alice",
                    kind = ProfileFollowKind.Followers,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            opened.effects,
        )

        val secondClick = ProfileReducer.reduce(
            opened.state,
            ProfileEvent.OpenFollowList(ProfileFollowKind.Followers),
        )
        assertTrue(secondClick.effects.isEmpty())
    }

    @Test
    fun followListPagesAppendAndKeepRealMoreFlags() {
        val opened = ProfileReducer.reduce(
            testLoadedProfileState(profile = testProfile(supportsFollowLists = true)),
            ProfileEvent.OpenFollowList(ProfileFollowKind.Followers),
        ).state
        val first = ProfileReducer.reduce(
            opened,
            ProfileEvent.FollowListLoaded(
                kind = ProfileFollowKind.Followers,
                append = false,
                data = ProfileFollowPage(
                    users = testProfileFollowUsers(),
                    nextToken = PageToken("followers-page-1"),
                ),
            ),
        )
        assertEquals(2, first.state.followList?.users?.size)
        assertTrue(first.state.followList?.hasMore == true)

        val loadingMore = ProfileReducer.reduce(
            first.state,
            ProfileEvent.LoadMoreFollowList,
        )
        assertEquals(ProfileSectionPhase.LoadingMore, loadingMore.state.followList?.phase)
        assertEquals(
            listOf(
                ProfileEffect.LoadFollowList(
                    sourceId = "discourse",
                    userId = "alice",
                    kind = ProfileFollowKind.Followers,
                    anchor = PageAnchor.After(PageToken("followers-page-1")),
                    append = true,
                ),
            ),
            loadingMore.effects,
        )

        val appended = ProfileReducer.reduce(
            loadingMore.state,
            ProfileEvent.FollowListLoaded(
                kind = ProfileFollowKind.Followers,
                append = true,
                data = ProfileFollowPage(
                    users = listOf(
                        ProfileFollowUser(id = "44", username = "dave", name = "Dave"),
                    ),
                    nextToken = null,
                ),
            ),
        )
        assertEquals(3, appended.state.followList?.users?.size)
        assertFalse(appended.state.followList?.hasMore == true)
    }

    @Test
    fun followListFailureKeepsLoadedRowsAndRetriesTheFirstPage() {
        val opened = ProfileReducer.reduce(
            testLoadedProfileState(profile = testProfile(supportsFollowLists = true)),
            ProfileEvent.OpenFollowList(ProfileFollowKind.Following),
        ).state
        val failed = ProfileReducer.reduce(
            opened,
            ProfileEvent.FollowListFailed(
                kind = ProfileFollowKind.Following,
                append = false,
                message = "网络不可用",
            ),
        )
        assertEquals(ProfileSectionPhase.Error, failed.state.followList?.phase)
        assertEquals("网络不可用", failed.state.followList?.error)

        val retried = ProfileReducer.reduce(
            failed.state,
            ProfileEvent.OpenFollowList(ProfileFollowKind.Following),
        )
        assertEquals(ProfileSectionPhase.Loading, retried.state.followList?.phase)
        assertEquals(
            listOf(
                ProfileEffect.LoadFollowList(
                    sourceId = "discourse",
                    userId = "alice",
                    kind = ProfileFollowKind.Following,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            retried.effects,
        )

        val withRows = failed.state.copy(
            followList = failed.state.followList?.copy(
                users = testProfileFollowUsers(),
                phase = ProfileSectionPhase.Ready,
                nextToken = PageToken("following-page-1"),
            ),
        )
        val appendFailure = ProfileReducer.reduce(
            withRows,
            ProfileEvent.FollowListFailed(
                kind = ProfileFollowKind.Following,
                append = true,
                message = "加载更多失败",
            ),
        )
        assertEquals(2, appendFailure.state.followList?.users?.size)
        assertEquals(ProfileSectionPhase.Ready, appendFailure.state.followList?.phase)
        assertEquals("加载更多失败", appendFailure.state.followList?.error)
        // 失败保留令牌，footer 重试请求同一个锚点。
        assertEquals(PageToken("following-page-1"), appendFailure.state.followList?.nextToken)
    }

    @Test
    fun openingAFollowUserClosesTheSheetAndEmitsTheRouteEffect() {
        val opened = ProfileReducer.reduce(
            testLoadedProfileState(profile = testProfile(supportsFollowLists = true)),
            ProfileEvent.OpenFollowList(ProfileFollowKind.Followers),
        ).state

        val clicked = ProfileReducer.reduce(
            opened,
            ProfileEvent.OpenFollowUser("bob"),
        )

        assertNull(clicked.state.followList)
        assertEquals(
            listOf(ProfileEffect.OpenUser("discourse", "bob")),
            clicked.effects,
        )
    }

    @Test
    fun activityFiltersMapToTheRealDiscourseActionTypes() {
        // Discourse UserAction id 1 = like, and that is the only extra id this page sends:
        // 3 (bookmark) no longer produces action rows, and 2/6/7/9/11 are private types the
        // endpoint answers 404 for on another user's profile.
        //
        // "已解决" is NOT an action id. It is the `discourse-solved` endpoint
        // (`GET /solution/by_user.json`), so the chip carries a slice and no filter id. The
        // previous `15` was never sent by any reference client — CFluxDo maps `solved` to that
        // endpoint (`CFluxDo/lib/pages/user_profile_page.dart:249-261`).
        assertNull(ProfileActivityFilter.All.actionFilter)
        assertEquals("1", ProfileActivityFilter.Likes.actionFilter)
        assertNull(ProfileActivityFilter.Solved.actionFilter)
        assertEquals(UserHistorySlice.Solved, ProfileActivityFilter.Solved.slice)
        assertEquals(
            listOf("全部", "点赞", "表情回应", "Boost", "投票", "已解决"),
            ProfileActivityFilter.entries.map { it.label },
        )
        assertEquals(
            ProfileActivityFilter.All,
            testLoadedProfileState().activityFilter,
        )
    }

    @Test
    fun switchingActivityFilterReloadsOnlyThatSectionFromZero() {
        val base = testLoadedProfileState(
            profile = testProfile(supportsActionFilters = true),
            activeTab = ProfileTab.Activity,
        )
        assertTrue(base.showsActivityFilters)

        val reduction = ProfileReducer.reduce(
            base,
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Likes),
        )

        assertEquals(ProfileActivityFilter.Likes, reduction.state.activityFilter)
        assertEquals("1", reduction.state.activity.filter)
        assertEquals(ProfileSectionPhase.Loading, reduction.state.activity.phase)
        assertTrue(reduction.state.activity.items.isEmpty())
        assertNull(reduction.state.activity.nextToken)
        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Activity,
                    filter = "1",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            reduction.effects,
        )
        // The header and the other tabs keep their rows and their loaded phase.
        assertEquals(base.profile, reduction.state.profile)
        assertEquals(base.topics, reduction.state.topics)
        assertEquals(base.replies, reduction.state.replies)
        assertEquals(ProfileTab.Activity, reduction.state.activeTab)
    }

    @Test
    fun reselectingTheActiveFilterDoesNothing() {
        val switched = ProfileReducer.reduce(
            testLoadedProfileState(
                profile = testProfile(supportsActionFilters = true),
                activeTab = ProfileTab.Activity,
            ),
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Likes),
        ).state

        val again = ProfileReducer.reduce(
            switched,
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Likes),
        )

        assertTrue(again.effects.isEmpty())
        assertEquals(switched.activity, again.state.activity)
    }

    @Test
    fun filtersAreHiddenWithoutTheDeclaredCapability() {
        val base = testLoadedProfileState(activeTab = ProfileTab.Activity)

        assertFalse(base.showsActivityFilters)
        val reduction = ProfileReducer.reduce(
            base,
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Solved),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(base.activity, reduction.state.activity)
    }

    @Test
    fun relationOnlyProfileNeverOffersActivityFilters() {
        val base = testLoadedProfileState(
            profile = testRelationProfile().copy(supportsActionFilters = true),
            activeTab = ProfileTab.Activity,
        )

        assertFalse(base.showsActivityFilters)
        assertTrue(
            ProfileReducer.reduce(
                base,
                ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Likes),
            ).effects.isEmpty(),
        )
    }

    @Test
    fun latePageForThePreviousFilterIsDropped() {
        val switched = ProfileReducer.reduce(
            testLoadedProfileState(
                profile = testProfile(supportsActionFilters = true),
                activeTab = ProfileTab.Activity,
            ),
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Likes),
        ).state

        val stale = ProfileReducer.reduce(
            switched,
            ProfileEvent.ActionsLoaded(
                tab = ProfileTab.Activity,
                append = false,
                filter = null,
                data = ProfileActionPage(
                    testProfileActions(),
                    nextToken = PageToken("activity-page-1"),
                ),
            ),
        )
        assertEquals(ProfileSectionPhase.Loading, stale.state.activity.phase)
        assertTrue(stale.state.activity.items.isEmpty())

        val fresh = ProfileReducer.reduce(
            stale.state,
            ProfileEvent.ActionsLoaded(
                tab = ProfileTab.Activity,
                append = false,
                filter = "1",
                data = ProfileActionPage(
                    testProfileActions(),
                    nextToken = PageToken("activity-page-1"),
                ),
            ),
        )
        assertEquals(ProfileSectionPhase.Ready, fresh.state.activity.phase)
        assertEquals(2, fresh.state.activity.items.size)
        assertEquals("1", fresh.state.activity.filter)
        assertEquals(PageToken("activity-page-1"), fresh.state.activity.nextToken)
    }

    @Test
    fun pagingAndRetryKeepTheSelectedFilter() {
        val liked = testLoadedProfileState(
            profile = testProfile(supportsActionFilters = true),
            activeTab = ProfileTab.Activity,
        ).copy(
            activity = ProfileActionList(
                items = testProfileActions(),
                phase = ProfileSectionPhase.Ready,
                nextToken = PageToken("activity-page-1"),
                filter = "1",
            ),
        )

        val more = ProfileReducer.reduce(liked, ProfileEvent.LoadMore)

        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Activity,
                    filter = "1",
                    anchor = PageAnchor.After(PageToken("activity-page-1")),
                    append = true,
                ),
            ),
            more.effects,
        )
        assertEquals(ProfileSectionPhase.LoadingMore, more.state.activity.phase)

        val failed = liked.copy(
            activity = liked.activity.copy(
                items = emptyList(),
                phase = ProfileSectionPhase.Error,
                error = "网络不可用",
                nextToken = null,
            ),
        )
        val retry = ProfileReducer.reduce(failed, ProfileEvent.Retry)

        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Activity,
                    filter = "1",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            retry.effects,
        )
    }

    @Test
    fun anActionAppendFailureKeepsTheTokenAndAStaleOneRestartsOnce() {
        val list = ProfileActionList(
            items = testProfileActions(),
            phase = ProfileSectionPhase.LoadingMore,
            nextToken = PageToken("activity-page-1"),
            filter = "1",
        )
        val base = testLoadedProfileState(activeTab = ProfileTab.Activity).copy(
            activity = list,
        )

        val transient = ProfileReducer.reduce(
            base,
            ProfileEvent.ActionsFailed(
                tab = ProfileTab.Activity,
                append = true,
                filter = "1",
                message = "网络不可用",
            ),
        )
        assertEquals(ProfileSectionPhase.Ready, transient.state.activity.phase)
        assertEquals(PageToken("activity-page-1"), transient.state.activity.nextToken)
        assertTrue(transient.effects.isEmpty())

        val stale = ProfileReducer.reduce(
            base,
            ProfileEvent.ActionsFailed(
                tab = ProfileTab.Activity,
                append = true,
                filter = "1",
                message = "令牌过期",
                staleToken = true,
            ),
        )
        assertTrue(stale.state.activity.items.isEmpty())
        assertNull(stale.state.activity.nextToken)
        assertEquals(ProfileSectionPhase.Loading, stale.state.activity.phase)
        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Activity,
                    filter = "1",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            stale.effects,
        )
    }

    @Test
    fun repliesTabKeepsItsOwnFilterWhenTheActivityFilterChanges() {
        val base = testLoadedProfileState(
            profile = testProfile(supportsActionFilters = true),
            activeTab = ProfileTab.Replies,
        ).copy(
            replies = ProfileActionList(
                items = testProfileActions(),
                phase = ProfileSectionPhase.Ready,
                nextToken = PageToken("replies-page-1"),
                filter = "5",
            ),
        )

        val switched = ProfileReducer.reduce(
            base,
            ProfileEvent.SelectActivityFilter(ProfileActivityFilter.Likes),
        )
        // Chips belong to the activity tab; a switch never re-reads the replies list.
        assertTrue(switched.effects.isEmpty())
        assertEquals("5", switched.state.replies.filter)

        val repliesMore = ProfileReducer.reduce(
            base.copy(activeTab = ProfileTab.Replies),
            ProfileEvent.LoadMore,
        )
        assertEquals(
            listOf(
                ProfileEffect.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTab.Replies,
                    filter = "5",
                    anchor = PageAnchor.After(PageToken("replies-page-1")),
                    append = true,
                ),
            ),
            repliesMore.effects,
        )
    }

    private fun editableState(): ProfileState {
        val base = testLoadedProfileState(
            profile = testProfile(isCurrentUser = true, canEditProfile = true),
        )
        return ProfileReducer.reduce(base, ProfileEvent.OpenEditProfile).state
    }
}
