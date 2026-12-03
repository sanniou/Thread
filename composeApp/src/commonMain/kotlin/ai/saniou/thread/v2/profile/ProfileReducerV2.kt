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
 */
object ProfileReducerV2 {

    /** Discourse user-actions filter `5` is the replies/posts stream. */
    private const val REPLIES_FILTER = "5"

    fun reduce(state: ProfileStateV2, event: ProfileEventV2): ProfileReductionV2 = when (event) {
        ProfileEventV2.Load -> state.load()
        is ProfileEventV2.ProfileLoaded -> onProfileLoaded(state, event.profile)
        is ProfileEventV2.ProfileLoadFailed -> onProfileLoadFailed(state, event.message)
        ProfileEventV2.ProfileUnsupported -> state.copy(
            phase = ProfilePhaseV2.Unsupported,
            profile = null,
            errorMessage = null,
            bannerMessage = null,
        ).reduction()

        ProfileEventV2.Refresh -> onRefresh(state)
        is ProfileEventV2.SelectTab -> onSelectTab(state, event.tab)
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

        is ProfileEventV2.TopicsLoaded -> onTopicsLoaded(state, event)
        is ProfileEventV2.TopicsFailed -> onTopicsFailed(state, event)
        is ProfileEventV2.ActionsLoaded -> onActionsLoaded(state, event)
        is ProfileEventV2.ActionsFailed -> onActionsFailed(state, event)
        ProfileEventV2.LoadMore -> onLoadMore(state)
        ProfileEventV2.Retry -> onRetry(state)
        ProfileEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
        is ProfileEventV2.OpenTopic -> onOpenTopic(state, event.topicId)
    }

    private fun ProfileStateV2.load(): ProfileReductionV2 = copy(
        phase = ProfilePhaseV2.Loading,
        errorMessage = null,
        bannerMessage = null,
    ).reduction(ProfileEffectV2.LoadProfile(sourceId, userId))

    /**
     * Loads the first page of whichever tab is active. A refresh keeps the old
     * rows visible until the new page lands because only the phase changes.
     */
    private fun ProfileStateV2.beginActiveTabLoad(): ProfileReductionV2 {
        val profile = profile ?: return reduction()
        if (profile.origin != ProfileOriginV2.Full) return reduction()
        return when (activeTab) {
            ProfileTabV2.Summary -> copy(
                summaryPhase = ProfileSectionPhaseV2.Loading,
                summaryError = null,
            ).reduction(ProfileEffectV2.LoadSummary(sourceId, userId))

            ProfileTabV2.Topics -> copy(
                topics = topics.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
            ).reduction(
                ProfileEffectV2.LoadTopics(
                    sourceId = sourceId,
                    userId = userId,
                    page = 0,
                    append = false,
                ),
            )

            ProfileTabV2.Replies -> copy(
                replies = replies.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
            ).reduction(
                ProfileEffectV2.LoadActions(
                    sourceId = sourceId,
                    userId = userId,
                    tab = ProfileTabV2.Replies,
                    filter = REPLIES_FILTER,
                    offset = 0,
                    append = false,
                ),
            )

            ProfileTabV2.Activity -> copy(
                activity = activity.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
            ).reduction(
                ProfileEffectV2.LoadActions(
                    sourceId = sourceId,
                    userId = userId,
                    tab = ProfileTabV2.Activity,
                    filter = null,
                    offset = 0,
                    append = false,
                ),
            )
        }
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
            errorMessage = null,
        )
        return next.beginActiveTabLoad()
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

