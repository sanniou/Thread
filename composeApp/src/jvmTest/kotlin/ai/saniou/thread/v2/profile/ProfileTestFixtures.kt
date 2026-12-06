package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.v2.feed.FeedItemV2

internal const val TEST_PROFILE_NOW_MS = 1_000_000_000L

internal fun testProfileV2(
    displayName: String = "Alice",
    canFollow: Boolean = true,
    isFollowing: Boolean = false,
    isCurrentUser: Boolean = false,
    canEditProfile: Boolean = isCurrentUser,
    followerCount: Int? = 90,
    origin: ProfileOriginV2 = ProfileOriginV2.Full,
    supportsBadges: Boolean = false,
    supportsBadgeCatalog: Boolean = false,
    supportsFollowLists: Boolean = false,
    supportsActionFilters: Boolean = false,
    activitySlices: List<UserHistorySlice> = emptyList(),
    canViewPendingPosts: Boolean = false,
): ProfileV2 = ProfileV2(
    sourceId = "discourse",
    sourceName = "Discourse",
    userId = "alice",
    username = "alice",
    displayName = displayName,
    avatarUrl = "https://cdn.example.com/alice.png",
    bio = "写代码，也写字。喜欢安静的阅读界面与清楚的排版。",
    title = "Regular",
    trustLevel = 3,
    isAdmin = false,
    isModerator = true,
    joinedLabel = "2 年前",
    lastSeenLabel = "3 小时前",
    topicCount = 12,
    postCount = 345,
    likesGiven = 67,
    likesReceived = 890,
    followerCount = followerCount,
    followingCount = 8,
    isFollowing = isFollowing,
    canFollow = canFollow,
    isCurrentUser = isCurrentUser,
    canEditProfile = canEditProfile,
    canReport = false,
    supportsBadges = supportsBadges,
    supportsBadgeCatalog = supportsBadgeCatalog,
    supportsFollowLists = supportsFollowLists,
    supportsActionFilters = supportsActionFilters,
    activitySlices = activitySlices,
    canViewPendingPosts = canViewPendingPosts,
    origin = origin,
    accent = ThreadSourceV2.Discourse,
)

internal fun testRelationProfileV2(
    isFollowing: Boolean = false,
    isCurrentUser: Boolean = false,
    canEditProfile: Boolean = isCurrentUser,
): ProfileV2 = ProfileV2(
    sourceId = "tieba",
    sourceName = "贴吧",
    userId = "778899",
    username = "",
    displayName = "贴吧用户",
    avatarUrl = null,
    bio = "只在贴吧出现。",
    title = null,
    trustLevel = null,
    isAdmin = false,
    isModerator = false,
    joinedLabel = null,
    lastSeenLabel = null,
    topicCount = null,
    postCount = null,
    likesGiven = null,
    likesReceived = null,
    followerCount = 41,
    followingCount = 7,
    isFollowing = isFollowing,
    canFollow = !isCurrentUser,
    isCurrentUser = isCurrentUser,
    canEditProfile = canEditProfile,
    canReport = false,
    origin = ProfileOriginV2.RelationOnly,
    accent = ThreadSourceV2.Tieba,
)

internal fun testProfileSummaryV2(): ProfileSummaryV2 = ProfileSummaryV2(
    daysVisited = 128,
    postsReadCount = 9_876,
    topicsEntered = 543,
    likesGiven = 67,
    likesReceived = 890,
    topicCount = 12,
    postCount = 345,
    timeReadSeconds = 7_200,
    bookmarkCount = 21,
)

