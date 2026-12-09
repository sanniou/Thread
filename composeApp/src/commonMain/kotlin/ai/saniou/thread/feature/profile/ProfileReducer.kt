package ai.saniou.thread.feature.profile

/**
 * Pure profile reducer. Performs no I/O: every connector read is returned as a
 * [ProfileEffect] so tests can assert state and request together.
 *
 * Honesty rules:
 * - A relation-only profile never requests summary/topics/actions; the page only
 *   renders the fields that connector actually returned.
 * - Follow is optimistic but a failed connector call restores the exact previous
 *   follow flag and follower count.
 * - Block is the app's local content rule only; no event or copy claims a server
 *   block.
 *
 * Section, follow-sheet and edit-sheet transitions live in [ProfileSectionReducer],
 * [ProfileFollowReducer] and [ProfileEditReducer]; this object owns dispatch and
 * the profile header lifecycle.
 */
object ProfileReducer {

    fun reduce(state: ProfileState, event: ProfileEvent): ProfileReduction = when (event) {
        ProfileEvent.Load -> state.load()
        is ProfileEvent.ProfileLoaded -> onProfileLoaded(state, event.profile)
        is ProfileEvent.ProfileLoadFailed -> onProfileLoadFailed(state, event.message)
        ProfileEvent.ProfileUnsupported -> state.copy(
            phase = ProfilePhase.Unsupported,
            profile = null,
            edit = null,
            pending = ProfilePendingList(),
            statsEditor = null,
            badgeDetail = null,
            badges = ProfileBadgeList(),
            badgeCatalog = null,
            followList = null,
            avatarUploading = false,
            errorMessage = null,
            bannerMessage = null,
        ).reduction()

        ProfileEvent.Refresh -> onRefresh(state)
        is ProfileEvent.SelectTab -> ProfileSectionReducer.onSelectTab(state, event.tab)
        is ProfileEvent.SelectActivityFilter -> ProfileSectionReducer.onSelectActivityFilter(state, event.filter)
        ProfileEvent.ToggleFollow -> onToggleFollow(state)
        is ProfileEvent.FollowSucceeded -> state.copy(
            followPending = false,
            followRollback = null,
            bannerMessage = event.message?.takeIf { it.isNotBlank() }
                ?: if (state.isFollowing) "已关注" else "已取消关注",
        ).reduction()

        is ProfileEvent.FollowFailed -> onFollowFailed(state, event.message)
        ProfileEvent.BlockClicked -> onBlockClicked(state)
        ProfileEvent.BlockSucceeded -> state.copy(
            blockPending = false,
            isBlocked = true,
            bannerMessage = "已加入本地屏蔽，仅本机隐藏该作者内容",
        ).reduction()

        is ProfileEvent.BlockFailed -> state.copy(
            blockPending = false,
            bannerMessage = event.message,
        ).reduction()

        ProfileEvent.CopyId -> state.copy(
            bannerMessage = "已复制用户 ID",
        ).reduction(ProfileEffect.CopyId(state.userId))

        ProfileEvent.ReportUser -> onReportUser(state)
        ProfileEvent.ReportSucceeded -> state.copy(
            bannerMessage = "已提交举报",
        ).reduction()

        is ProfileEvent.ReportFailed -> state.copy(
            bannerMessage = event.message,
        ).reduction()

        is ProfileEvent.SummaryLoaded -> state.copy(
            summary = event.summary,
            summaryPhase = ProfileSectionPhase.Ready,
            summaryError = null,
        ).reduction()

        is ProfileEvent.SummaryFailed -> state.copy(
            summaryPhase = ProfileSectionPhase.Error,
            summaryError = event.message,
        ).reduction()

        is ProfileEvent.TopicsLoaded -> ProfileSectionReducer.onTopicsLoaded(state, event)
        is ProfileEvent.TopicsFailed -> ProfileSectionReducer.onTopicsFailed(state, event)
        is ProfileEvent.ActionsLoaded -> ProfileSectionReducer.onActionsLoaded(state, event)
        is ProfileEvent.ActionsFailed -> ProfileSectionReducer.onActionsFailed(state, event)
        is ProfileEvent.BadgesLoaded -> state.copy(
            badges = ProfileBadgeList(
                items = event.badges,
                phase = ProfileSectionPhase.Ready,
                error = null,
            ),
        ).reduction()

        is ProfileEvent.BadgesFailed -> state.copy(
            badges = state.badges.copy(
                phase = if (state.badges.items.isEmpty()) {
                    ProfileSectionPhase.Error
                } else {
                    ProfileSectionPhase.Ready
                },
                error = event.message,
            ),
        ).reduction()

        ProfileEvent.RetryBadges -> state.beginBadgesLoad()
        is ProfileEvent.OpenBadge -> state.copy(badgeDetail = event.badge).reduction()
        ProfileEvent.CloseBadge -> state.copy(badgeDetail = null).reduction()
        ProfileEvent.OpenBadgeCatalog -> onOpenBadgeCatalog(state)
        ProfileEvent.CloseBadgeCatalog -> state.copy(badgeCatalog = null).reduction()
        is ProfileEvent.BadgeCatalogLoaded -> state.copy(
            badgeCatalog = ProfileBadgeCatalog(
                items = event.badges,
                phase = ProfileSectionPhase.Ready,
                error = null,
                total = event.total,
            ),
        ).reduction()

        is ProfileEvent.BadgeCatalogFailed -> {
            val catalog = state.badgeCatalog ?: return state.reduction()
            state.copy(
                badgeCatalog = catalog.copy(
                    phase = if (catalog.items.isEmpty()) {
                        ProfileSectionPhase.Error
                    } else {
                        ProfileSectionPhase.Ready
                    },
                    error = event.message,
                ),
            ).reduction()
        }

        ProfileEvent.RetryBadgeCatalog -> onOpenBadgeCatalog(state)
        is ProfileEvent.OpenFollowList -> ProfileFollowReducer.onOpenFollowList(state, event.kind)
        ProfileEvent.CloseFollowList -> state.copy(followList = null).reduction()
        is ProfileEvent.FollowListLoaded -> ProfileFollowReducer.onFollowListLoaded(state, event)
        is ProfileEvent.FollowListFailed -> ProfileFollowReducer.onFollowListFailed(state, event)
        ProfileEvent.LoadMoreFollowList -> ProfileFollowReducer.onLoadMoreFollowList(state)
        is ProfileEvent.OpenFollowUser -> ProfileFollowReducer.onOpenFollowUser(state, event.userId)
        ProfileEvent.OpenPendingPosts -> ProfileExtrasReducer.onOpenPendingPosts(state)
        is ProfileEvent.PendingPostsLoaded ->
            ProfileExtrasReducer.onPendingPostsLoaded(state, event.posts)

        is ProfileEvent.PendingPostsFailed ->
            ProfileExtrasReducer.onPendingPostsFailed(state, event.message)

        is ProfileEvent.WithdrawPendingPost ->
            ProfileExtrasReducer.onWithdrawPendingPost(state, event.reviewableId)

        is ProfileEvent.PendingPostWithdrawn ->
            ProfileExtrasReducer.onPendingPostWithdrawn(state, event.reviewableId)

        is ProfileEvent.PendingPostWithdrawFailed -> ProfileExtrasReducer.onPendingPostWithdrawFailed(
            state,
            event.reviewableId,
            event.message,
        )

        ProfileEvent.LoadStatsPrefs -> state.reduction(ProfileEffect.LoadStatsPrefs)
        is ProfileEvent.StatsPrefsLoaded ->
            ProfileExtrasReducer.onStatsPrefsLoaded(state, event.prefs)

        ProfileEvent.OpenStatsEditor -> ProfileExtrasReducer.onOpenStatsEditor(state)
        ProfileEvent.CloseStatsEditor -> ProfileExtrasReducer.onCloseStatsEditor(state)
        is ProfileEvent.ToggleStat -> ProfileExtrasReducer.onToggleStat(state, event.key)
        ProfileEvent.ResetStats -> ProfileExtrasReducer.onResetStats(state)
        ProfileEvent.SaveStats -> ProfileExtrasReducer.onSaveStats(state)
        is ProfileEvent.StatsSaved -> ProfileExtrasReducer.onStatsSaved(state, event.prefs)
        is ProfileEvent.StatsSaveFailed ->
            ProfileExtrasReducer.onStatsSaveFailed(state, event.message)

        ProfileEvent.LoadMore -> ProfileSectionReducer.onLoadMore(state)
        ProfileEvent.Retry -> ProfileSectionReducer.onRetry(state)
        ProfileEvent.DismissBanner -> state.copy(bannerMessage = null).reduction()
        is ProfileEvent.OpenTopic -> ProfileSectionReducer.onOpenTopic(state, event.topicId)

        ProfileEvent.OpenEditProfile -> ProfileEditReducer.onOpenEditProfile(state)
        ProfileEvent.CloseEditProfile -> ProfileEditReducer.onCloseEditProfile(state)
        is ProfileEvent.EditNicknameChanged -> state.editField {
            copy(nickname = event.value, error = null)
        }

        is ProfileEvent.EditIntroChanged -> state.editField {
            copy(intro = event.value, error = null)
        }

        is ProfileEvent.EditSexChanged -> state.editField {
            copy(sex = event.sex.coerceIn(0, 2), error = null)
        }

        is ProfileEvent.EditBirthdayChanged -> state.editField {
            copy(birthdayLabel = event.value, error = null)
        }

        ProfileEvent.SubmitProfileEdit -> ProfileEditReducer.onSubmitProfileEdit(state)
        is ProfileEvent.ProfileEditSucceeded -> ProfileEditReducer.onProfileEditSucceeded(state, event.message)
        is ProfileEvent.ProfileEditFailed -> state.editField {
            copy(saving = false, error = event.message.ifBlank { "保存资料失败" })
        }

        ProfileEvent.UploadAvatar -> ProfileEditReducer.onUploadAvatar(state)
        is ProfileEvent.AvatarUploadSucceeded -> ProfileEditReducer.onAvatarUploadSucceeded(state, event.url)
        is ProfileEvent.AvatarUploadFailed -> state.copy(
            avatarUploading = false,
            avatarError = event.message.ifBlank { "上传头像失败" },
            bannerMessage = event.message.ifBlank { "上传头像失败" },
        ).reduction()
    }

