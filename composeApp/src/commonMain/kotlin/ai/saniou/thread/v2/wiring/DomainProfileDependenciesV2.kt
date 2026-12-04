package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.FollowUser
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.v2.article.ArticleHtmlParserV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.profile.ProfileActionPageV2
import ai.saniou.thread.v2.profile.ProfileActionV2
import ai.saniou.thread.v2.profile.ProfileBadgeCatalogV2
import ai.saniou.thread.v2.profile.ProfileBadgeV2
import ai.saniou.thread.v2.profile.ProfileDependenciesV2
import ai.saniou.thread.v2.profile.PROFILE_AVATAR_MAX_BYTES_V2
import ai.saniou.thread.v2.profile.PROFILE_INTRO_MAX_V2
import ai.saniou.thread.v2.profile.PROFILE_NICKNAME_MAX_V2
import ai.saniou.thread.v2.profile.ProfileFollowPageV2
import ai.saniou.thread.v2.profile.ProfileFollowUserV2
import ai.saniou.thread.v2.profile.ProfileOriginV2
import ai.saniou.thread.v2.profile.ProfileSummaryV2
import ai.saniou.thread.v2.profile.ProfileTopicPageV2
import ai.saniou.thread.v2.profile.ProfileTopicV2
import ai.saniou.thread.v2.profile.ProfileUnsupportedExceptionV2
import ai.saniou.thread.v2.profile.ProfileV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Production adapter from `ConnectorRegistry`/`SourceRepository` to the profile port.
 *
 * Read strategy:
 * - `UserProfileConnector` present → full profile plus summary, authored topics and
 *   the user-actions stream (the only bounded lists those connectors expose).
 * - otherwise `UserRelationConnector` present → relation profile only. The page is
 *   told via [ProfileOriginV2.RelationOnly] not to request summary/topics/actions.
 * - neither → [ProfileUnsupportedExceptionV2]; the page renders the honest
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
 * Report stays unavailable: the domain `ReportConnector` targets topics/posts and
 * has no user target. [ProfileV2.canReport] is therefore `false`.
 */
class DomainProfileDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val contentBlockRepository: ContentBlockRepository? = null,
    private val accountRepository: AccountRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val onCopy: (String) -> Unit = {},
    private val onOpenThread: (sourceId: String, topicId: String) -> Unit = { _, _ -> },
    private val onOpenUser: (sourceId: String, userId: String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long = { currentTimeMs() },
) : ProfileDependenciesV2 {

    override suspend fun load(sourceId: String, userId: String): Result<ProfileV2> = try {
        val source = sourceRepository.getSource(sourceId)
        val sourceName = source?.name ?: sourceId
        val accent = SourceIdentityTableV2.accentFor(sourceId)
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

        when {
            profileConnector != null -> {
                val profile = profileConnector.getProfile(userId).getOrThrow()
                profile.toProfileV2(
                    routeUserId = userId,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    accent = accent,
                    nowMs = nowMs(),
                    relationAvailable = relationConnector != null,
                    currentUser = currentUser,
                    canEditProfile = currentUser && relationConnector != null,
                    supportsBadges = badgesAvailable,
                    supportsBadgeCatalog = badgeCatalogAvailable,
                    supportsFollowLists = followListsAvailable,
                    supportsActionFilters = actionFiltersAvailable,
                )
            }

            relationConnector != null -> {
                val profile = relationConnector.getProfile(userId).getOrThrow()
                profile.toProfileV2(
                    routeUserId = userId,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    accent = accent,
                    currentUser = currentUser,
                    canEditProfile = currentUser,
                )
            }

            else -> throw ProfileUnsupportedExceptionV2()
        }.let { Result.success(it) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override suspend fun follow(sourceId: String, userId: String): Result<String> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入关注"))
        return relation.follow(userId)
    }

    override suspend fun unfollow(sourceId: String, userId: String): Result<String> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入取消关注"))
        return relation.unfollow(userId)
    }

    override suspend fun topics(
        sourceId: String,
        userId: String,
        page: Int,
    ): Result<ProfileTopicPageV2> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户主题列表"))
        return profile.getCreatedTopics(userId, page).map { result ->
            result.toProfileTopicPageV2(nowMs())
        }
    }

    override suspend fun actions(
        sourceId: String,
        userId: String,
        filter: String?,
        offset: Int,
    ): Result<ProfileActionPageV2> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户动态"))
        return profile.getActions(userId, filter, offset).map { actions ->
            ProfileActionPageV2(
                items = actions.mapIndexed { index, action ->
                    action.toProfileActionV2(nowMs(), index)
                },
                nextOffset = if (actions.isEmpty()) null else offset + actions.size,
            )
        }
    }

    override suspend fun summary(
        sourceId: String,
        userId: String,
    ): Result<ProfileSummaryV2> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户摘要"))
        return profile.getSummary(userId).map { it.toProfileSummaryV2() }
    }

    override suspend fun badges(
        sourceId: String,
        userId: String,
    ): Result<List<ProfileBadgeV2>> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户徽章"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsUserBadges != true) {
            return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入用户徽章"))
        }
        val now = nowMs()
        return profile.getUserBadges(userId).map { badges ->
            badges.map { it.toProfileBadgeV2(now) }
        }
    }

    override suspend fun badgeCatalog(sourceId: String): Result<ProfileBadgeCatalogV2> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入徽章目录"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsBadgeCatalog != true) {
            return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入徽章目录"))
        }
        return profile.getBadges().map { page ->
            ProfileBadgeCatalogV2(
                items = page.badges.map { it.toProfileBadgeV2(nowMs()) },
                phase = ai.saniou.thread.v2.profile.ProfileSectionPhaseV2.Ready,
                total = page.total,
            )
        }
    }

    override suspend fun followers(
        sourceId: String,
        userId: String,
        page: Int,
    ): Result<ProfileFollowPageV2> = followList(sourceId) { connector ->
        connector.getFollowers(userId, page)
    }

    override suspend fun following(
        sourceId: String,
        userId: String,
        page: Int,
    ): Result<ProfileFollowPageV2> = followList(sourceId) { connector ->
        connector.getFollowing(userId, page)
    }

    private suspend fun followList(
        sourceId: String,
        read: suspend (UserProfileConnector) -> Result<FollowListPage>,
    ): Result<ProfileFollowPageV2> {
        val profile = registry.userProfile(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入关注列表"))
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsFollowLists != true) {
            return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入关注列表"))
        }
        return read(profile).map { page -> page.toProfileFollowPageV2() }
    }

    override suspend fun block(sourceId: String, userId: String): Result<Unit> {
        val blocks = contentBlockRepository
            ?: return Result.failure(ProfileUnsupportedExceptionV2("本地屏蔽仓库不可用"))
        return try {
            blocks.addUserRule(userId = userId, userName = null)
            Result.success(Unit)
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
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入资料编辑"))
        val trimmedNickname = nickname.trim()
        if (trimmedNickname.isEmpty()) {
            return Result.failure(IllegalArgumentException("昵称不能为空"))
        }
        if (trimmedNickname.length > PROFILE_NICKNAME_MAX_V2) {
            return Result.failure(
                IllegalArgumentException("昵称最多 $PROFILE_NICKNAME_MAX_V2 个字符"),
            )
        }
        val trimmedIntro = intro.trim()
        if (trimmedIntro.length > PROFILE_INTRO_MAX_V2) {
            return Result.failure(
                IllegalArgumentException("简介最多 $PROFILE_INTRO_MAX_V2 个字符"),
            )
        }
        if (sex != null && sex !in 0..2) {
            return Result.failure(IllegalArgumentException("性别取值无效"))
        }
        if (birthdayTimeSec != null && birthdayTimeSec < 0L) {
            return Result.failure(IllegalArgumentException("生日时间无效"))
        }
        val request = ProfileEditRequest(
            nickName = trimmedNickname,
            intro = trimmedIntro,
            sex = sex ?: 0,
            birthdayTimeSec = birthdayTimeSec ?: 0L,
        )
        return try {
            relation.updateProfile(request).map { Unit }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun uploadAvatar(sourceId: String, userId: String): Result<String?> {
        val relation = registry.userRelation(sourceId)
            ?: return Result.failure(ProfileUnsupportedExceptionV2("该来源未接入头像上传"))
        val picker = attachmentPicker
            ?: return Result.failure(ProfileUnsupportedExceptionV2("当前平台未提供图片选择器"))
        val attachment = try {
            picker.pickImage()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            return Result.failure(error)
        } ?: return Result.success(null)

        if (attachment.bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("选择的图片为空"))
        }
        if (attachment.bytes.size > PROFILE_AVATAR_MAX_BYTES_V2) {
            return Result.failure(
                IllegalArgumentException("头像图片不能超过 10 MiB"),
            )
        }
        return try {
            relation.uploadPortrait(
                fileName = attachment.fileName,
                bytes = attachment.bytes,
                contentType = attachment.contentType,
            ).map { url -> url.takeIf { it.isNotBlank() } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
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

@OptIn(ExperimentalTime::class)
private fun UserProfile.toProfileV2(
    routeUserId: String,
    sourceId: String,
    sourceName: String,
    accent: ai.saniou.coreui.v2.theme.ThreadSourceV2,
    nowMs: Long,
    relationAvailable: Boolean,
    currentUser: Boolean,
    canEditProfile: Boolean,
    supportsBadges: Boolean,
    supportsBadgeCatalog: Boolean,
    supportsFollowLists: Boolean,
    supportsActionFilters: Boolean,
): ProfileV2 {
    val username = username.ifBlank { routeUserId }
    return ProfileV2(
        sourceId = sourceId,
        sourceName = sourceName,
        userId = routeUserId,
        username = username,
        displayName = name?.takeIf { it.isNotBlank() } ?: username,
        avatarUrl = avatar?.takeIf { it.isNotBlank() },
        bio = bioExcerpt?.takeIf { it.isNotBlank() }
            ?: bio?.plainBioV2(),
        title = title?.takeIf { it.isNotBlank() },
        trustLevel = trustLevel,
        isAdmin = admin,
        isModerator = moderator,
        joinedLabel = createdAt?.toEpochMilliseconds()?.let { relativeTimeLabelV2(nowMs, it) },
        lastSeenLabel = lastSeenAt?.toEpochMilliseconds()?.let { relativeTimeLabelV2(nowMs, it) },
        topicCount = topicCount,
        postCount = postCount,
        likesGiven = likesGiven,
        likesReceived = likesReceived,
        followerCount = followerCount,
        followingCount = followingCount,
        isFollowing = isFollowed == true,
        canFollow = relationAvailable && canFollow != false && !currentUser,
        isCurrentUser = currentUser,
        canEditProfile = canEditProfile,
        canReport = false,
        supportsBadges = supportsBadges,
        supportsBadgeCatalog = supportsBadgeCatalog,
        supportsFollowLists = supportsFollowLists,
        supportsActionFilters = supportsActionFilters,
        origin = ProfileOriginV2.Full,
        accent = accent,
    )
}

/**
 * Relation-only mapping. It reads exactly the relation connector's fields; trust,
 * admin, post counts and join dates stay absent instead of being defaulted.
 */
private fun UserRelationProfile.toProfileV2(
    routeUserId: String,
    sourceId: String,
    sourceName: String,
    accent: ai.saniou.coreui.v2.theme.ThreadSourceV2,
    currentUser: Boolean,
    canEditProfile: Boolean,
): ProfileV2 = ProfileV2(
    sourceId = sourceId,
    sourceName = sourceName,
    userId = routeUserId,
    username = "",
    displayName = name.takeIf { it.isNotBlank() } ?: routeUserId,
    avatarUrl = avatar?.takeIf { it.isNotBlank() },
    bio = intro?.takeIf { it.isNotBlank() },
    trustLevel = null,
    isAdmin = false,
    isModerator = false,
    joinedLabel = null,
    lastSeenLabel = null,
    topicCount = null,
    postCount = null,
    likesGiven = null,
    likesReceived = null,
    followerCount = fansCount?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt(),
    followingCount = followCount?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt(),
    isFollowing = isFollowing,
    canFollow = !currentUser,
    isCurrentUser = currentUser,
    canEditProfile = canEditProfile,
    canReport = false,
    origin = ProfileOriginV2.RelationOnly,
    accent = accent,
)

private fun UserSummary.toProfileSummaryV2(): ProfileSummaryV2 = ProfileSummaryV2(
    daysVisited = daysVisited,
    postsReadCount = postsReadCount,
    topicsEntered = topicsEntered,
    likesGiven = likesGiven,
    likesReceived = likesReceived,
    topicCount = topicCount,
    postCount = postCount,
    timeReadSeconds = timeReadSeconds,
    bookmarkCount = bookmarkCount,
)

@OptIn(ExperimentalTime::class)
private fun UserBadge.toProfileBadgeV2(nowMs: Long): ProfileBadgeV2 = ProfileBadgeV2(
    id = id,
    name = name,
    description = description,
    longDescription = longDescription,
    iconUrl = iconUrl,
    imageUrl = imageUrl,
    grantedLabel = grantedAt
        ?.toEpochMilliseconds()
        ?.let { relativeTimeLabelV2(nowMs, it) }
        ?.let { "获得于 $it" },
    count = count,
    badgeTypeId = badgeTypeId,
)

private fun FollowListPage.toProfileFollowPageV2(): ProfileFollowPageV2 = ProfileFollowPageV2(
    users = users.map { it.toProfileFollowUserV2() },
    page = page,
    more = more,
)

private fun FollowUser.toProfileFollowUserV2(): ProfileFollowUserV2 = ProfileFollowUserV2(
    id = id,
    username = username,
    name = name,
    avatarUrl = avatar?.takeIf { it.isNotBlank() },
    title = title?.takeIf { it.isNotBlank() },
)

@OptIn(ExperimentalTime::class)
private fun PagedResult<Topic>.toProfileTopicPageV2(nowMs: Long): ProfileTopicPageV2 =
    ProfileTopicPageV2(
        items = data.map { topic ->
            ProfileTopicV2(
                topicId = topic.id,
                feed = topic.toFeedItem(nowMs),
            )
        },
        nextPage = nextCursor?.toIntOrNull(),
    )

@OptIn(ExperimentalTime::class)
private fun UserActionItem.toProfileActionV2(
    nowMs: Long,
    index: Int,
): ProfileActionV2 = ProfileActionV2(
    id = listOf(topicId, postNumber.toString(), postId ?: index.toString()).joinToString(":"),
    topicId = topicId,
    postNumber = postNumber,
    title = title,
    excerpt = excerpt,
    timeLabel = relativeTimeLabelV2(nowMs, createdAt.toEpochMilliseconds()),
    link = url.orEmpty(),
)

/** Discourse bios can be cooked HTML; the profile renders plain readable text. */
private fun String.plainBioV2(): String? =
    ArticleHtmlParserV2.toPlainText(this)
        .replace("\r", "")
        .replace(Regex("\\n{2,}"), "\n")
        .trim()
        .takeIf { it.isNotBlank() }

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
