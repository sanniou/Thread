package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
            listOf(
                ProfileEffectV2.LoadTopics(
                    sourceId = "discourse",
                    userId = "alice",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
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
                    anchor = PageAnchor.Start,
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
                    anchor = PageAnchor.Start,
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
    fun anAppendFailureKeepsTheTokenSoRetryRequestsTheSamePage() {
        val anchorToken = PageToken("topics-page-1")
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics).copy(
            topics = ProfileTopicListV2(
                items = testProfileTopics(),
                phase = ProfileSectionPhaseV2.Ready,
                nextToken = anchorToken,
            ),
        )

        val failed = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.TopicsFailed(append = true, message = "下一页失败"),
        )

        assertEquals(2, failed.state.topics.items.size)
        assertEquals(ProfileSectionPhaseV2.Ready, failed.state.topics.phase)
        assertEquals("下一页失败", failed.state.topics.error)
        assertEquals(anchorToken, failed.state.topics.nextToken)

        val retry = ProfileReducerV2.reduce(failed.state, ProfileEventV2.LoadMore)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadTopics(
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
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics).copy(
            topics = ProfileTopicListV2(
                items = testProfileTopics().take(1),
                phase = ProfileSectionPhaseV2.LoadingMore,
                nextToken = anchorToken,
            ),
        )

        val loaded = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.TopicsLoaded(
                append = true,
                data = ProfileTopicPageV2(
                    items = testProfileTopics(),
                    nextToken = nextToken,
                ),
            ),
        )

        assertEquals(2, loaded.state.topics.items.size)
        assertEquals(nextToken, loaded.state.topics.nextToken)
        assertTrue(loaded.state.topics.hasMore)
        assertEquals(ProfileSectionPhaseV2.Ready, loaded.state.topics.phase)
    }

    @Test
    fun hasMoreIsOnlyTheTokenAndAFullPageWithoutOneEndsTheSection() {
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics)

        val loaded = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.TopicsLoaded(
                append = false,
                // 一整页但没有令牌：满页不是“还有”的证据。
                data = ProfileTopicPageV2(items = testProfileTopics()),
            ),
        )

        assertNull(loaded.state.topics.nextToken)
        assertFalse(loaded.state.topics.hasMore)
        assertEquals(
            ProfileSectionPhaseV2.Ready,
            ProfileReducerV2.reduce(loaded.state, ProfileEventV2.LoadMore).state.topics.phase,
        )
        assertTrue(ProfileReducerV2.reduce(loaded.state, ProfileEventV2.LoadMore).effects.isEmpty())
    }

    @Test
    fun aStaleAppendTokenRestartsOnceFromStart() {
        val state = testLoadedProfileState(activeTab = ProfileTabV2.Topics).copy(
            topics = ProfileTopicListV2(
                items = testProfileTopics(),
                phase = ProfileSectionPhaseV2.LoadingMore,
                nextToken = PageToken("topics-page-1"),
            ),
        )

        val restarted = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.TopicsFailed(
                append = true,
                message = "令牌过期",
                staleToken = true,
            ),
        )

        assertTrue(restarted.state.topics.items.isEmpty())
        assertNull(restarted.state.topics.nextToken)
        assertEquals(ProfileSectionPhaseV2.Loading, restarted.state.topics.phase)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadTopics(
                    sourceId = "discourse",
                    userId = "alice",
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            restarted.effects,
        )

        // 重启是非 append 读取：再一次过期就是普通失败，不会循环。
        val secondFailure = ProfileReducerV2.reduce(
            restarted.state,
            ProfileEventV2.TopicsFailed(append = false, message = "还是失败"),
        )
        assertEquals(ProfileSectionPhaseV2.Error, secondFailure.state.topics.phase)
        assertTrue(secondFailure.effects.isEmpty())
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

    // ---- Self-profile editing ---------------------------------------------------

    @Test
    fun editSheetOnlyOpensForTheCurrentUserWithAWriter() {
        val self = testLoadedProfileState(
            profile = testProfileV2(isCurrentUser = true, canEditProfile = true),
        )
        val opened = ProfileReducerV2.reduce(self, ProfileEventV2.OpenEditProfile)

        val openedDraft = opened.state.edit
        assertNotNull(openedDraft)
        assertEquals("Alice", openedDraft.nickname)
        assertEquals(self.profile?.bio, openedDraft.intro)
        assertTrue(opened.effects.isEmpty())

        val otherUser = testLoadedProfileState(
            profile = testProfileV2(isCurrentUser = false, canEditProfile = false),
        )
        assertTrue(
            ProfileReducerV2.reduce(otherUser, ProfileEventV2.OpenEditProfile).state.edit == null,
        )

        val noWriter = testLoadedProfileState(
            profile = testProfileV2(isCurrentUser = true, canEditProfile = false),
        )
        assertTrue(
            ProfileReducerV2.reduce(noWriter, ProfileEventV2.OpenEditProfile).state.edit == null,
        )
    }

    @Test
    fun closingTheEditSheetDropsTheDraft() {
        val opened = ProfileReducerV2.reduce(
            testLoadedProfileState(
                profile = testProfileV2(isCurrentUser = true, canEditProfile = true),
            ),
            ProfileEventV2.OpenEditProfile,
        ).state

        val changed = ProfileReducerV2.reduce(
            opened,
            ProfileEventV2.EditNicknameChanged("Alice 2"),
        )
        assertEquals("Alice 2", changed.state.edit?.nickname)

        val closed = ProfileReducerV2.reduce(changed.state, ProfileEventV2.CloseEditProfile)
        assertEquals(null, closed.state.edit)
        assertEquals("Alice", closed.state.displayName)
    }

    @Test
    fun submitValidatesNicknameIntroAndBirthdayBeforeAnyWrite() {
        val base = editableState()
        val blank = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                base,
                ProfileEventV2.EditNicknameChanged("   "),
            ).state,
            ProfileEventV2.SubmitProfileEdit,
        )
        assertTrue(blank.effects.isEmpty())
        val blankDraft = blank.state.edit
        assertNotNull(blankDraft)
        assertTrue(blankDraft.showValidation)
        assertFalse(blankDraft.saving)

        val longNickname = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                base,
                ProfileEventV2.EditNicknameChanged("n".repeat(31)),
            ).state,
            ProfileEventV2.SubmitProfileEdit,
        )
        assertTrue(longNickname.effects.isEmpty())
        assertNotNull(
            validateProfileEditV2("n".repeat(31), "", "").nickname,
        )

        val longIntro = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                base,
                ProfileEventV2.EditIntroChanged("i".repeat(501)),
            ).state,
            ProfileEventV2.SubmitProfileEdit,
        )
        assertTrue(longIntro.effects.isEmpty())

        val badBirthday = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                base,
                ProfileEventV2.EditBirthdayChanged("1990-02-31"),
            ).state,
            ProfileEventV2.SubmitProfileEdit,
        )
        assertTrue(badBirthday.effects.isEmpty())
        assertTrue(badBirthday.state.edit?.showValidation == true)
    }

    @Test
    fun submitTrimsFieldsAndConvertsBirthdayToEpochSeconds() {
        val state = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                ProfileReducerV2.reduce(
                    editableState(),
                    ProfileEventV2.EditNicknameChanged("  Alice  "),
                ).state,
                ProfileEventV2.EditIntroChanged("  简介  "),
            ).state,
            ProfileEventV2.EditSexChanged(1),
        ).state
        val withBirthday = ProfileReducerV2.reduce(
            state,
            ProfileEventV2.EditBirthdayChanged("1990-05-06"),
        ).state

        val reduction = ProfileReducerV2.reduce(withBirthday, ProfileEventV2.SubmitProfileEdit)

        val effect = reduction.effects.single() as ProfileEffectV2.SaveProfile
        assertEquals("Alice", effect.nickname)
        assertEquals("简介", effect.intro)
        assertEquals(1, effect.sex)
        assertEquals(parseBirthdayEpochSecondsV2("1990-05-06"), effect.birthdayTimeSec)
        assertTrue(effect.birthdayTimeSec!! > 0)
        assertTrue(reduction.state.edit?.saving == true)
    }

    @Test
    fun blankBirthdayIsSentAsUnset() {
        val reduction = ProfileReducerV2.reduce(editableState(), ProfileEventV2.SubmitProfileEdit)

        val effect = reduction.effects.single() as ProfileEffectV2.SaveProfile
        assertEquals(null, effect.birthdayTimeSec)
    }

    @Test
    fun saveSuccessUpdatesTheHeaderAndClosesTheSheet() {
        val pending = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                ProfileReducerV2.reduce(
                    editableState(),
                    ProfileEventV2.EditNicknameChanged("Alice New"),
                ).state,
                ProfileEventV2.EditIntroChanged("新的简介"),
            ).state,
            ProfileEventV2.SubmitProfileEdit,
        ).state

        val succeeded = ProfileReducerV2.reduce(
            pending,
            ProfileEventV2.ProfileEditSucceeded(null),
        )

        assertEquals(null, succeeded.state.edit)
        assertEquals("Alice New", succeeded.state.profile?.displayName)
        assertEquals("新的简介", succeeded.state.profile?.bio)
        assertEquals("资料已更新", succeeded.state.bannerMessage)
    }

    @Test
    fun saveInFlightCannotBeClosedAndLoseItsDraft() {
        val pending = ProfileReducerV2.reduce(editableState(), ProfileEventV2.SubmitProfileEdit)
        assertTrue(pending.state.edit?.saving == true)

        val closed = ProfileReducerV2.reduce(pending.state, ProfileEventV2.CloseEditProfile)

        val closedDraft = closed.state.edit
        assertNotNull(closedDraft)
        assertEquals("Alice", closedDraft.nickname)
    }

    @Test
    fun saveFailureKeepsTheFieldsAndShowsTheRealError() {
        val pending = ProfileReducerV2.reduce(
            ProfileReducerV2.reduce(
                editableState(),
                ProfileEventV2.EditNicknameChanged("Alice New"),
            ).state,
            ProfileEventV2.SubmitProfileEdit,
        ).state

        val failed = ProfileReducerV2.reduce(
            pending,
            ProfileEventV2.ProfileEditFailed("网络不可用"),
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
        val pending = ProfileReducerV2.reduce(editableState(), ProfileEventV2.UploadAvatar)

        assertEquals(
            listOf(ProfileEffectV2.UploadAvatar("discourse", "alice")),
            pending.effects,
        )
        assertTrue(pending.state.avatarUploading)

        val succeeded = ProfileReducerV2.reduce(
            pending.state,
            ProfileEventV2.AvatarUploadSucceeded("https://cdn.example.com/new.png"),
        )

        assertFalse(succeeded.state.avatarUploading)
        assertEquals("https://cdn.example.com/new.png", succeeded.state.profile?.avatarUrl)
        assertEquals("头像已更新", succeeded.state.bannerMessage)
        assertEquals(null, succeeded.state.avatarError)
    }

    @Test
    fun cancelledAvatarPickerIsSilent() {
        val pending = ProfileReducerV2.reduce(editableState(), ProfileEventV2.UploadAvatar)
        val before = pending.state.profile?.avatarUrl

        val cancelled = ProfileReducerV2.reduce(
            pending.state,
            ProfileEventV2.AvatarUploadSucceeded(null),
        )

        assertFalse(cancelled.state.avatarUploading)
        assertEquals(before, cancelled.state.profile?.avatarUrl)
        assertEquals(null, cancelled.state.bannerMessage)
        assertEquals(null, cancelled.state.avatarError)
    }

    @Test
    fun avatarFailureShowsABannerAndKeepsTheOldImage() {
        val pending = ProfileReducerV2.reduce(editableState(), ProfileEventV2.UploadAvatar)
        val before = pending.state.profile?.avatarUrl

        val failed = ProfileReducerV2.reduce(
            pending.state,
            ProfileEventV2.AvatarUploadFailed("图片过大"),
        )

        assertFalse(failed.state.avatarUploading)
        assertEquals(before, failed.state.profile?.avatarUrl)
        assertEquals("图片过大", failed.state.avatarError)
        assertEquals("图片过大", failed.state.bannerMessage)
    }

    @Test
    fun editingGateBlocksWritesForOtherUsersAndSourcesWithoutAWriter() {
        val otherUser = testLoadedProfileState(
            profile = testProfileV2(isCurrentUser = false, canEditProfile = false),
        )
        assertTrue(ProfileReducerV2.reduce(otherUser, ProfileEventV2.UploadAvatar).effects.isEmpty())
        assertTrue(
            ProfileReducerV2.reduce(otherUser, ProfileEventV2.SubmitProfileEdit).effects.isEmpty(),
        )

        val noWriter = testLoadedProfileState(
            profile = testProfileV2(isCurrentUser = true, canEditProfile = false),
        )
        assertTrue(ProfileReducerV2.reduce(noWriter, ProfileEventV2.UploadAvatar).effects.isEmpty())
    }

    @Test
    fun badgesLoadForSourcesThatAdvertiseThemAndStayHiddenOtherwise() {
        val withBadges = ProfileReducerV2.reduce(
            ProfileStateV2(sourceId = "discourse", userId = "alice"),
            ProfileEventV2.ProfileLoaded(testProfileV2(supportsBadges = true)),
        )
        assertEquals(
            listOf(
                ProfileEffectV2.LoadSummary("discourse", "alice"),
                ProfileEffectV2.LoadBadges("discourse", "alice"),
            ),
            withBadges.effects,
        )
        assertEquals(ProfileSectionPhaseV2.Loading, withBadges.state.badges.phase)
        assertTrue(withBadges.state.showsBadges)

        val withoutBadges = ProfileReducerV2.reduce(
            ProfileStateV2(sourceId = "discourse", userId = "alice"),
            ProfileEventV2.ProfileLoaded(testProfileV2(supportsBadges = false)),
        )
        assertEquals(
            listOf(ProfileEffectV2.LoadSummary("discourse", "alice")),
            withoutBadges.effects,
        )
        assertFalse(withoutBadges.state.showsBadges)
    }

    @Test
    fun badgeFailureIsLocalAndRetryReloadsOnlyBadges() {
        val base = testLoadedProfileState(profile = testProfileV2(supportsBadges = true))

        val failed = ProfileReducerV2.reduce(base, ProfileEventV2.BadgesFailed("徽章接口超时"))
        assertEquals(ProfileSectionPhaseV2.Error, failed.state.badges.phase)
        assertEquals("徽章接口超时", failed.state.badges.error)
        assertEquals(ProfilePhaseV2.Ready, failed.state.phase)
        assertEquals(
            listOf(ProfileEffectV2.LoadBadges("discourse", "alice")),
            ProfileReducerV2.reduce(failed.state, ProfileEventV2.RetryBadges).effects,
        )

        // A refresh failure with rows on screen keeps the rows and surfaces the error.
        val withRows = failed.state.copy(
            badges = ProfileBadgeListV2(items = testProfileBadges(), phase = ProfileSectionPhaseV2.Ready),
        )
        val stale = ProfileReducerV2.reduce(withRows, ProfileEventV2.BadgesFailed("刷新失败"))
        assertEquals(2, stale.state.badges.items.size)
        assertEquals(ProfileSectionPhaseV2.Ready, stale.state.badges.phase)
        assertEquals("刷新失败", stale.state.badges.error)
    }

    @Test
    fun badgeDetailOpensAndClosesWithoutAnyConnectorCall() {
        val badge = testProfileBadges().first()
        val opened = ProfileReducerV2.reduce(
            testLoadedProfileState(profile = testProfileV2(supportsBadges = true)),
            ProfileEventV2.OpenBadge(badge),
        )
        assertEquals(badge, opened.state.badgeDetail)
        assertTrue(opened.effects.isEmpty())

        val closed = ProfileReducerV2.reduce(opened.state, ProfileEventV2.CloseBadge)
        assertNull(closed.state.badgeDetail)
    }

    @Test
    fun badgeCatalogOpensOnlyWhenAdvertisedAndLoadsTheRealPage() {
        val unsupported = testLoadedProfileState(
            profile = testProfileV2(supportsBadges = true, supportsBadgeCatalog = false),
        )
        assertTrue(
            ProfileReducerV2.reduce(unsupported, ProfileEventV2.OpenBadgeCatalog).effects.isEmpty(),
        )

        val supported = testLoadedProfileState(
            profile = testProfileV2(supportsBadges = true, supportsBadgeCatalog = true),
        ).copy(
            badges = ProfileBadgeListV2(
                items = testProfileBadges(),
                phase = ProfileSectionPhaseV2.Ready,
            ),
        )
        val opened = ProfileReducerV2.reduce(supported, ProfileEventV2.OpenBadgeCatalog)
        assertEquals(ProfileSectionPhaseV2.Loading, opened.state.badgeCatalog?.phase)
        assertEquals(
            listOf(ProfileEffectV2.LoadBadgeCatalog("discourse")),
            opened.effects,
        )

        val loaded = ProfileReducerV2.reduce(
            opened.state,
            ProfileEventV2.BadgeCatalogLoaded(testProfileBadges(), total = 42),
        )
        assertEquals(ProfileSectionPhaseV2.Ready, loaded.state.badgeCatalog?.phase)
        assertEquals(2, loaded.state.badgeCatalog?.items?.size)
        assertEquals(42, loaded.state.badgeCatalog?.total)
        // Ownership is derived from the earned list, not invented by the catalog page.
        assertTrue(loaded.state.ownsBadge("1"))
        assertFalse(loaded.state.ownsBadge("missing"))
    }

    @Test
    fun badgeCatalogFailureKeepsTheSheetAndRetryReloads() {
        val base = testLoadedProfileState(
            profile = testProfileV2(supportsBadges = true, supportsBadgeCatalog = true),
        ).copy(
            badges = ProfileBadgeListV2(
                items = testProfileBadges(),
                phase = ProfileSectionPhaseV2.Ready,
            ),
            badgeCatalog = ProfileBadgeCatalogV2(),
        )

        val failed = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.BadgeCatalogFailed("目录接口超时"),
        )
        assertEquals(ProfileSectionPhaseV2.Error, failed.state.badgeCatalog?.phase)
        assertEquals("目录接口超时", failed.state.badgeCatalog?.error)

        assertEquals(
            listOf(ProfileEffectV2.LoadBadgeCatalog("discourse")),
            ProfileReducerV2.reduce(failed.state, ProfileEventV2.RetryBadgeCatalog).effects,
        )
        assertNull(
            ProfileReducerV2.reduce(failed.state, ProfileEventV2.CloseBadgeCatalog)
                .state.badgeCatalog,
        )
    }

    @Test
    fun followListLoadsOnlyForSupportedSourcesAndReusesTheOpenSheet() {
        val unsupported = testLoadedProfileState(
            profile = testProfileV2(supportsFollowLists = false),
        )
        assertTrue(
            ProfileReducerV2.reduce(
                unsupported,
                ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers),
            ).effects.isEmpty(),
        )

        val supported = testLoadedProfileState(
            profile = testProfileV2(supportsFollowLists = true),
        )
        val opened = ProfileReducerV2.reduce(
            supported,
            ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers),
        )
        assertEquals(ProfileFollowKindV2.Followers, opened.state.followList?.kind)
        assertEquals(ProfileSectionPhaseV2.Loading, opened.state.followList?.phase)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadFollowList(
                    sourceId = "discourse",
                    userId = "alice",
                    kind = ProfileFollowKindV2.Followers,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            opened.effects,
        )

        val secondClick = ProfileReducerV2.reduce(
            opened.state,
            ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers),
        )
        assertTrue(secondClick.effects.isEmpty())
    }

    @Test
    fun followListPagesAppendAndKeepRealMoreFlags() {
        val opened = ProfileReducerV2.reduce(
            testLoadedProfileState(profile = testProfileV2(supportsFollowLists = true)),
            ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers),
        ).state
        val first = ProfileReducerV2.reduce(
            opened,
            ProfileEventV2.FollowListLoaded(
                kind = ProfileFollowKindV2.Followers,
                append = false,
                data = ProfileFollowPageV2(
                    users = testProfileFollowUsers(),
                    nextToken = PageToken("followers-page-1"),
                ),
            ),
        )
        assertEquals(2, first.state.followList?.users?.size)
        assertTrue(first.state.followList?.hasMore == true)

        val loadingMore = ProfileReducerV2.reduce(
            first.state,
            ProfileEventV2.LoadMoreFollowList,
        )
        assertEquals(ProfileSectionPhaseV2.LoadingMore, loadingMore.state.followList?.phase)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadFollowList(
                    sourceId = "discourse",
                    userId = "alice",
                    kind = ProfileFollowKindV2.Followers,
                    anchor = PageAnchor.After(PageToken("followers-page-1")),
                    append = true,
                ),
            ),
            loadingMore.effects,
        )

        val appended = ProfileReducerV2.reduce(
            loadingMore.state,
            ProfileEventV2.FollowListLoaded(
                kind = ProfileFollowKindV2.Followers,
                append = true,
                data = ProfileFollowPageV2(
                    users = listOf(
                        ProfileFollowUserV2(id = "44", username = "dave", name = "Dave"),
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
        val opened = ProfileReducerV2.reduce(
            testLoadedProfileState(profile = testProfileV2(supportsFollowLists = true)),
            ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Following),
        ).state
        val failed = ProfileReducerV2.reduce(
            opened,
            ProfileEventV2.FollowListFailed(
                kind = ProfileFollowKindV2.Following,
                append = false,
                message = "网络不可用",
            ),
        )
        assertEquals(ProfileSectionPhaseV2.Error, failed.state.followList?.phase)
        assertEquals("网络不可用", failed.state.followList?.error)

        val retried = ProfileReducerV2.reduce(
            failed.state,
            ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Following),
        )
        assertEquals(ProfileSectionPhaseV2.Loading, retried.state.followList?.phase)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadFollowList(
                    sourceId = "discourse",
                    userId = "alice",
                    kind = ProfileFollowKindV2.Following,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            ),
            retried.effects,
        )

        val withRows = failed.state.copy(
            followList = failed.state.followList?.copy(
                users = testProfileFollowUsers(),
                phase = ProfileSectionPhaseV2.Ready,
                nextToken = PageToken("following-page-1"),
            ),
        )
        val appendFailure = ProfileReducerV2.reduce(
            withRows,
            ProfileEventV2.FollowListFailed(
                kind = ProfileFollowKindV2.Following,
                append = true,
                message = "加载更多失败",
            ),
        )
        assertEquals(2, appendFailure.state.followList?.users?.size)
        assertEquals(ProfileSectionPhaseV2.Ready, appendFailure.state.followList?.phase)
        assertEquals("加载更多失败", appendFailure.state.followList?.error)
        // 失败保留令牌，footer 重试请求同一个锚点。
        assertEquals(PageToken("following-page-1"), appendFailure.state.followList?.nextToken)
    }

    @Test
    fun openingAFollowUserClosesTheSheetAndEmitsTheRouteEffect() {
        val opened = ProfileReducerV2.reduce(
            testLoadedProfileState(profile = testProfileV2(supportsFollowLists = true)),
            ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers),
        ).state

        val clicked = ProfileReducerV2.reduce(
            opened,
            ProfileEventV2.OpenFollowUser("bob"),
        )

        assertNull(clicked.state.followList)
        assertEquals(
            listOf(ProfileEffectV2.OpenUser("discourse", "bob")),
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
        assertNull(ProfileActivityFilterV2.All.actionFilter)
        assertEquals("1", ProfileActivityFilterV2.Likes.actionFilter)
        assertNull(ProfileActivityFilterV2.Solved.actionFilter)
        assertEquals(UserHistorySlice.Solved, ProfileActivityFilterV2.Solved.slice)
        assertEquals(
            listOf("全部", "点赞", "表情回应", "Boost", "投票", "已解决"),
            ProfileActivityFilterV2.entries.map { it.label },
        )
        assertEquals(
            ProfileActivityFilterV2.All,
            testLoadedProfileState().activityFilter,
        )
    }

    @Test
    fun switchingActivityFilterReloadsOnlyThatSectionFromZero() {
        val base = testLoadedProfileState(
            profile = testProfileV2(supportsActionFilters = true),
            activeTab = ProfileTabV2.Activity,
        )
        assertTrue(base.showsActivityFilters)

        val reduction = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Likes),
        )

        assertEquals(ProfileActivityFilterV2.Likes, reduction.state.activityFilter)
        assertEquals("1", reduction.state.activity.filter)
        assertEquals(ProfileSectionPhaseV2.Loading, reduction.state.activity.phase)
        assertTrue(reduction.state.activity.items.isEmpty())
        assertNull(reduction.state.activity.nextToken)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Activity,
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
        assertEquals(ProfileTabV2.Activity, reduction.state.activeTab)
    }

    @Test
    fun reselectingTheActiveFilterDoesNothing() {
        val switched = ProfileReducerV2.reduce(
            testLoadedProfileState(
                profile = testProfileV2(supportsActionFilters = true),
                activeTab = ProfileTabV2.Activity,
            ),
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Likes),
        ).state

        val again = ProfileReducerV2.reduce(
            switched,
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Likes),
        )

        assertTrue(again.effects.isEmpty())
        assertEquals(switched.activity, again.state.activity)
    }

    @Test
    fun filtersAreHiddenWithoutTheDeclaredCapability() {
        val base = testLoadedProfileState(activeTab = ProfileTabV2.Activity)

        assertFalse(base.showsActivityFilters)
        val reduction = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Solved),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(base.activity, reduction.state.activity)
    }

    @Test
    fun relationOnlyProfileNeverOffersActivityFilters() {
        val base = testLoadedProfileState(
            profile = testRelationProfileV2().copy(supportsActionFilters = true),
            activeTab = ProfileTabV2.Activity,
        )

        assertFalse(base.showsActivityFilters)
        assertTrue(
            ProfileReducerV2.reduce(
                base,
                ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Likes),
            ).effects.isEmpty(),
        )
    }

    @Test
    fun latePageForThePreviousFilterIsDropped() {
        val switched = ProfileReducerV2.reduce(
            testLoadedProfileState(
                profile = testProfileV2(supportsActionFilters = true),
                activeTab = ProfileTabV2.Activity,
            ),
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Likes),
        ).state

        val stale = ProfileReducerV2.reduce(
            switched,
            ProfileEventV2.ActionsLoaded(
                tab = ProfileTabV2.Activity,
                append = false,
                filter = null,
                data = ProfileActionPageV2(
                    testProfileActions(),
                    nextToken = PageToken("activity-page-1"),
                ),
            ),
        )
        assertEquals(ProfileSectionPhaseV2.Loading, stale.state.activity.phase)
        assertTrue(stale.state.activity.items.isEmpty())

        val fresh = ProfileReducerV2.reduce(
            stale.state,
            ProfileEventV2.ActionsLoaded(
                tab = ProfileTabV2.Activity,
                append = false,
                filter = "1",
                data = ProfileActionPageV2(
                    testProfileActions(),
                    nextToken = PageToken("activity-page-1"),
                ),
            ),
        )
        assertEquals(ProfileSectionPhaseV2.Ready, fresh.state.activity.phase)
        assertEquals(2, fresh.state.activity.items.size)
        assertEquals("1", fresh.state.activity.filter)
        assertEquals(PageToken("activity-page-1"), fresh.state.activity.nextToken)
    }

    @Test
    fun pagingAndRetryKeepTheSelectedFilter() {
        val liked = testLoadedProfileState(
            profile = testProfileV2(supportsActionFilters = true),
            activeTab = ProfileTabV2.Activity,
        ).copy(
            activity = ProfileActionListV2(
                items = testProfileActions(),
                phase = ProfileSectionPhaseV2.Ready,
                nextToken = PageToken("activity-page-1"),
                filter = "1",
            ),
        )

        val more = ProfileReducerV2.reduce(liked, ProfileEventV2.LoadMore)

        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Activity,
                    filter = "1",
                    anchor = PageAnchor.After(PageToken("activity-page-1")),
                    append = true,
                ),
            ),
            more.effects,
        )
        assertEquals(ProfileSectionPhaseV2.LoadingMore, more.state.activity.phase)

        val failed = liked.copy(
            activity = liked.activity.copy(
                items = emptyList(),
                phase = ProfileSectionPhaseV2.Error,
                error = "网络不可用",
                nextToken = null,
            ),
        )
        val retry = ProfileReducerV2.reduce(failed, ProfileEventV2.Retry)

        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Activity,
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
        val list = ProfileActionListV2(
            items = testProfileActions(),
            phase = ProfileSectionPhaseV2.LoadingMore,
            nextToken = PageToken("activity-page-1"),
            filter = "1",
        )
        val base = testLoadedProfileState(activeTab = ProfileTabV2.Activity).copy(
            activity = list,
        )

        val transient = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.ActionsFailed(
                tab = ProfileTabV2.Activity,
                append = true,
                filter = "1",
                message = "网络不可用",
            ),
        )
        assertEquals(ProfileSectionPhaseV2.Ready, transient.state.activity.phase)
        assertEquals(PageToken("activity-page-1"), transient.state.activity.nextToken)
        assertTrue(transient.effects.isEmpty())

        val stale = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.ActionsFailed(
                tab = ProfileTabV2.Activity,
                append = true,
                filter = "1",
                message = "令牌过期",
                staleToken = true,
            ),
        )
        assertTrue(stale.state.activity.items.isEmpty())
        assertNull(stale.state.activity.nextToken)
        assertEquals(ProfileSectionPhaseV2.Loading, stale.state.activity.phase)
        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Activity,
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
            profile = testProfileV2(supportsActionFilters = true),
            activeTab = ProfileTabV2.Replies,
        ).copy(
            replies = ProfileActionListV2(
                items = testProfileActions(),
                phase = ProfileSectionPhaseV2.Ready,
                nextToken = PageToken("replies-page-1"),
                filter = "5",
            ),
        )

        val switched = ProfileReducerV2.reduce(
            base,
            ProfileEventV2.SelectActivityFilter(ProfileActivityFilterV2.Likes),
        )
        // Chips belong to the activity tab; a switch never re-reads the replies list.
        assertTrue(switched.effects.isEmpty())
        assertEquals("5", switched.state.replies.filter)

        val repliesMore = ProfileReducerV2.reduce(
            base.copy(activeTab = ProfileTabV2.Replies),
            ProfileEventV2.LoadMore,
        )
        assertEquals(
            listOf(
                ProfileEffectV2.LoadActions(
                    sourceId = "discourse",
                    userId = "alice",
                    tab = ProfileTabV2.Replies,
                    filter = "5",
                    anchor = PageAnchor.After(PageToken("replies-page-1")),
                    append = true,
                ),
            ),
            repliesMore.effects,
        )
    }

    private fun editableState(): ProfileStateV2 {
        val base = testLoadedProfileState(
            profile = testProfileV2(isCurrentUser = true, canEditProfile = true),
        )
        return ProfileReducerV2.reduce(base, ProfileEventV2.OpenEditProfile).state
    }
}
