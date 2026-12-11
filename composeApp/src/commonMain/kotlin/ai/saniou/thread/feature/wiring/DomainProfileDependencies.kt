package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.data.paging.ConnectorPageTokens
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.profile.PROFILE_AVATAR_MAX_BYTES
import ai.saniou.thread.feature.profile.PROFILE_INTRO_MAX
import ai.saniou.thread.feature.profile.PROFILE_NICKNAME_MAX
import ai.saniou.thread.feature.profile.ProfileActionPage
import ai.saniou.thread.feature.profile.PendingPost
import ai.saniou.thread.feature.profile.ProfileBadgeCatalog
import ai.saniou.thread.feature.profile.ProfileBadge
import ai.saniou.thread.feature.profile.ProfileDependencies
import ai.saniou.thread.feature.profile.ProfileFollowKind
import ai.saniou.thread.feature.profile.ProfileFollowPage
import ai.saniou.thread.feature.profile.ProfileOrigin
import ai.saniou.thread.feature.profile.ProfileStatsPrefs
import ai.saniou.thread.feature.profile.ProfileSummary
import ai.saniou.thread.feature.profile.ProfileTab
import ai.saniou.thread.feature.profile.ProfileTopicPage
import ai.saniou.thread.feature.profile.ProfileUnsupportedException
import ai.saniou.thread.feature.profile.Profile
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Production adapter from `ConnectorRegistry`/`SourceRepository` to the profile port.
 *
 * Read strategy:
 * - `UserProfileConnector` present → full profile plus summary, authored topics and
 *   the user-actions stream (the only bounded lists those connectors expose).
 * - otherwise `UserRelationConnector` present → relation profile only. The page is
 *   told via [ProfileOrigin.RelationOnly] not to request summary/topics/actions.
 * - neither → [ProfileUnsupportedException]; the page renders the honest
 *   unsupported state instead of an empty "profile" with invented fields.
 *
 * Follow/unfollow use `UserRelationConnector`. A profile connector that advertises
 * `can_follow` is still not followable when the source registers no relation
 * connector; the button is hidden rather than sending a request that cannot exist.
 *
 * Block writes the app's local `ContentBlockRepository` rule (the same rule the
 * thread reader applies). No source connector exposes a server-side user block, so
 * nothing here claims one.
 *
 * Report uses `UserProfileConnector.reportProfile` when the source has a user-flag endpoint
 * (Discourse `POST /u/{username}/profile-flags`). [Profile.canReport] is driven by the
 * server's own `available_profile_flag_ids`, so a site that would reject the flag never shows
 * the affordance and a site that accepts it never hides it.
 */