    private fun onSelectTab(state: ProfileStateV2, tab: ProfileTabV2): ProfileReductionV2 {
        if (state.activeTab == tab) return state.reduction()
        val next = state.copy(activeTab = tab)
        if (next.profile?.origin != ProfileOriginV2.Full) return next.reduction()
        return when (tab) {
            ProfileTabV2.Summary -> if (
                next.summaryPhase == ProfileSectionPhaseV2.Idle ||
                next.summaryPhase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    summaryPhase = ProfileSectionPhaseV2.Loading,
                    summaryError = null,
                ).reduction(ProfileEffectV2.LoadSummary(next.sourceId, next.userId))
            } else {
                next.reduction()
            }

            ProfileTabV2.Topics -> if (
                next.topics.phase == ProfileSectionPhaseV2.Idle ||
                next.topics.phase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    topics = next.topics.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadTopics(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        page = 0,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }

            ProfileTabV2.Replies -> if (
                next.replies.phase == ProfileSectionPhaseV2.Idle ||
                next.replies.phase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    replies = next.replies.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadActions(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        tab = ProfileTabV2.Replies,
                        filter = REPLIES_FILTER,
                        offset = 0,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }

            ProfileTabV2.Activity -> if (
                next.activity.phase == ProfileSectionPhaseV2.Idle ||
                next.activity.phase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    activity = next.activity.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadActions(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        tab = ProfileTabV2.Activity,
                        filter = null,
                        offset = 0,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }
        }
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

    private fun onTopicsLoaded(
        state: ProfileStateV2,
        event: ProfileEventV2.TopicsLoaded,
    ): ProfileReductionV2 {
        val items = if (event.append) {
            (state.topics.items + event.data.items).distinctBy { it.id }
        } else {
            event.data.items
        }
        val nextPage = if (event.append && event.data.items.isEmpty()) null else event.data.nextPage
        return state.copy(
            topics = ProfileTopicListV2(
                items = items,
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
                nextPage = nextPage,
            ),
        ).reduction()
    }

    private fun onTopicsFailed(
        state: ProfileStateV2,
        event: ProfileEventV2.TopicsFailed,
    ): ProfileReductionV2 {
        val keepRows = event.append && state.topics.items.isNotEmpty()
        return state.copy(
            topics = state.topics.copy(
                items = if (event.append) state.topics.items else emptyList(),
                phase = if (keepRows) {
                    ProfileSectionPhaseV2.Ready
                } else {
                    ProfileSectionPhaseV2.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    private fun onActionsLoaded(
        state: ProfileStateV2,
        event: ProfileEventV2.ActionsLoaded,
    ): ProfileReductionV2 {
        val current = state.actionList(event.tab) ?: return state.reduction()
        val items = if (event.append) {
            (current.items + event.data.items).distinctBy { it.id }
        } else {
            event.data.items
        }
        val nextOffset = if (event.append && event.data.items.isEmpty()) {
            null
        } else {
            event.data.nextOffset
        }
        return state.withActionList(
            event.tab,
            ProfileActionListV2(
                items = items,
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
                nextOffset = nextOffset,
            ),
        ).reduction()
    }

    private fun onActionsFailed(
        state: ProfileStateV2,
        event: ProfileEventV2.ActionsFailed,
    ): ProfileReductionV2 {
        val current = state.actionList(event.tab) ?: return state.reduction()
        val keepRows = event.append && current.items.isNotEmpty()
        return state.withActionList(
            event.tab,
            current.copy(
                items = if (event.append) current.items else emptyList(),
                phase = if (keepRows) {
                    ProfileSectionPhaseV2.Ready
                } else {
                    ProfileSectionPhaseV2.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    private fun onLoadMore(state: ProfileStateV2): ProfileReductionV2 {
        if (state.profile?.origin != ProfileOriginV2.Full) return state.reduction()
        return when (state.activeTab) {
            ProfileTabV2.Topics -> {
                val next = state.topics.nextPage ?: return state.reduction()
                if (state.topics.phase != ProfileSectionPhaseV2.Ready) return state.reduction()
                state.copy(
                    topics = state.topics.copy(
                        phase = ProfileSectionPhaseV2.LoadingMore,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadTopics(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        page = next,
                        append = true,
                    ),
                )
            }

            ProfileTabV2.Replies, ProfileTabV2.Activity -> {
                val list = state.actionList(state.activeTab) ?: return state.reduction()
                val next = list.nextOffset ?: return state.reduction()
                if (list.phase != ProfileSectionPhaseV2.Ready) return state.reduction()
                state.withActionList(
                    state.activeTab,
                    list.copy(phase = ProfileSectionPhaseV2.LoadingMore, error = null),
                ).reduction(
                    ProfileEffectV2.LoadActions(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        tab = state.activeTab,
                        filter = if (state.activeTab == ProfileTabV2.Replies) REPLIES_FILTER else null,
                        offset = next,
                        append = true,
                    ),
                )
            }

            ProfileTabV2.Summary -> state.reduction()
        }
    }

    private fun onRetry(state: ProfileStateV2): ProfileReductionV2 {
        if (state.phase == ProfilePhaseV2.Error ||
            state.phase == ProfilePhaseV2.Empty ||
            state.phase == ProfilePhaseV2.Unsupported
        ) {
            // Unsupported is retried too: a runtime source registration can appear
            // after the first read, and the adapter is the authority on capability.
            return state.load()
        }
        if (state.profile?.origin != ProfileOriginV2.Full) return state.reduction()

        return when (state.activeTab) {
            ProfileTabV2.Summary -> if (state.summaryPhase == ProfileSectionPhaseV2.Error) {
                state.copy(
                    summaryPhase = ProfileSectionPhaseV2.Loading,
                    summaryError = null,
                ).reduction(ProfileEffectV2.LoadSummary(state.sourceId, state.userId))
            } else {
                state.reduction()
            }

            ProfileTabV2.Topics -> when {
                state.topics.phase == ProfileSectionPhaseV2.Error -> state.copy(
                    topics = state.topics.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadTopics(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        page = 0,
                        append = false,
                    ),
                )

                state.topics.error != null && state.topics.items.isNotEmpty() ->
                    onLoadMore(state)

                else -> state.reduction()
            }

            ProfileTabV2.Replies, ProfileTabV2.Activity -> {
                val list = state.actionList(state.activeTab) ?: return state.reduction()
                when {
                    list.phase == ProfileSectionPhaseV2.Error -> state.withActionList(
                        state.activeTab,
                        list.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
                    ).reduction(
                        ProfileEffectV2.LoadActions(
                            sourceId = state.sourceId,
                            userId = state.userId,
                            tab = state.activeTab,
                            filter = if (state.activeTab == ProfileTabV2.Replies) {
                                REPLIES_FILTER
                            } else {
                                null
                            },
                            offset = 0,
                            append = false,
                        ),
                    )

                    list.error != null && list.items.isNotEmpty() -> onLoadMore(state)
                    else -> state.reduction()
                }
            }
        }
    }

    private fun onOpenTopic(state: ProfileStateV2, topicId: String): ProfileReductionV2 {
        if (topicId.isBlank()) return state.reduction()
        return state.reduction(ProfileEffectV2.OpenThread(state.sourceId, topicId))
    }

    private fun ProfileStateV2.withActionList(
        tab: ProfileTabV2,
        list: ProfileActionListV2,
    ): ProfileStateV2 = when (tab) {
        ProfileTabV2.Replies -> copy(replies = list)
        ProfileTabV2.Activity -> copy(activity = list)
        ProfileTabV2.Summary, ProfileTabV2.Topics -> this
    }

    private fun ProfileStateV2.reduction(vararg effects: ProfileEffectV2): ProfileReductionV2 =
        ProfileReductionV2(this, effects.toList())

    private fun ProfileStateV2.reduction(effects: List<ProfileEffectV2>): ProfileReductionV2 =
        ProfileReductionV2(this, effects)
}
