package ai.saniou.thread.v2.profile

import ai.saniou.thread.data.paging.InvalidPageToken
import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ProfileEffectV2]s and owns the profile state.
 *
 * Each section has its own job so switching tabs cannot cancel the profile read,
 * and a slow summary never blocks authored topics. The reducer stays pure.
 */
class ProfileStoreV2(
    private val dependencies: ProfileDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ProfileStateV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ProfileStateV2> = mutableState.asStateFlow()

    private var started = false
    private var profileJob: Job? = null
    private var summaryJob: Job? = null
    private var topicsJob: Job? = null
    private var repliesJob: Job? = null
    private var activityJob: Job? = null
    private var badgesJob: Job? = null
    private var badgeCatalogJob: Job? = null
    private var followListJob: Job? = null
    private var pendingJob: Job? = null
    private var withdrawJob: Job? = null
    private var statsJob: Job? = null

    fun start() {
        if (started) return
        started = true
        dispatch(ProfileEventV2.Load)
        // The stat preference is local, so it loads alongside the profile and never waits for a
        // server round trip; a page without it just shows the default set.
        dispatch(ProfileEventV2.LoadStatsPrefs)
    }

    fun stop() {
        profileJob?.cancel()
        summaryJob?.cancel()
        topicsJob?.cancel()
        repliesJob?.cancel()
        activityJob?.cancel()
        badgesJob?.cancel()
        badgeCatalogJob?.cancel()
        followListJob?.cancel()
        pendingJob?.cancel()
        withdrawJob?.cancel()
        statsJob?.cancel()
    }

    fun dispatch(event: ProfileEventV2) {
        val reduction = ProfileReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ProfileEffectV2) {
        when (effect) {
            is ProfileEffectV2.LoadProfile -> loadProfile(effect)
            is ProfileEffectV2.LoadSummary -> loadSummary(effect)
            is ProfileEffectV2.LoadTopics -> loadTopics(effect)
            is ProfileEffectV2.LoadActions -> loadActions(effect)
            is ProfileEffectV2.LoadPendingPosts -> loadPendingPosts(effect)
            is ProfileEffectV2.WithdrawPendingPost -> withdrawPendingPost(effect)
            ProfileEffectV2.LoadStatsPrefs -> loadStatsPrefs()
            is ProfileEffectV2.SaveStatsPrefs -> saveStatsPrefs(effect)
            is ProfileEffectV2.LoadBadges -> loadBadges(effect)
            is ProfileEffectV2.LoadBadgeCatalog -> loadBadgeCatalog(effect)
            is ProfileEffectV2.LoadFollowList -> loadFollowList(effect)
            is ProfileEffectV2.OpenUser -> dependencies.openUser(effect.sourceId, effect.userId)
            is ProfileEffectV2.Follow -> follow(effect)
            is ProfileEffectV2.Unfollow -> unfollow(effect)
            is ProfileEffectV2.Block -> block(effect)
            is ProfileEffectV2.Report -> report(effect)
            is ProfileEffectV2.CopyId -> dependencies.copyId(effect.text)
            is ProfileEffectV2.OpenThread -> dependencies.openThread(effect.sourceId, effect.topicId)
            is ProfileEffectV2.SaveProfile -> saveProfile(effect)
            is ProfileEffectV2.UploadAvatar -> uploadAvatar(effect)
        }
    }

    private fun loadProfile(effect: ProfileEffectV2.LoadProfile) {
        profileJob?.cancel()
        profileJob = scope.launch {
            dependencies.load(effect.sourceId, effect.userId).fold(
                onSuccess = { profile ->
                    dispatch(ProfileEventV2.ProfileLoaded(profile))
                },
                onFailure = { error ->
                    dispatch(
                        if (error is ProfileUnsupportedExceptionV2) {
                            ProfileEventV2.ProfileUnsupported
                        } else {
                            ProfileEventV2.ProfileLoadFailed(
                                error.message ?: "加载用户主页失败",
                            )
                        },
                    )
                },
            )
        }
    }

    private fun loadSummary(effect: ProfileEffectV2.LoadSummary) {
        summaryJob?.cancel()
        summaryJob = scope.launch {
            dependencies.summary(effect.sourceId, effect.userId).fold(
                onSuccess = { summary -> dispatch(ProfileEventV2.SummaryLoaded(summary)) },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.SummaryFailed(error.message ?: "加载用户摘要失败"),
                    )
                },
            )
        }
    }

    private fun loadTopics(effect: ProfileEffectV2.LoadTopics) {
        topicsJob?.cancel()
        topicsJob = scope.launch {
            dependencies.topics(effect.sourceId, effect.userId, effect.anchor).fold(
                onSuccess = { page ->
                    dispatch(
                        ProfileEventV2.TopicsLoaded(
                            append = effect.append,
                            data = page,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.TopicsFailed(
                            append = effect.append,
                            message = error.message ?: "加载用户主题失败",
                            staleToken = error.isStaleToken(),
                        ),
                    )
                },
            )
        }
    }

    private fun loadActions(effect: ProfileEffectV2.LoadActions) {
        val slice = effect.slice
        val job = scope.launch {
            // A plugin slice is a different endpoint, so it goes through its own port method
            // instead of `actions()`; the event still lands on the same list so the page keeps
            // one row renderer and one paging footer.
            val result = if (slice != null) {
                dependencies.activitySlice(
                    sourceId = effect.sourceId,
                    userId = effect.userId,
                    slice = slice,
                    anchor = effect.anchor,
                )
            } else {
                dependencies.actions(
                    sourceId = effect.sourceId,
                    userId = effect.userId,
                    tab = effect.tab,
                    filter = effect.filter,
                    anchor = effect.anchor,
                )
            }
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        ProfileEventV2.ActionsLoaded(
                            tab = effect.tab,
                            append = effect.append,
                            filter = effect.filter,
                            data = page,
                            slice = slice,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.ActionsFailed(
                            tab = effect.tab,
                            append = effect.append,
                            filter = effect.filter,
                            message = error.message ?: "加载用户动态失败",
                            staleToken = error.isStaleToken(),
                            slice = slice,
                        ),
                    )
                },
            )
        }
        if (effect.tab == ProfileTabV2.Replies) {
            repliesJob?.cancel()
            repliesJob = job
        } else {
            activityJob?.cancel()
            activityJob = job
        }
    }

    private fun loadPendingPosts(effect: ProfileEffectV2.LoadPendingPosts) {
        pendingJob?.cancel()
        pendingJob = scope.launch {
            dependencies.pendingPosts(effect.sourceId, effect.userId).fold(
                onSuccess = { posts -> dispatch(ProfileEventV2.PendingPostsLoaded(posts)) },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.PendingPostsFailed(
                            error.message ?: "加载待审内容失败",
                        ),
                    )
                },
            )
        }
    }

    private fun withdrawPendingPost(effect: ProfileEffectV2.WithdrawPendingPost) {
        withdrawJob?.cancel()
        withdrawJob = scope.launch {
            dependencies.withdrawPendingPost(
                sourceId = effect.sourceId,
                userId = effect.userId,
                reviewableId = effect.reviewableId,
            ).fold(
                onSuccess = {
                    dispatch(ProfileEventV2.PendingPostWithdrawn(effect.reviewableId))
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.PendingPostWithdrawFailed(
                            reviewableId = effect.reviewableId,
                            message = error.message ?: "撤回失败",
                        ),
                    )
                },
            )
        }
    }

    /**
     * Reads the stored local preference.
     *
     * A read failure is silent: the defaults are what the page already shows, and a banner about
     * a display preference would be noise. Nothing is written back, so a corrupt value is not
     * silently replaced.
     */
    private fun loadStatsPrefs() {
        statsJob?.cancel()
        statsJob = scope.launch {
            dependencies.loadStatsPrefs().onSuccess { prefs ->
                dispatch(ProfileEventV2.StatsPrefsLoaded(prefs))
            }
        }
    }

    private fun saveStatsPrefs(effect: ProfileEffectV2.SaveStatsPrefs) {
        statsJob?.cancel()
        statsJob = scope.launch {
            dependencies.saveStatsPrefs(effect.prefs).fold(
                onSuccess = { dispatch(ProfileEventV2.StatsSaved(effect.prefs)) },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.StatsSaveFailed(
                            error.message ?: "保存统计项失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadBadges(effect: ProfileEffectV2.LoadBadges) {
        badgesJob?.cancel()
        badgesJob = scope.launch {
            dependencies.badges(effect.sourceId, effect.userId).fold(
                onSuccess = { badges ->
                    dispatch(ProfileEventV2.BadgesLoaded(badges))
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.BadgesFailed(error.message ?: "加载用户徽章失败"),
                    )
                },
            )
        }
    }

    private fun loadBadgeCatalog(effect: ProfileEffectV2.LoadBadgeCatalog) {
        badgeCatalogJob?.cancel()
        badgeCatalogJob = scope.launch {
            dependencies.badgeCatalog(effect.sourceId).fold(
                onSuccess = { catalog ->
                    dispatch(
                        ProfileEventV2.BadgeCatalogLoaded(
                            badges = catalog.items,
                            total = catalog.total,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.BadgeCatalogFailed(
                            error.message ?: "加载徽章目录失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadFollowList(effect: ProfileEffectV2.LoadFollowList) {
        followListJob?.cancel()
        followListJob = scope.launch {
            val result = when (effect.kind) {
                ProfileFollowKindV2.Followers ->
                    dependencies.followers(effect.sourceId, effect.userId, effect.anchor)

                ProfileFollowKindV2.Following ->
                    dependencies.following(effect.sourceId, effect.userId, effect.anchor)
            }
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        ProfileEventV2.FollowListLoaded(
                            kind = effect.kind,
                            append = effect.append,
                            data = page,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEventV2.FollowListFailed(
                            kind = effect.kind,
                            append = effect.append,
                            message = error.message ?: "加载关注列表失败",
                            staleToken = error.isStaleToken(),
                        ),
                    )
                },
            )
        }
    }

    private fun follow(effect: ProfileEffectV2.Follow) {        scope.launch {
            dependencies.follow(effect.sourceId, effect.userId).fold(
                onSuccess = { message ->
                    dispatch(ProfileEventV2.FollowSucceeded(message))
                },
                onFailure = { error ->
                    dispatch(ProfileEventV2.FollowFailed(error.message ?: "关注失败"))
                },
            )
        }
    }

    private fun unfollow(effect: ProfileEffectV2.Unfollow) {
        scope.launch {
            dependencies.unfollow(effect.sourceId, effect.userId).fold(
                onSuccess = { message ->
                    dispatch(ProfileEventV2.FollowSucceeded(message))
                },
                onFailure = { error ->
                    dispatch(ProfileEventV2.FollowFailed(error.message ?: "取消关注失败"))
                },
            )
        }
    }

    private fun block(effect: ProfileEffectV2.Block) {
        scope.launch {
            dependencies.block(effect.sourceId, effect.userId).fold(
                onSuccess = { dispatch(ProfileEventV2.BlockSucceeded) },
                onFailure = { error ->
                    dispatch(ProfileEventV2.BlockFailed(error.message ?: "屏蔽失败"))
                },
            )
        }
    }

    private fun report(effect: ProfileEffectV2.Report) {
        scope.launch {
            dependencies.report(effect.sourceId, effect.userId).fold(
                onSuccess = { dispatch(ProfileEventV2.ReportSucceeded) },
                onFailure = { error ->
                    dispatch(ProfileEventV2.ReportFailed(error.message ?: "举报失败"))
                },
            )
        }
    }

    private fun saveProfile(effect: ProfileEffectV2.SaveProfile) {
        scope.launch {
            dependencies.updateProfile(
                sourceId = effect.sourceId,
                userId = effect.userId,
                nickname = effect.nickname,
                intro = effect.intro,
                sex = effect.sex,
                birthdayTimeSec = effect.birthdayTimeSec,
            ).fold(
                onSuccess = { dispatch(ProfileEventV2.ProfileEditSucceeded(null)) },
                onFailure = { error ->
                    dispatch(ProfileEventV2.ProfileEditFailed(error.message ?: "保存资料失败"))
                },
            )
        }
    }

    private fun uploadAvatar(effect: ProfileEffectV2.UploadAvatar) {
        scope.launch {
            dependencies.uploadAvatar(effect.sourceId, effect.userId).fold(
                onSuccess = { url -> dispatch(ProfileEventV2.AvatarUploadSucceeded(url)) },
                onFailure = { error ->
                    dispatch(ProfileEventV2.AvatarUploadFailed(error.message ?: "上传头像失败"))
                },
            )
        }
    }
}

/** Decode failure and a query mismatch both mean "restart", never "reuse". */
private fun Throwable.isStaleToken(): Boolean =
    this is StalePageToken || this is InvalidPageToken
