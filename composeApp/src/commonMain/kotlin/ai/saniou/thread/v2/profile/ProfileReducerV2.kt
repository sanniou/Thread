package ai.saniou.thread.v2.profile

/**
 * Pure profile reducer. Performs no I/O: every connector read is returned as a
 * [ProfileEffectV2] so tests can assert state and request together.
 *
 * Honesty rules:
 * - A relation-only profile never requests summary/topics/actions; the page only
 *   renders the fields that connector actually returned.
 * - Follow is optimistic but a failed connector call restores the exact previous
 *   follow flag and follower count.
 * - Block is the app's local content rule only; no event or copy claims a server
 *   block.
 *
 * Section, follow-sheet and edit-sheet transitions live in [ProfileSectionReducerV2],
 * [ProfileFollowReducerV2] and [ProfileEditReducerV2]; this object owns dispatch and
 * the profile header lifecycle.
 */
object ProfileReducerV2 {

    fun reduce(state: ProfileStateV2, event: ProfileEventV2): ProfileReductionV2 = when (event) {
        ProfileEventV2.Load -> state.load()
        is ProfileEventV2.ProfileLoaded -> onProfileLoaded(state, event.profile)
        is ProfileEventV2.ProfileLoadFailed -> onProfileLoadFailed(state, event.message)
        ProfileEventV2.ProfileUnsupported -> state.copy(
            phase = ProfilePhaseV2.Unsupported,
            profile = null,
            edit = null,
            pending = ProfilePendingListV2(),
            statsEditor = null,
            badgeDetail = null,
            badges = ProfileBadgeListV2(),
            badgeCatalog = null,
            followList = null,
            avatarUploading = false,
            errorMessage = null,
            bannerMessage = null,
        ).reduction()

        ProfileEventV2.Refresh -> onRefresh(state)
        is ProfileEventV2.SelectTab -> ProfileSectionReducerV2.onSelectTab(state, event.tab)
        is ProfileEventV2.SelectActivityFilter -> ProfileSectionReducerV2.onSelectActivityFilter(state, event.filter)
        ProfileEventV2.ToggleFollow -> onToggleFollow(state)
        is ProfileEventV2.FollowSucceeded -> state.copy(
            followPending = false,
            followRollback = null,
            bannerMessage = event.message?.takeIf { it.isNotBlank() }
                ?: if (state.isFollowing) "已关注" else "已取消关注",
        ).reduction()

        is ProfileEventV2.FollowFailed -> onFollowFailed(state, event.message)
        ProfileEventV2.BlockClicked -> onBlockClicked(state)
        ProfileEventV2.BlockSucceeded -> state.copy(
            blockPending = false,
            isBlocked = true,
            bannerMessage = "已加入本地屏蔽，仅本机隐藏该作者内容",
        ).reduction()

        is ProfileEventV2.BlockFailed -> state.copy(
            blockPending = false,
            bannerMessage = event.message,
        ).reduction()

        ProfileEventV2.CopyId -> state.copy(
            bannerMessage = "已复制用户 ID",
        ).reduction(ProfileEffectV2.CopyId(state.userId))

        ProfileEventV2.ReportUser -> onReportUser(state)
        ProfileEventV2.ReportSucceeded -> state.copy(
            bannerMessage = "已提交举报",
        ).reduction()

        is ProfileEventV2.ReportFailed -> state.copy(
            bannerMessage = event.message,
        ).reduction()

        is ProfileEventV2.SummaryLoaded -> state.copy(
            summary = event.summary,
            summaryPhase = ProfileSectionPhaseV2.Ready,
            summaryError = null,
        ).reduction()

        is ProfileEventV2.SummaryFailed -> state.copy(
            summaryPhase = ProfileSectionPhaseV2.Error,
            summaryError = event.message,
        ).reduction()

        is ProfileEventV2.TopicsLoaded -> ProfileSectionReducerV2.onTopicsLoaded(state, event)
        is ProfileEventV2.TopicsFailed -> ProfileSectionReducerV2.onTopicsFailed(state, event)
        is ProfileEventV2.ActionsLoaded -> ProfileSectionReducerV2.onActionsLoaded(state, event)
        is ProfileEventV2.ActionsFailed -> ProfileSectionReducerV2.onActionsFailed(state, event)
        is ProfileEventV2.BadgesLoaded -> state.copy(
            badges = ProfileBadgeListV2(
                items = event.badges,
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
            ),
        ).reduction()

        is ProfileEventV2.BadgesFailed -> state.copy(
            badges = state.badges.copy(
                phase = if (state.badges.items.isEmpty()) {
                    ProfileSectionPhaseV2.Error
                } else {
                    ProfileSectionPhaseV2.Ready
                },
                error = event.message,
            ),
        ).reduction()

        ProfileEventV2.RetryBadges -> state.beginBadgesLoad()
        is ProfileEventV2.OpenBadge -> state.copy(badgeDetail = event.badge).reduction()
        ProfileEventV2.CloseBadge -> state.copy(badgeDetail = null).reduction()
        ProfileEventV2.OpenBadgeCatalog -> onOpenBadgeCatalog(state)
        ProfileEventV2.CloseBadgeCatalog -> state.copy(badgeCatalog = null).reduction()
        is ProfileEventV2.BadgeCatalogLoaded -> state.copy(
            badgeCatalog = ProfileBadgeCatalogV2(
                items = event.badges,
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
                total = event.total,
            ),
        ).reduction()

        is ProfileEventV2.BadgeCatalogFailed -> {
            val catalog = state.badgeCatalog ?: return state.reduction()
            state.copy(
                badgeCatalog = catalog.copy(
                    phase = if (catalog.items.isEmpty()) {
                        ProfileSectionPhaseV2.Error
                    } else {
                        ProfileSectionPhaseV2.Ready
                    },
                    error = event.message,
                ),
            ).reduction()
        }

        ProfileEventV2.RetryBadgeCatalog -> onOpenBadgeCatalog(state)
        is ProfileEventV2.OpenFollowList -> ProfileFollowReducerV2.onOpenFollowList(state, event.kind)
        ProfileEventV2.CloseFollowList -> state.copy(followList = null).reduction()
        is ProfileEventV2.FollowListLoaded -> ProfileFollowReducerV2.onFollowListLoaded(state, event)
        is ProfileEventV2.FollowListFailed -> ProfileFollowReducerV2.onFollowListFailed(state, event)
        ProfileEventV2.LoadMoreFollowList -> ProfileFollowReducerV2.onLoadMoreFollowList(state)
        is ProfileEventV2.OpenFollowUser -> ProfileFollowReducerV2.onOpenFollowUser(state, event.userId)
        ProfileEventV2.OpenPendingPosts -> ProfileExtrasReducerV2.onOpenPendingPosts(state)
        is ProfileEventV2.PendingPostsLoaded ->
            ProfileExtrasReducerV2.onPendingPostsLoaded(state, event.posts)

        is ProfileEventV2.PendingPostsFailed ->
            ProfileExtrasReducerV2.onPendingPostsFailed(state, event.message)

        is ProfileEventV2.WithdrawPendingPost ->
            ProfileExtrasReducerV2.onWithdrawPendingPost(state, event.reviewableId)

        is ProfileEventV2.PendingPostWithdrawn ->
            ProfileExtrasReducerV2.onPendingPostWithdrawn(state, event.reviewableId)

        is ProfileEventV2.PendingPostWithdrawFailed -> ProfileExtrasReducerV2.onPendingPostWithdrawFailed(
            state,
            event.reviewableId,
            event.message,
        )

        ProfileEventV2.LoadStatsPrefs -> state.reduction(ProfileEffectV2.LoadStatsPrefs)
        is ProfileEventV2.StatsPrefsLoaded ->
            ProfileExtrasReducerV2.onStatsPrefsLoaded(state, event.prefs)

        ProfileEventV2.OpenStatsEditor -> ProfileExtrasReducerV2.onOpenStatsEditor(state)
        ProfileEventV2.CloseStatsEditor -> ProfileExtrasReducerV2.onCloseStatsEditor(state)
        is ProfileEventV2.ToggleStat -> ProfileExtrasReducerV2.onToggleStat(state, event.key)
        ProfileEventV2.ResetStats -> ProfileExtrasReducerV2.onResetStats(state)
        ProfileEventV2.SaveStats -> ProfileExtrasReducerV2.onSaveStats(state)
        is ProfileEventV2.StatsSaved -> ProfileExtrasReducerV2.onStatsSaved(state, event.prefs)
        is ProfileEventV2.StatsSaveFailed ->
            ProfileExtrasReducerV2.onStatsSaveFailed(state, event.message)

        ProfileEventV2.LoadMore -> ProfileSectionReducerV2.onLoadMore(state)
        ProfileEventV2.Retry -> ProfileSectionReducerV2.onRetry(state)
        ProfileEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
        is ProfileEventV2.OpenTopic -> ProfileSectionReducerV2.onOpenTopic(state, event.topicId)

        ProfileEventV2.OpenEditProfile -> ProfileEditReducerV2.onOpenEditProfile(state)
        ProfileEventV2.CloseEditProfile -> ProfileEditReducerV2.onCloseEditProfile(state)
        is ProfileEventV2.EditNicknameChanged -> state.editField {
            copy(nickname = event.value, error = null)
        }

        is ProfileEventV2.EditIntroChanged -> state.editField {
            copy(intro = event.value, error = null)
        }

        is ProfileEventV2.EditSexChanged -> state.editField {
            copy(sex = event.sex.coerceIn(0, 2), error = null)
        }

        is ProfileEventV2.EditBirthdayChanged -> state.editField {
            copy(birthdayLabel = event.value, error = null)
        }

        ProfileEventV2.SubmitProfileEdit -> ProfileEditReducerV2.onSubmitProfileEdit(state)
        is ProfileEventV2.ProfileEditSucceeded -> ProfileEditReducerV2.onProfileEditSucceeded(state, event.message)
        is ProfileEventV2.ProfileEditFailed -> state.editField {
            copy(saving = false, error = event.message.ifBlank { "保存资料失败" })
        }

        ProfileEventV2.UploadAvatar -> ProfileEditReducerV2.onUploadAvatar(state)
        is ProfileEventV2.AvatarUploadSucceeded -> ProfileEditReducerV2.onAvatarUploadSucceeded(state, event.url)
        is ProfileEventV2.AvatarUploadFailed -> state.copy(
            avatarUploading = false,
            avatarError = event.message.ifBlank { "上传头像失败" },
            bannerMessage = event.message.ifBlank { "上传头像失败" },
        ).reduction()
    }

