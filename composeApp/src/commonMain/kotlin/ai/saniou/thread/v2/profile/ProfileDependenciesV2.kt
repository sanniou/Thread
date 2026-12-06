package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.model.user.PendingPost
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * The narrow port the profile page needs. Wiring adapts `ConnectorRegistry` and
 * `SourceRepository` to this interface; tests and previews supply fakes.
 *
 * Every optional method defaults to a loud failure. A source that cannot serve a
 * section must surface that honestly instead of returning empty rows that look
 * like "no content".
 */
interface ProfileDependenciesV2 {
    suspend fun load(sourceId: String, userId: String): Result<ProfileV2>

    suspend fun follow(sourceId: String, userId: String): Result<String> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入关注"))

    suspend fun unfollow(sourceId: String, userId: String): Result<String> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入取消关注"))

    /**
     * Authored topics. [anchor] is `Start` for the first page and `After(previous
     * nextToken)` for load-more; the adapter keeps the connector page number.
     */
    suspend fun topics(
        sourceId: String,
        userId: String,
        anchor: PageAnchor = PageAnchor.Start,
    ): Result<ProfileTopicPageV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户主题列表"))

    suspend fun actions(
        sourceId: String,
        userId: String,
        tab: ProfileTabV2,
        filter: String?,
        anchor: PageAnchor = PageAnchor.Start,
    ): Result<ProfileActionPageV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户动态"))

    suspend fun summary(sourceId: String, userId: String): Result<ProfileSummaryV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户摘要"))

    /**
     * One page of a plugin activity slice (reactions / boosts / votes / solved).
     *
     * Only called for a slice present in [ProfileV2.activitySlices], so a source that cannot
     * page a slice never reaches the default failure. [anchor] stays opaque: the adapter asks
     * the connector for the first-page request and only re-anchors it.
     */
    suspend fun activitySlice(
        sourceId: String,
        userId: String,
        slice: UserHistorySlice,
        anchor: PageAnchor = PageAnchor.Start,
    ): Result<ProfileActionPageV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入该动态切片"))

    /**
     * Queued posts of the signed-in user; only requested when
     * [ProfileV2.canViewPendingPosts] is true. The list is not paged: the server returns the
     * whole queue.
     */
    suspend fun pendingPosts(sourceId: String, userId: String): Result<List<PendingPostV2>> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入待审内容"))

    /** Withdraws one queued post; only offered on the owner's own profile. */
    suspend fun withdrawPendingPost(
        sourceId: String,
        userId: String,
        reviewableId: String,
    ): Result<Unit> = Result.failure(ProfileUnsupportedExceptionV2("该来源未接入待审内容"))

    /** Earned badges; only requested when [ProfileV2.supportsBadges] is true. */
    suspend fun badges(sourceId: String, userId: String): Result<List<ProfileBadgeV2>> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户徽章"))

    /**
     * Site-wide badge catalog; only requested when [ProfileV2.supportsBadgeCatalog]
     * is true. Returns the catalog page as the connector reports it.
     */
    suspend fun badgeCatalog(sourceId: String): Result<ProfileBadgeCatalogV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入徽章目录"))

    /** Followers of the profile user; only requested when the source lists them. */
    suspend fun followers(
        sourceId: String,
        userId: String,
        anchor: PageAnchor = PageAnchor.Start,
    ): Result<ProfileFollowPageV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入关注者列表"))

    /** Users the profile user follows; only requested when the source lists them. */
    suspend fun following(
        sourceId: String,
        userId: String,
        anchor: PageAnchor = PageAnchor.Start,
    ): Result<ProfileFollowPageV2> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入关注列表"))

    /** Local content-block rule, never a server-side block. */
    suspend fun block(sourceId: String, userId: String): Result<Unit> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入屏蔽"))

    /** Reserved for sources that expose a real user-report endpoint. */
    suspend fun report(sourceId: String, userId: String): Result<Unit> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户举报"))

    /**
     * Writes the signed-in user's public profile. Sources without a relation
     * writer keep the default failure; the page only offers the action when
     * [ProfileV2.canEditProfile] is true.
     */
    suspend fun updateProfile(
        sourceId: String,
        userId: String,
        nickname: String,
        intro: String,
        sex: Int?,
        birthdayTimeSec: Long?,
    ): Result<Unit> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入资料编辑"))

    /**
     * Picks an image through the platform picker, uploads it as the user's
     * portrait and returns the new URL when the connector supplies one.
     * `null` means the picker was cancelled; cancel is not a failure.
     */
    suspend fun uploadAvatar(sourceId: String, userId: String): Result<String?> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入头像上传"))

    /**
     * Stored local stat-chip preference.
     *
     * This is a display preference, not server state: no reference client sends it anywhere
     * (CFluxDo keeps `profile_stats_config` in local storage). A host without persistence keeps
     * the defaults instead of pretending the choice was saved.
     */
    suspend fun loadStatsPrefs(): Result<ProfileStatsPrefsV2> = Result.success(
        ProfileStatsPrefsV2.Default,
    )

    suspend fun saveStatsPrefs(prefs: ProfileStatsPrefsV2): Result<Unit> =
        Result.failure(ProfileUnsupportedExceptionV2("该来源未接入统计项设置"))

    fun copyId(text: String) = Unit

    fun openThread(sourceId: String, topicId: String) = Unit

    /** Opens another user's profile from a follower/following row. */
    fun openUser(sourceId: String, userId: String) = Unit

    /** Honest empty port: the default host shows the unsupported page, not fake rows. */
    object Empty : ProfileDependenciesV2 {
        override suspend fun load(sourceId: String, userId: String): Result<ProfileV2> =
            Result.failure(ProfileUnsupportedExceptionV2())
    }
}

/**
 * A source with neither `UserProfileConnector` nor `UserRelationConnector`.
 * The store maps this exact type to the dedicated unsupported page.
 */
class ProfileUnsupportedExceptionV2(
    message: String = "该来源不提供用户主页",
) : IllegalStateException(message)