internal fun testProfileTopics(): List<ProfileTopicV2> = listOf(
    ProfileTopicV2(
        topicId = "t1",
        feed = FeedItemV2(
            id = "discourse:t1",
            sourceId = "discourse",
            sourceName = "Discourse",
            channelName = "开发",
            title = "Compose 多平台状态管理笔记",
            excerpt = "把 reducer、store 和页面拆开之后，测试变得很直接。",
            authorName = "Alice",
            replyCount = 31,
            timeLabel = "2 小时前",
            tags = listOf("Kotlin", "Compose"),
            link = "https://discourse.example.com/t/1",
        ),
    ),
    ProfileTopicV2(
        topicId = "t2",
        feed = FeedItemV2(
            id = "discourse:t2",
            sourceId = "discourse",
            sourceName = "Discourse",
            channelName = "设计",
            title = "阅读页面的行宽与留白",
            excerpt = "正文用衬线，界面用无衬线，两者不要互相抢戏。",
            authorName = "Alice",
            replyCount = 8,
            timeLabel = "昨天",
            tags = listOf("排版"),
            link = "https://discourse.example.com/t/2",
        ),
    ),
)

internal fun testProfileBadges(): List<ProfileBadgeV2> = listOf(
    ProfileBadgeV2(
        id = "1",
        name = "资深读者",
        description = "阅读了大量主题",
        longDescription = "在一个月内阅读超过 1000 个帖子。",
        iconUrl = "https://cdn.example.com/badges/reader.png",
        grantedLabel = "2 个月前",
        count = 3,
        badgeTypeId = 2,
    ),
    ProfileBadgeV2(
        id = "2",
        name = "欢迎",
        description = "完成第一次发帖",
        iconUrl = "hand-wave",
        grantedLabel = "1 年前",
        count = 1,
        badgeTypeId = 3,
    ),
)

internal fun testProfileFollowUsers(): List<ProfileFollowUserV2> = listOf(
    ProfileFollowUserV2(
        id = "42",
        username = "bob",
        name = "Bob",
        avatarUrl = "https://cdn.example.com/bob.png",
        title = "Regular",
    ),
    ProfileFollowUserV2(
        id = "43",
        username = "carol",
        name = "Carol",
    ),
)

internal fun testProfileActions(): List<ProfileActionV2> = listOf(
    ProfileActionV2(
        id = "discourse:t1:12:900",
        topicId = "t1",
        postNumber = 12,
        title = "Compose 多平台状态管理笔记",
        excerpt = "把 effect 单独抽出来之后，reducer 真的就是纯函数了。",
        timeLabel = "1 小时前",
        link = "https://discourse.example.com/t/1/12",
    ),
    ProfileActionV2(
        id = "discourse:t2:1:901",
        topicId = "t2",
        postNumber = 1,
        title = "阅读页面的行宽与留白",
        excerpt = "720dp 的阅读宽度在桌面上很舒服。",
        timeLabel = "昨天",
        link = "https://discourse.example.com/t/2/1",
    ),
)

internal fun testLoadedProfileState(
    profile: ProfileV2 = testProfileV2(),
    summary: ProfileSummaryV2? = testProfileSummaryV2(),
    following: Boolean = profile.isFollowing,
    activeTab: ProfileTabV2 = ProfileTabV2.Summary,
): ProfileStateV2 = ProfileStateV2(
    sourceId = profile.sourceId,
    userId = profile.userId,
    phase = ProfilePhaseV2.Ready,
    profile = profile,
    isFollowing = following,
    canFollow = profile.canFollow && !profile.isCurrentUser,
    isCurrentUser = profile.isCurrentUser,
    activeTab = activeTab,
    summary = summary,
    summaryPhase = if (summary != null) {
        ProfileSectionPhaseV2.Ready
    } else {
        ProfileSectionPhaseV2.Idle
    },
    topics = ProfileTopicListV2(
        items = testProfileTopics(),
        phase = ProfileSectionPhaseV2.Ready,
        nextToken = null,
    ),
    replies = ProfileActionListV2(
        items = testProfileActions().filter { it.postNumber > 1 },
        phase = ProfileSectionPhaseV2.Ready,
        nextToken = null,
    ),
    activity = ProfileActionListV2(
        items = testProfileActions(),
        phase = ProfileSectionPhaseV2.Ready,
        nextToken = null,
    ),
)

/** One recorded activity read from the test fake. */
internal data class ProfileActionRequestV2(
    val sourceId: String,
    val userId: String,
    val filter: String?,
    val anchor: PageAnchor,
    /** `null` for a `user_actions` read; a plugin slice otherwise. */
    val slice: UserHistorySlice? = null,
)