    private fun onProfileLoaded(state: ProfileStateV2, profile: ProfileV2): ProfileReductionV2 {
        if (!profile.hasIdentity) {
            return state.copy(
                profile = profile,
                phase = ProfilePhaseV2.Empty,
                errorMessage = null,
                bannerMessage = null,
            ).reduction()
        }
        val next = state.copy(
            profile = profile,
            phase = ProfilePhaseV2.Ready,
            isFollowing = profile.isFollowing,
            followPending = false,
            followRollback = null,
            canFollow = profile.canFollow && !profile.isCurrentUser,
            isCurrentUser = profile.isCurrentUser,
            // Losing the writer (logout/source switch) must also close the sheet.
            edit = state.edit.takeIf { profile.canEditProfile },
            // A profile without the capability must not leave its overlays open.
            badgeDetail = state.badgeDetail?.takeIf { profile.supportsBadges },
            badgeCatalog = state.badgeCatalog?.takeIf { profile.supportsBadgeCatalog },
            followList = state.followList?.takeIf { profile.supportsFollowLists },
            // The queue belongs to the owner only; navigating to another user (or losing the
            // capability) must drop rows the server would refuse to re-serve.
            pending = state.pending.takeIf { profile.canViewPendingPosts && profile.isCurrentUser }
                ?: ProfilePendingListV2(),
            errorMessage = null,
        )
        val tabReduction = next.beginActiveTabLoad()
        val extras = tabReduction.state.beginBadgesLoad()
        return extras.copy(effects = tabReduction.effects + extras.effects)
    }