    private fun onProfileLoaded(state: ProfileState, profile: Profile): ProfileReduction {
        if (!profile.hasIdentity) {
            return state.copy(
                profile = profile,
                phase = ProfilePhase.Empty,
                errorMessage = null,
                bannerMessage = null,
            ).reduction()
        }
        val next = state.copy(
            profile = profile,
            phase = ProfilePhase.Ready,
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
                ?: ProfilePendingList(),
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

    private fun ProfileState.beginBadgesLoad(): ProfileReduction {
        val profile = profile ?: return reduction()
        if (profile.origin != ProfileOrigin.Full || !profile.supportsBadges) {
            return reduction()
        }
        if (badges.phase == ProfileSectionPhase.Loading ||
            badges.phase == ProfileSectionPhase.LoadingMore
        ) {
            return reduction()
        }
        return copy(
            badges = badges.copy(phase = ProfileSectionPhase.Loading, error = null),
        ).reduction(ProfileEffect.LoadBadges(sourceId, userId))
    }

    /** Opens the catalog sheet and performs one real `/badges.json` read. */

    private fun onOpenBadgeCatalog(state: ProfileState): ProfileReduction {
        if (state.profile?.supportsBadgeCatalog != true) return state.reduction()
        // Ownership labels come from the earned list; never open before it is known.
        if (state.badges.phase != ProfileSectionPhase.Ready) return state.reduction()
        val current = state.badgeCatalog
        if (current != null &&
            current.phase != ProfileSectionPhase.Error &&
            current.phase != ProfileSectionPhase.Idle
        ) {
            return state.reduction()
        }
        return state.copy(
            badgeCatalog = ProfileBadgeCatalog(phase = ProfileSectionPhase.Loading),
        ).reduction(ProfileEffect.LoadBadgeCatalog(state.sourceId))
    }

    private fun onProfileLoadFailed(state: ProfileState, message: String): ProfileReduction {
        if (state.profile?.hasIdentity == true && state.phase == ProfilePhase.Refreshing) {
            // Keep the last real profile on screen; a refresh failure is a banner.
            return state.copy(
                phase = ProfilePhase.Ready,
                bannerMessage = message.ifBlank { "刷新用户主页失败" },
            ).reduction()
        }
        return state.copy(
            phase = ProfilePhase.Error,
            errorMessage = message.ifBlank { "加载用户主页失败" },
            profile = null,
        ).reduction()
    }

    private fun onRefresh(state: ProfileState): ProfileReduction {
        if (state.phase == ProfilePhase.Unsupported) return state.reduction()
        val next = state.copy(
            phase = if (state.profile?.hasIdentity == true) {
                ProfilePhase.Refreshing
            } else {
                ProfilePhase.Loading
            },
            errorMessage = null,
            bannerMessage = null,
        )
        return next.reduction(ProfileEffect.LoadProfile(state.sourceId, state.userId))
    }

    private fun onToggleFollow(state: ProfileState): ProfileReduction {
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
            followRollback = ProfileFollowRollback(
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
                ProfileEffect.Follow(state.sourceId, state.userId)
            } else {
                ProfileEffect.Unfollow(state.sourceId, state.userId)
            },
        )
    }

    private fun onFollowFailed(state: ProfileState, message: String): ProfileReduction {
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

    private fun onBlockClicked(state: ProfileState): ProfileReduction {
        if (state.isBlocked || state.blockPending || state.isCurrentUser) return state.reduction()
        return state.copy(
            blockPending = true,
            bannerMessage = null,
        ).reduction(ProfileEffect.Block(state.sourceId, state.userId))
    }

    private fun onReportUser(state: ProfileState): ProfileReduction {
        val profile = state.profile ?: return state.reduction()
        if (!profile.canReport || state.isCurrentUser) return state.reduction()
        return state.copy(bannerMessage = null)
            .reduction(ProfileEffect.Report(state.sourceId, state.userId))
    }
}

internal fun ProfileState.load(): ProfileReduction = copy(
    phase = ProfilePhase.Loading,
    errorMessage = null,
    bannerMessage = null,
).reduction(ProfileEffect.LoadProfile(sourceId, userId))