/** One recorded update call from the test fake. */
internal data class ProfileUpdateCallV2(
    val sourceId: String,
    val userId: String,
    val nickname: String,
    val intro: String,
    val sex: Int?,
    val birthdayTimeSec: Long?,
)

/**
 * Test-only fake port. It records side effects so tests can assert the page reached
 * the right connector entry point without booting DI.
 */
internal class FakeProfileDependencies(
    var loadResult: Result<ProfileV2> = Result.success(testProfileV2()),
    var followResult: Result<String> = Result.success("已关注"),
    var unfollowResult: Result<String> = Result.success("已取消关注"),
    var topicsResult: Result<ProfileTopicPageV2> = Result.success(
        ProfileTopicPageV2(testProfileTopics()),
    ),
    var actionsResult: Result<ProfileActionPageV2> = Result.success(
        ProfileActionPageV2(testProfileActions()),
    ),
    var summaryResult: Result<ProfileSummaryV2> = Result.success(testProfileSummaryV2()),
    var badgesResult: Result<List<ProfileBadgeV2>> = Result.failure(
        ProfileUnsupportedExceptionV2("该来源未接入用户徽章"),
    ),
    var badgeCatalogResult: Result<ProfileBadgeCatalogV2> = Result.failure(
        ProfileUnsupportedExceptionV2("该来源未接入徽章目录"),
    ),
    var followersResult: Result<ProfileFollowPageV2> = Result.success(
        ProfileFollowPageV2(testProfileFollowUsers()),
    ),
    var followingResult: Result<ProfileFollowPageV2> = Result.success(
        ProfileFollowPageV2(testProfileFollowUsers().take(1)),
    ),
    var blockResult: Result<Unit> = Result.success(Unit),
    var reportResult: Result<Unit> = Result.failure(
        ProfileUnsupportedExceptionV2("该来源未接入用户举报"),
    ),
    var updateProfileResult: Result<Unit> = Result.success(Unit),
    var avatarResult: Result<String?> = Result.success("https://cdn.example.com/new.png"),
    var sliceResult: Result<ProfileActionPageV2> = Result.success(
        ProfileActionPageV2(testProfileActions().take(1)),
    ),
    var pendingResult: Result<List<PendingPostV2>> = Result.success(testPendingPosts()),
    var withdrawPendingResult: Result<Unit> = Result.success(Unit),
    var statsPrefs: ProfileStatsPrefsV2 = ProfileStatsPrefsV2.Default,
    var saveStatsResult: Result<Unit> = Result.success(Unit),
) : ProfileDependenciesV2 {
    val copiedIds = mutableListOf<String>()
    val openedThreads = mutableListOf<Pair<String, String>>()
    val openedUsers = mutableListOf<Pair<String, String>>()
    val blocks = mutableListOf<String>()
    val follows = mutableListOf<String>()
    val unfollows = mutableListOf<String>()
    val profileUpdates = mutableListOf<ProfileUpdateCallV2>()
    var avatarUploads = 0
    var topicPageRequests = 0
    var actionPageRequests = 0
    val actionRequests = mutableListOf<ProfileActionRequestV2>()
    var badgeRequests = 0
    var badgeCatalogRequests = 0
    val followPageRequests = mutableListOf<Pair<ProfileFollowKindV2, PageAnchor>>()
    val sliceRequests = mutableListOf<Pair<UserHistorySlice, PageAnchor>>()
    val withdrawnReviewables = mutableListOf<String>()
    var pendingRequests = 0
    var savedStats: ProfileStatsPrefsV2? = null

    override suspend fun load(sourceId: String, userId: String): Result<ProfileV2> = loadResult

    override suspend fun follow(sourceId: String, userId: String): Result<String> {
        follows += userId
        return followResult
    }

    override suspend fun unfollow(sourceId: String, userId: String): Result<String> {
        unfollows += userId
        return unfollowResult
    }

    override suspend fun topics(
        sourceId: String,
        userId: String,
        anchor: PageAnchor,
    ): Result<ProfileTopicPageV2> {
        topicPageRequests += 1
        return topicsResult
    }

    override suspend fun actions(
        sourceId: String,
        userId: String,
        tab: ProfileTabV2,
        filter: String?,
        anchor: PageAnchor,
    ): Result<ProfileActionPageV2> {
        actionPageRequests += 1
        actionRequests += ProfileActionRequestV2(sourceId, userId, filter, anchor)
        return actionsResult
    }

    override suspend fun activitySlice(
        sourceId: String,
        userId: String,
        slice: UserHistorySlice,
        anchor: PageAnchor,
    ): Result<ProfileActionPageV2> {
        sliceRequests += slice to anchor
        return sliceResult
    }

    override suspend fun pendingPosts(
        sourceId: String,
        userId: String,
    ): Result<List<PendingPostV2>> {
        pendingRequests += 1
        return pendingResult
    }

    override suspend fun withdrawPendingPost(
        sourceId: String,
        userId: String,
        reviewableId: String,
    ): Result<Unit> {
        withdrawnReviewables += reviewableId
        return withdrawPendingResult
    }

    override suspend fun loadStatsPrefs(): Result<ProfileStatsPrefsV2> =
        Result.success(statsPrefs)

    override suspend fun saveStatsPrefs(prefs: ProfileStatsPrefsV2): Result<Unit> {
        savedStats = prefs
        return saveStatsResult
    }

    override suspend fun summary(sourceId: String, userId: String): Result<ProfileSummaryV2> =
        summaryResult

    override suspend fun badges(
        sourceId: String,
        userId: String,
    ): Result<List<ProfileBadgeV2>> {
        badgeRequests += 1
        return badgesResult
    }

    override suspend fun badgeCatalog(sourceId: String): Result<ProfileBadgeCatalogV2> {
        badgeCatalogRequests += 1
        return badgeCatalogResult
    }

    override suspend fun followers(
        sourceId: String,
        userId: String,
        anchor: PageAnchor,
    ): Result<ProfileFollowPageV2> {
        followPageRequests += ProfileFollowKindV2.Followers to anchor
        return followersResult
    }

    override suspend fun following(
        sourceId: String,
        userId: String,
        anchor: PageAnchor,
    ): Result<ProfileFollowPageV2> {
        followPageRequests += ProfileFollowKindV2.Following to anchor
        return followingResult
    }

    override suspend fun block(sourceId: String, userId: String): Result<Unit> {
        blocks += userId
        return blockResult
    }

    override suspend fun report(sourceId: String, userId: String): Result<Unit> = reportResult

    override suspend fun updateProfile(
        sourceId: String,
        userId: String,
        nickname: String,
        intro: String,
        sex: Int?,
        birthdayTimeSec: Long?,
    ): Result<Unit> {
        profileUpdates += ProfileUpdateCallV2(
            sourceId = sourceId,
            userId = userId,
            nickname = nickname,
            intro = intro,
            sex = sex,
            birthdayTimeSec = birthdayTimeSec,
        )
        return updateProfileResult
    }

    override suspend fun uploadAvatar(sourceId: String, userId: String): Result<String?> {
        avatarUploads += 1
        return avatarResult
    }

    override fun copyId(text: String) {
        copiedIds += text
    }

    override fun openThread(sourceId: String, topicId: String) {
        openedThreads += sourceId to topicId
    }

    override fun openUser(sourceId: String, userId: String) {
        openedUsers += sourceId to userId
    }
}

internal fun testPendingPosts(): List<PendingPostV2> = listOf(
    PendingPostV2(
        id = "7001",
        excerpt = "这是一个等待审核的新主题，主题还不存在，所以没有楼层号。",
        title = "关于多平台状态管理的三个疑问",
        topicId = null,
        timeLabel = "3 小时前",
    ),
    PendingPostV2(
        id = "7002",
        excerpt = "这是一条等待审核的回复。",
        title = "阅读页面的行宽与留白",
        topicId = "t2",
        timeLabel = "昨天",
    ),
)