    /**
     * Badges are a hero-level block, not a tab: they load as soon as a profile
     * that advertises them is ready, and a failed read stays local to the block.
     */

    private fun ProfileStateV2.beginBadgesLoad(): ProfileReductionV2 {
        val profile = profile ?: return reduction()
        if (profile.origin != ProfileOriginV2.Full || !profile.supportsBadges) {
            return reduction()
        }
        if (badges.phase == ProfileSectionPhaseV2.Loading ||
            badges.phase == ProfileSectionPhaseV2.LoadingMore
        ) {
            return reduction()
        }
        return copy(
            badges = badges.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
        ).reduction(ProfileEffectV2.LoadBadges(sourceId, userId))
    }

    /** Opens the catalog sheet and performs one real `/badges.json` read. */

    private fun onOpenBadgeCatalog(state: ProfileStateV2): ProfileReductionV2 {
        if (state.profile?.supportsBadgeCatalog != true) return state.reduction()
        // Ownership labels come from the earned list; never open before it is known.
        if (state.badges.phase != ProfileSectionPhaseV2.Ready) return state.reduction()
        val current = state.badgeCatalog
        if (current != null &&
            current.phase != ProfileSectionPhaseV2.Error &&
            current.phase != ProfileSectionPhaseV2.Idle
        ) {
            return state.reduction()
        }
        return state.copy(
            badgeCatalog = ProfileBadgeCatalogV2(phase = ProfileSectionPhaseV2.Loading),
        ).reduction(ProfileEffectV2.LoadBadgeCatalog(state.sourceId))
    }

