package ai.saniou.thread.feature.profile

import ai.saniou.thread.data.paging.InvalidPageToken
import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ProfileEffect]s and owns the profile state.
 *
 * Each section has its own job so switching tabs cannot cancel the profile read,
 * and a slow summary never blocks authored topics. The reducer stays pure.
 */
class ProfileStore(
    private val dependencies: ProfileDependencies,
    private val scope: CoroutineScope,
    initialState: ProfileState,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ProfileState> = mutableState.asStateFlow()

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
        dispatch(ProfileEvent.Load)
        // The stat preference is local, so it loads alongside the profile and never waits for a
        // server round trip; a page without it just shows the default set.
        dispatch(ProfileEvent.LoadStatsPrefs)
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

    fun dispatch(event: ProfileEvent) {
        val reduction = ProfileReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ProfileEffect) {
        when (effect) {
            is ProfileEffect.LoadProfile -> loadProfile(effect)
            is ProfileEffect.LoadSummary -> loadSummary(effect)
            is ProfileEffect.LoadTopics -> loadTopics(effect)
            is ProfileEffect.LoadActions -> loadActions(effect)
            is ProfileEffect.LoadPendingPosts -> loadPendingPosts(effect)
            is ProfileEffect.WithdrawPendingPost -> withdrawPendingPost(effect)
            ProfileEffect.LoadStatsPrefs -> loadStatsPrefs()
            is ProfileEffect.SaveStatsPrefs -> saveStatsPrefs(effect)
            is ProfileEffect.LoadBadges -> loadBadges(effect)
            is ProfileEffect.LoadBadgeCatalog -> loadBadgeCatalog(effect)
            is ProfileEffect.LoadFollowList -> loadFollowList(effect)
            is ProfileEffect.OpenUser -> dependencies.openUser(effect.sourceId, effect.userId)
            is ProfileEffect.Follow -> follow(effect)
            is ProfileEffect.Unfollow -> unfollow(effect)
            is ProfileEffect.Block -> block(effect)
            is ProfileEffect.Report -> report(effect)
            is ProfileEffect.CopyId -> dependencies.copyId(effect.text)
            is ProfileEffect.OpenThread -> dependencies.openThread(effect.sourceId, effect.topicId)
            is ProfileEffect.SaveProfile -> saveProfile(effect)
            is ProfileEffect.UploadAvatar -> uploadAvatar(effect)
        }
    }

    private fun loadProfile(effect: ProfileEffect.LoadProfile) {
        profileJob?.cancel()
        profileJob = scope.launch {
            dependencies.load(effect.sourceId, effect.userId).fold(
                onSuccess = { profile ->
                    dispatch(ProfileEvent.ProfileLoaded(profile))
                },
                onFailure = { error ->
                    dispatch(
                        if (error is ProfileUnsupportedException) {
                            ProfileEvent.ProfileUnsupported
                        } else {
                            ProfileEvent.ProfileLoadFailed(
                                error.message ?: "加载用户主页失败",
                            )
                        },
                    )
                },
            )
        }
    }

    private fun loadSummary(effect: ProfileEffect.LoadSummary) {
        summaryJob?.cancel()
        summaryJob = scope.launch {
            dependencies.summary(effect.sourceId, effect.userId).fold(
                onSuccess = { summary -> dispatch(ProfileEvent.SummaryLoaded(summary)) },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.SummaryFailed(error.message ?: "加载用户摘要失败"),
                    )
                },
            )
        }
    }

    private fun loadTopics(effect: ProfileEffect.LoadTopics) {
        topicsJob?.cancel()
        topicsJob = scope.launch {
            dependencies.topics(effect.sourceId, effect.userId, effect.anchor).fold(
                onSuccess = { page ->
                    dispatch(
                        ProfileEvent.TopicsLoaded(
                            append = effect.append,
                            data = page,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.TopicsFailed(
                            append = effect.append,
                            message = error.message ?: "加载用户主题失败",
                            staleToken = error.isStaleToken(),
                        ),
                    )
                },
            )
        }
    }

    private fun loadActions(effect: ProfileEffect.LoadActions) {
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
                        ProfileEvent.ActionsLoaded(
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
                        ProfileEvent.ActionsFailed(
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
        if (effect.tab == ProfileTab.Replies) {
            repliesJob?.cancel()
            repliesJob = job
        } else {
            activityJob?.cancel()
            activityJob = job
        }
    }

    private fun loadPendingPosts(effect: ProfileEffect.LoadPendingPosts) {
        pendingJob?.cancel()
        pendingJob = scope.launch {
            dependencies.pendingPosts(effect.sourceId, effect.userId).fold(
                onSuccess = { posts -> dispatch(ProfileEvent.PendingPostsLoaded(posts)) },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.PendingPostsFailed(
                            error.message ?: "加载待审内容失败",
                        ),
                    )
                },
            )
        }
    }

    private fun withdrawPendingPost(effect: ProfileEffect.WithdrawPendingPost) {
        withdrawJob?.cancel()
        withdrawJob = scope.launch {
            dependencies.withdrawPendingPost(
                sourceId = effect.sourceId,
                userId = effect.userId,
                reviewableId = effect.reviewableId,
            ).fold(
                onSuccess = {
                    dispatch(ProfileEvent.PendingPostWithdrawn(effect.reviewableId))
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.PendingPostWithdrawFailed(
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
                dispatch(ProfileEvent.StatsPrefsLoaded(prefs))
            }
        }
    }

    private fun saveStatsPrefs(effect: ProfileEffect.SaveStatsPrefs) {
        statsJob?.cancel()
        statsJob = scope.launch {
            dependencies.saveStatsPrefs(effect.prefs).fold(
                onSuccess = { dispatch(ProfileEvent.StatsSaved(effect.prefs)) },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.StatsSaveFailed(
                            error.message ?: "保存统计项失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadBadges(effect: ProfileEffect.LoadBadges) {
        badgesJob?.cancel()
        badgesJob = scope.launch {
            dependencies.badges(effect.sourceId, effect.userId).fold(
                onSuccess = { badges ->
                    dispatch(ProfileEvent.BadgesLoaded(badges))
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.BadgesFailed(error.message ?: "加载用户徽章失败"),
                    )
                },
            )
        }
    }

    private fun loadBadgeCatalog(effect: ProfileEffect.LoadBadgeCatalog) {
        badgeCatalogJob?.cancel()
        badgeCatalogJob = scope.launch {
            dependencies.badgeCatalog(effect.sourceId).fold(
                onSuccess = { catalog ->
                    dispatch(
                        ProfileEvent.BadgeCatalogLoaded(
                            badges = catalog.items,
                            total = catalog.total,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.BadgeCatalogFailed(
                            error.message ?: "加载徽章目录失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadFollowList(effect: ProfileEffect.LoadFollowList) {
        followListJob?.cancel()
        followListJob = scope.launch {
            val result = when (effect.kind) {
                ProfileFollowKind.Followers ->
                    dependencies.followers(effect.sourceId, effect.userId, effect.anchor)

                ProfileFollowKind.Following ->
                    dependencies.following(effect.sourceId, effect.userId, effect.anchor)
            }
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        ProfileEvent.FollowListLoaded(
                            kind = effect.kind,
                            append = effect.append,
                            data = page,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ProfileEvent.FollowListFailed(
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

    private fun follow(effect: ProfileEffect.Follow) {        scope.launch {
            dependencies.follow(effect.sourceId, effect.userId).fold(
                onSuccess = { message ->
                    dispatch(ProfileEvent.FollowSucceeded(message))
                },
                onFailure = { error ->
                    dispatch(ProfileEvent.FollowFailed(error.message ?: "关注失败"))
                },
            )
        }
    }

    private fun unfollow(effect: ProfileEffect.Unfollow) {
        scope.launch {
            dependencies.unfollow(effect.sourceId, effect.userId).fold(
                onSuccess = { message ->
                    dispatch(ProfileEvent.FollowSucceeded(message))
                },
                onFailure = { error ->
                    dispatch(ProfileEvent.FollowFailed(error.message ?: "取消关注失败"))
                },
            )
        }
    }

    private fun block(effect: ProfileEffect.Block) {
        scope.launch {
            dependencies.block(effect.sourceId, effect.userId).fold(
                onSuccess = { dispatch(ProfileEvent.BlockSucceeded) },
                onFailure = { error ->
                    dispatch(ProfileEvent.BlockFailed(error.message ?: "屏蔽失败"))
                },
            )
        }
    }

    private fun report(effect: ProfileEffect.Report) {
        scope.launch {
            dependencies.report(effect.sourceId, effect.userId).fold(
                onSuccess = { dispatch(ProfileEvent.ReportSucceeded) },
                onFailure = { error ->
                    dispatch(ProfileEvent.ReportFailed(error.message ?: "举报失败"))
                },
            )
        }
    }

    private fun saveProfile(effect: ProfileEffect.SaveProfile) {
        scope.launch {
            dependencies.updateProfile(
                sourceId = effect.sourceId,
                userId = effect.userId,
                nickname = effect.nickname,
                intro = effect.intro,
                sex = effect.sex,
                birthdayTimeSec = effect.birthdayTimeSec,
            ).fold(
                onSuccess = { dispatch(ProfileEvent.ProfileEditSucceeded(null)) },
                onFailure = { error ->
                    dispatch(ProfileEvent.ProfileEditFailed(error.message ?: "保存资料失败"))
                },
            )
        }
    }

    private fun uploadAvatar(effect: ProfileEffect.UploadAvatar) {
        scope.launch {
            dependencies.uploadAvatar(effect.sourceId, effect.userId).fold(
                onSuccess = { url -> dispatch(ProfileEvent.AvatarUploadSucceeded(url)) },
                onFailure = { error ->
                    dispatch(ProfileEvent.AvatarUploadFailed(error.message ?: "上传头像失败"))
                },
            )
        }
    }
}

/** Decode failure and a query mismatch both mean "restart", never "reuse". */
private fun Throwable.isStaleToken(): Boolean =
    this is StalePageToken || this is InvalidPageToken
