package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseFollowUser
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainBadges
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainItem
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainPage
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.PendingPost
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserBadgePage
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.network.SaniouResult

/** Public profile, card, summary, activity stream and authored topics of a Discourse user. */
class DiscourseUserProfileConnector internal constructor(
    private val context: DiscourseConnectorContext,
    family: PagingFamily = PagingFamily.of(context.sourceId, SourceType.DISCOURSE),
) : UserProfileConnector {
    private val history = DiscourseUserHistoryReader(context, family)

    override val sourceId: String get() = context.sourceId

    override suspend fun getProfile(username: String): Result<UserProfile> =
        discourseCall { context.api.getUser(username) }
            .map { it.user.toDomain(context.baseUrl) }

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        discourseCall { context.api.getUserCard(username, topicId) }
            .map { it.user.toDomain(context.baseUrl) }

    /**
     * Flag this profile with a flag id the server offered in `available_profile_flag_ids`.
     *
     * `confirmed` only travels for the `illegal` flag: Discourse rejects the request with
     * `InvalidParameters(:confirmed)` when `flag.name_key == "illegal"` and the literal `"true"`
     * is missing, and ignores the field for every other flag. Sending it unconditionally would
     * still work, but sending it only where the server looks keeps the request shape honest.
     */
    override suspend fun reportProfile(
        username: String,
        flagTypeId: Int,
        message: String?,
        confirmed: Boolean,
    ): Result<Unit> = discourseCall {
        context.api.flagUserProfile(
            username = username,
            flagTypeId = flagTypeId,
            message = message?.trim()?.takeIf { it.isNotBlank() },
            confirmed = if (confirmed) "true" else null,
        )
    }.map { }

    override suspend fun getSummary(username: String): Result<UserSummary> =
        discourseCall { context.api.getUserSummary(username) }
            .map {
                it.toDomain(
                    username = username,
                    sourceId = context.sourceId,
                    sourceName = context.sourceName,
                    sourceBaseUrl = context.baseUrl,
                )
            }

    override suspend fun getActions(
        username: String,
        filter: String?,
        offset: Int,
    ): Result<List<UserActionItem>> =
        discourseCall { context.api.getUserActions(username, filter, offset) }
            .map { response -> response.userActions.map { it.toDomainItem(context.baseUrl) } }

    override suspend fun getCreatedTopics(username: String, page: Int): Result<PagedResult<Topic>> =
        discourseCall { context.api.getCreatedTopics(username, page) }.map { response ->
            val users = response.users.associateBy { it.id }
            val categoryNames = context.resolveCategoryNames()
            val topics = response.topicList.topics.map { topic ->
                topic.toDomainTopic(
                    users,
                    context.sourceId,
                    context.sourceName,
                    context.baseUrl,
                    categoryNames,
                )
            }
            PagedResult(
                data = topics,
                prevCursor = if (page > 0) (page - 1).toString() else null,
                nextCursor = if (response.topicList.moreTopicsUrl != null) {
                    (page + 1).toString()
                } else {
                    null
                },
            )
        }

    override suspend fun getUserBadges(username: String): Result<List<UserBadge>> =
        discourseCall { context.api.getUserBadges(username, grouped = true) }
            .map { it.toDomainBadges(context.baseUrl) }

    override suspend fun getBadges(): Result<UserBadgePage> =
        discourseCall { context.api.getBadges() }
            .map { it.toDomainPage(context.baseUrl) }

    override suspend fun getFollowers(username: String, page: Int): Result<FollowListPage> =
        followList(page) { context.api.getFollowers(username) }

    override suspend fun getFollowing(username: String, page: Int): Result<FollowListPage> =
        followList(page) { context.api.getFollowing(username) }

    /**
     * The discourse-follow plugin returns the whole list without pagination. Page 0 maps the
     * list; a page > 0 reports an empty page with `more = false` instead of duplicating rows.
     */
    private suspend fun followList(
        page: Int,
        block: suspend () -> SaniouResult<List<DiscourseFollowUser>>,
    ): Result<FollowListPage> = discourseCall(block).map { users ->
        if (page <= 0) {
            users.toDomainPage(0, context.baseUrl)
        } else {
            FollowListPage(users = emptyList(), page = page, more = false)
        }
    }

    // ---- Plugin activity slices and the owner's moderation queue -----------------------------

    override fun historyRequest(slice: UserHistorySlice, username: String): PageRequest? =
        history.historyRequest(slice, username)

    override suspend fun getHistory(
        slice: UserHistorySlice,
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> = history.history(slice, username, request)

    override suspend fun getPendingPosts(username: String): Result<List<PendingPost>> =
        history.pendingPosts(username)

    override suspend fun withdrawPendingPost(reviewableId: String): Result<Unit> =
        history.withdrawPendingPost(reviewableId)
}