    private fun onProfileLoadFailed(state: ProfileStateV2, message: String): ProfileReductionV2 {
        if (state.profile?.hasIdentity == true && state.phase == ProfilePhaseV2.Refreshing) {
            // Keep the last real profile on screen; a refresh failure is a banner.
            return state.copy(
                phase = ProfilePhaseV2.Ready,
                bannerMessage = message.ifBlank { "刷新用户主页失败" },
            ).reduction()
        }
        return state.copy(
            phase = ProfilePhaseV2.Error,
            errorMessage = message.ifBlank { "加载用户主页失败" },
            profile = null,
        ).reduction()
    }

    private fun onRefresh(state: ProfileStateV2): ProfileReductionV2 {
        if (state.phase == ProfilePhaseV2.Unsupported) return state.reduction()
        val next = state.copy(
            phase = if (state.profile?.hasIdentity == true) {
                ProfilePhaseV2.Refreshing
            } else {
                ProfilePhaseV2.Loading
            },
            errorMessage = null,
            bannerMessage = null,
        )
        return next.reduction(ProfileEffectV2.LoadProfile(state.sourceId, state.userId))
    }

    private fun onToggleFollow(state: ProfileStateV2): ProfileReductionV2 {
        val profile = state.profile ?: return state.reduction()
        if (!state.canFollow || state.isCurrentUser || state.followPending) return state.reduction()
        val nextFollowing = !state.isFollowing
        val previousCount = profile.followerCount
        val nextCount = previousCount?.let { count ->
            (count + if (nextFollowing) 1 else -1).coerceAtLeast(0)
        }
        val next = state.copy(
            isFollowing = nextFollowing,
            followPending = true,
            followRollback = ProfileFollowRollbackV2(
                isFollowing = state.isFollowing,
                followerCount = previousCount,
            ),
            bannerMessage = null,
            profile = profile.copy(
                isFollowing = nextFollowing,
                followerCount = nextCount,
            ),
        )
        return next.reduction(
            if (nextFollowing) {
                ProfileEffectV2.Follow(state.sourceId, state.userId)
            } else {
                ProfileEffectV2.Unfollow(state.sourceId, state.userId)
            },
        )
    }

    private fun onFollowFailed(state: ProfileStateV2, message: String): ProfileReductionV2 {
        val rollback = state.followRollback
        val restoredFollowing = rollback?.isFollowing ?: state.isFollowing
        val restoredCount = rollback?.followerCount ?: state.profile?.followerCount
        return state.copy(
            isFollowing = restoredFollowing,
            followPending = false,
            followRollback = null,
            profile = state.profile?.copy(
                isFollowing = restoredFollowing,
                followerCount = restoredCount,
            ),
            bannerMessage = message.ifBlank { "关注操作失败" },
        ).reduction()
    }

    private fun onBlockClicked(state: ProfileStateV2): ProfileReductionV2 {
        if (state.isBlocked || state.blockPending || state.isCurrentUser) return state.reduction()
        return state.copy(
            blockPending = true,
            bannerMessage = null,
        ).reduction(ProfileEffectV2.Block(state.sourceId, state.userId))
    }

    private fun onReportUser(state: ProfileStateV2): ProfileReductionV2 {
        val profile = state.profile ?: return state.reduction()
        if (!profile.canReport || state.isCurrentUser) return state.reduction()
        return state.copy(bannerMessage = null)
            .reduction(ProfileEffectV2.Report(state.sourceId, state.userId))
    }
}

internal fun ProfileStateV2.load(): ProfileReductionV2 = copy(
    phase = ProfilePhaseV2.Loading,
    errorMessage = null,
    bannerMessage = null,
).reduction(ProfileEffectV2.LoadProfile(sourceId, userId))