class DomainProfileDependencies(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val contentBlockRepository: ContentBlockRepository? = null,
    private val settingsRepository: SettingsRepository? = null,
    private val accountRepository: AccountRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val onCopy: (String) -> Unit = {},
    private val onOpenThread: (sourceId: String, topicId: String) -> Unit = { _, _ -> },
    private val onOpenUser: (sourceId: String, userId: String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long = { currentTimeMs() },
) : ProfileDependencies {

    override suspend fun load(sourceId: String, userId: String): Result<Profile> = try {
        val source = sourceRepository.getSource(sourceId)
        val sourceName = source?.name ?: sourceId
        val accent = SourceIdentityTable.accentFor(sourceId)
        val profileConnector = registry.userProfile(sourceId)
        val relationConnector = registry.userRelation(sourceId)
        val currentUser = isCurrentUser(sourceId, userId)
        val capabilities = source?.capabilities ?: SourceCapabilities.Default
        // Capability *and* connector: a declared capability without a registered
        // connector must stay hidden, not fail a section the page just opened.
        val badgesAvailable = profileConnector != null && capabilities.supportsUserBadges
        val badgeCatalogAvailable = profileConnector != null &&
            capabilities.supportsUserBadges && capabilities.supportsBadgeCatalog
        val followListsAvailable =
            profileConnector != null && capabilities.supportsFollowLists
        val actionFiltersAvailable =
            profileConnector != null && capabilities.supportsUserActionFilters
        // Each slice needs both the capability and the connector that actually serves it:
        // reactions/votes/solved are user-profile reads, given boosts are a boost read.
        val slices = buildList {
            if (profileConnector != null && capabilities.supportsUserReactionHistory) {
                add(UserHistorySlice.Reactions)
            }
            if (profileConnector != null && capabilities.supportsUserBoostHistory) {
                add(UserHistorySlice.Boosts)
            }
            if (profileConnector != null && capabilities.supportsUserVoteHistory) {
                add(UserHistorySlice.Votes)
            }
            if (profileConnector != null && capabilities.supportsUserSolvedHistory) {
                add(UserHistorySlice.Solved)
            }
        }
        // The queue route is scoped to the signed-in user; another user's id would be refused.
        val pendingAvailable = currentUser && profileConnector != null &&
            capabilities.supportsPendingPosts

        when {
            profileConnector != null -> {
                val profile = profileConnector.getProfile(userId).getOrThrow()
                profile.toProfile(
                    routeUserId = userId,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    accent = accent,
                    nowMs = nowMs(),
                    // Follow is its own capability: a relation connector that only exists for
                    // profile editing must not light up the follow button.
                    relationAvailable = relationConnector != null &&
                        capabilities.supportsUserFollow,
                    currentUser = currentUser,
                    canEditProfile = currentUser && relationConnector != null,
                    supportsBadges = badgesAvailable,
                    supportsBadgeCatalog = badgeCatalogAvailable,
                    supportsFollowLists = followListsAvailable,
                    supportsActionFilters = actionFiltersAvailable,
                    activitySlices = slices,
                    canViewPendingPosts = pendingAvailable,
                )
            }

            relationConnector != null -> {
                val profile = relationConnector.getProfile(userId).getOrThrow()
                profile.toProfile(
                    routeUserId = userId,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    accent = accent,
                    currentUser = currentUser,
                    canEditProfile = currentUser,
                )
            }

            else -> throw ProfileUnsupportedException()
        }.let { Result.success(it) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override suspend fun follow(sourceId: String, userId: String): Result<String> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入关注"))
        return relation.follow(userId)
    }

    override suspend fun unfollow(sourceId: String, userId: String): Result<String> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入取消关注"))
        return relation.unfollow(userId)
    }

    override suspend fun topics(
        sourceId: String,
        userId: String,
        anchor: PageAnchor,
    ): Result<ProfileTopicPage> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入用户主题列表"))
        return try {
            val tokens = profileTopicsTokens(sourceId, userId)
            // Discourse 的 `/topics/created-by` 是零基页码；基准只在适配器里出现。
            val nativePage = tokens.nativePageOf(tokens.request(anchor))
            val capabilities = sourceRepository.getSource(sourceId)?.capabilities
                ?: SourceCapabilities.Default
            profile.getCreatedTopics(userId, nativePage).map { result ->
                val page = tokens.page(
                    items = result.data.map { it.toProfileTopic(nowMs(), capabilities) },
                    nativePage = nativePage,
                    // `more_topics_url` 是连接器自己的“还有下一页”信号。
                    hasMore = result.nextCursor != null,
                )
                ProfileTopicPage(items = page.items, nextToken = page.next)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun actions(
        sourceId: String,
        userId: String,
        tab: ProfileTab,
        filter: String?,
        anchor: PageAnchor,
    ): Result<ProfileActionPage> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入用户动态"))
        return try {
            val tokens = profileActionsTokens(sourceId, userId, tab, filter)
            val nativePage = tokens.nativePageOf(tokens.request(anchor))
            // `/user_actions.json` 用 offset 取页，连接器签名保留 offset：零基页码
            // 乘以页大小就是 offset。
            val offset = (nativePage - tokens.pageBase) * tokens.pageSize
            profile.getActions(userId, filter, offset).map { actions ->
                // 该端点既没有 total 也没有 more 标记；满页不是“还有”的证据，所以
                // 适配器只报告这一页，不伪造下一页令牌（见迁移报告里的 residual）。
                ProfileActionPage(
                    items = actions.mapIndexed { index, action ->
                        action.toProfileAction(nowMs(), index)
                    },
                    nextToken = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun summary(
        sourceId: String,
        userId: String,
    ): Result<ProfileSummary> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入用户摘要"))
        return profile.getSummary(userId).map { it.toProfileSummary() }
    }

    override suspend fun activitySlice(
        sourceId: String,
        userId: String,
        slice: UserHistorySlice,
        anchor: PageAnchor,
    ): Result<ProfileActionPage> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入用户动态"))
        return profileHistorySlice(profile, userId, slice, anchor, nowMs)
    }

    override suspend fun pendingPosts(
        sourceId: String,
        userId: String,
    ): Result<List<PendingPost>> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入待审内容"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsPendingPosts != true) {
            return Result.failure(ProfileUnsupportedException("该来源未接入待审内容"))
        }
        return profilePendingPosts(profile, userId, nowMs())
    }

    override suspend fun withdrawPendingPost(
        sourceId: String,
        userId: String,
        reviewableId: String,
    ): Result<Unit> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入待审内容"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsPendingPosts != true) {
            return Result.failure(ProfileUnsupportedException("该来源未接入待审内容"))
        }
        return profileWithdrawPendingPost(profile, reviewableId)
    }

    override suspend fun loadStatsPrefs(): Result<ProfileStatsPrefs> =
        loadStoredStatsPrefs(settingsRepository)

    override suspend fun saveStatsPrefs(prefs: ProfileStatsPrefs): Result<Unit> =
        saveStoredStatsPrefs(settingsRepository, prefs)

    override suspend fun badges(
        sourceId: String,
        userId: String,
    ): Result<List<ProfileBadge>> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入用户徽章"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsUserBadges != true) {
            return Result.failure(ProfileUnsupportedException("该来源未接入用户徽章"))
        }
        val now = nowMs()
        return profile.getUserBadges(userId).map { badges ->
            badges.map { it.toProfileBadge(now) }
        }
    }

    override suspend fun badgeCatalog(sourceId: String): Result<ProfileBadgeCatalog> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入徽章目录"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsBadgeCatalog != true) {
            return Result.failure(ProfileUnsupportedException("该来源未接入徽章目录"))
        }
        return profile.getBadges().map { page ->
            ProfileBadgeCatalog(
                items = page.badges.map { it.toProfileBadge(nowMs()) },
                phase = ai.saniou.thread.feature.profile.ProfileSectionPhase.Ready,
                total = page.total,
            )
        }
    }

    override suspend fun followers(
        sourceId: String,
        userId: String,
        anchor: PageAnchor,
    ): Result<ProfileFollowPage> = followList(
        sourceId = sourceId,
        userId = userId,
        kind = ProfileFollowKind.Followers,
        anchor = anchor,
    ) { connector, nativePage -> connector.getFollowers(userId, nativePage) }

    override suspend fun following(
        sourceId: String,
        userId: String,
        anchor: PageAnchor,
    ): Result<ProfileFollowPage> = followList(
        sourceId = sourceId,
        userId = userId,
        kind = ProfileFollowKind.Following,
        anchor = anchor,
    ) { connector, nativePage -> connector.getFollowing(userId, nativePage) }

    /**
     * Follower/following paging.
     *
     * Discourse's follow plugin answers the whole list on page 0 with
     * `more = false`; that is the connector's own answer, so page 0 returns every
     * row and no next token (a list length is not a more-signal). A connector that
     * really reports `more = true` gets a `page + 1` token through the same mapping.
     */
    private suspend fun followList(
        sourceId: String,
        userId: String,
        kind: ProfileFollowKind,
        anchor: PageAnchor,
        read: suspend (UserProfileConnector, Int) -> Result<FollowListPage>,
    ): Result<ProfileFollowPage> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入关注列表"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsFollowLists != true) {
            return Result.failure(ProfileUnsupportedException("该来源未接入关注列表"))
        }
        return try {
            val tokens: ConnectorPageTokens = profileFollowersTokens(sourceId, userId, kind)
            val nativePage = tokens.nativePageOf(tokens.request(anchor))
            read(profile, nativePage).map { page ->
                val result = tokens.page(
                    items = page.users.map { it.toProfileFollowUser() },
                    nativePage = nativePage,
                    hasMore = page.more,
                )
                ProfileFollowPage(users = result.items, nextToken = result.next)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun block(sourceId: String, userId: String): Result<Unit> {
        val blocks = contentBlockRepository
            ?: return Result.failure(ProfileUnsupportedException("本地屏蔽仓库不可用"))
        return try {
            blocks.addUserRule(userId = userId, userName = null)
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /**
     * Flag this profile through the source's real endpoint.
     *
     * The flag id is the server's own first entry from `available_profile_flag_ids` — the app
     * never invents a reason id, and a site that offers none fails loudly instead of reporting
     * nothing. `confirmed` stays false because the page has no confirmation step; a site whose
     * only flag is `illegal` therefore rejects the request and the reader sees the server's
     * message, which is the truth rather than a fake success.
     */
    override suspend fun report(sourceId: String, userId: String): Result<Unit> {
        val connector = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入用户举报"))
        return try {
            val profile = connector.getProfile(userId).getOrThrow()
            val flagTypeId = profile.availableProfileFlagIds.firstOrNull()
                ?: return Result.failure(
                    ProfileUnsupportedException("该站点当前不允许你举报这个用户"),
                )
            connector.reportProfile(
                username = profile.username.ifBlank { userId },
                flagTypeId = flagTypeId,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override fun copyId(text: String) = onCopy(text)

    override fun openThread(sourceId: String, topicId: String) = onOpenThread(sourceId, topicId)

    override fun openUser(sourceId: String, userId: String) = onOpenUser(sourceId, userId)

    override suspend fun updateProfile(
        sourceId: String,
        userId: String,
        nickname: String,
        intro: String,
        sex: Int?,
        birthdayTimeSec: Long?,
    ): Result<Unit> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入资料编辑"))
        return profileUpdateProfile(relation, nickname, intro, sex, birthdayTimeSec)
    }

    override suspend fun uploadAvatar(sourceId: String, userId: String): Result<String?> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedException("该来源未接入头像上传"))
        return profileUploadAvatar(relation, attachmentPicker)
    }

    private suspend fun isCurrentUser(sourceId: String, userId: String): Boolean = try {
        val account = accountRepository?.getCurrentAccounts()?.first()
            ?.firstOrNull { it.sourceId == sourceId }
        val identifiers = listOfNotNull(account?.uid, account?.alias, account?.id)
        identifiers.any { it == userId }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        false
    }
}

private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
