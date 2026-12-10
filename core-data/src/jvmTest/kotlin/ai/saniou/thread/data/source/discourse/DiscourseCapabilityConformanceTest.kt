package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.repository.unimplementedProxy
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.SourceConformance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The Discourse connector advertises the whole read/write parity surface. This test fails if a
 * capability is promised without its connector (or a connector is wired without a capability),
 * which is exactly what the UI uses to decide whether to render an action.
 */
class DiscourseCapabilityConformanceTest {
    @Test
    fun everyAdvertisedCapabilityIsBackedByARegisteredConnector() {
        val context = DiscourseConnectorContext(
            api = unimplementedProxy(),
            sourceId = SOURCE_ID,
            sourceName = "Forum",
            baseUrl = "https://forum.example",
        )
        val source = CapabilitySource(discourseSourceCapabilities)

        val report = SourceConformance.inspect(
            source = source,
            search = source,
            userContent = source,
            posting = FakePosting,
            login = FakeLogin,
            feed = DiscourseFeedConnector(context),
            topicStream = DiscourseTopicStreamConnector(context),
            pollVoting = DiscoursePollVotingConnector(context),
            postReactions = DiscoursePostReactionConnector(context),
            solved = DiscourseSolvedConnector(context),
            topicTracking = DiscourseTopicTrackingConnector(context),
            notifications = DiscourseNotificationConnector(context),
            // Per-category subscription level; the connector reads `categories.json` and
            // writes `POST /category/{id}/notifications`.
            channelNotifyLevel = DiscourseCategoryNotifyConnector(context),
            bookmarks = DiscourseBookmarkConnector(context),
            userProfile = DiscourseUserProfileConnector(context),
            // Discourse follows are a real route (`PUT|DELETE /follow/{u}`), so the capability
            // is advertised and the conformance gate must see the connector that serves it.
            userRelation = DiscourseUserRelationConnector(context),
            invites = DiscourseInviteConnector(context),
            drafts = DiscourseDraftConnector(context),
            postActions = DiscoursePostActionConnector(context),
            postVoting = DiscoursePostVotingConnector(context),
            topicVote = DiscourseTopicVoteConnector(context),
            // Plugin-gated capabilities: both connectors exist and answer 404 with an
            // actionable message when the plugin is absent, so the capability is honest.
            assign = DiscourseAssignConnector(context),
            policy = DiscoursePolicyConnector(context),
            uploads = DiscourseUploadConnector(context),
            chat = DiscourseChatConnector(context),
            privateMessages = DiscoursePrivateMessageConnector(context),
            nestedThread = DiscourseNestedThreadConnector(context),
            topicSearch = DiscourseTopicSearchConnector(context),
            // 1.4: the three plugin connectors. The summary connector shares the live one
            // for its generation bus stream, exactly like `DiscourseSourceFactory`.
            postRevisions = DiscoursePostRevisionConnector(context),
            topicLive = DiscourseTopicLiveConnector(context),
            topicSummary = DiscourseTopicSummaryConnector(
                context,
                DiscourseTopicLiveConnector(context),
            ),
            // Another agent owns the boost connector; wiring it here only keeps the
            // conformance gate honest for the capability it advertises.
            boosts = DiscourseBoostConnector(
                context,
                PagingFamily.of(context.sourceId, SourceType.DISCOURSE),
            ),
            // `discourse-mini-app` serves `/mini-app-api` on the forum origin, so the
            // capability is a source capability and the connector must be present.
            miniApps = DiscourseMiniAppConnector(context),
        )

        assertTrue(report.isValid, report.violations.joinToString("; "))
        report.requireValid()
        assertTrue(source.capabilities.supportsTags)
        assertTrue(source.capabilities.supportsFeedFilters)
        assertTrue(source.capabilities.supportsNotifications)
        assertTrue(source.capabilities.supportsChannelNotifyLevel)
        assertTrue(source.capabilities.supportsServerBookmarks)
        assertTrue(source.capabilities.supportsUserProfile)
        assertTrue(source.capabilities.supportsUserBadges)
        assertTrue(source.capabilities.supportsFollowLists)
        assertTrue(source.capabilities.supportsInvites)
        assertTrue(source.capabilities.supportsChat)
        assertTrue(source.capabilities.supportsPrivateMessages)
        assertTrue(source.capabilities.supportsPollVoting)
        assertTrue(source.capabilities.supportsPostReactions)
        assertTrue(source.capabilities.supportsAcceptedAnswer)
        assertTrue(source.capabilities.supportsUserActionFilters)
        assertTrue(source.capabilities.supportsUserFollow)
        assertTrue(source.capabilities.supportsUserReactionHistory)
        assertTrue(source.capabilities.supportsUserBoostHistory)
        assertTrue(source.capabilities.supportsUserVoteHistory)
        assertTrue(source.capabilities.supportsUserSolvedHistory)
        assertTrue(source.capabilities.supportsPendingPosts)
        assertTrue(source.capabilities.supportsNestedTree)
        assertTrue(source.capabilities.supportsTopicSearch)
        assertTrue(source.capabilities.supportsPostRevisions)
        assertTrue(source.capabilities.supportsTopicSummary)
        assertTrue(source.capabilities.supportsTopicLive)
        assertTrue(source.capabilities.supportsBoost)
        assertTrue(source.capabilities.supportsPostVoting)
    }

    @Test
    fun missingChatConnectorIsRejectedWhenAdvertised() {
        val source = CapabilitySource(SourceCapabilities(supportsChat = true))

        val report = SourceConformance.inspect(source)

        assertTrue(!report.isValid)
        assertTrue(report.violations.any { "chat" in it })
    }

    @Test
    fun missingPrivateMessageConnectorIsRejectedWhenAdvertised() {
        val source = CapabilitySource(SourceCapabilities(supportsPrivateMessages = true))

        val report = SourceConformance.inspect(source)

        assertTrue(!report.isValid)
        assertTrue(report.violations.any { "private messages" in it })
    }

    @Test
    fun missingNotificationConnectorIsRejectedWhenAdvertised() {
        val source = CapabilitySource(
            discourseSourceCapabilities.copy(
                supportsNotifications = true,
                feed = FeedCapabilities.LatestOnly,
                supportsTopicWindow = false,
                supportsTopicTracking = false,
                supportsServerBookmarks = false,
                supportsServerDrafts = false,
                supportsPostActions = false,
                supportsUploadLookup = false,
                supportsUserProfile = false,
                supportsSearchSuggestions = false,
                supportsSearch = false,
                supportsTopicCreation = false,
                supportsReplies = false,
                supportsAttachments = false,
                supportsUserContent = false,
                supportsLogin = false,
            ),
        )

        val report = SourceConformance.inspect(source)

        assertTrue(!report.isValid)
        assertTrue(report.violations.any { "notifications" in it })
    }

    @Test
    fun missingInviteConnectorIsRejectedWhenAdvertised() {
        val source = CapabilitySource(SourceCapabilities(supportsInvites = true))

        val report = SourceConformance.inspect(source)

        assertTrue(!report.isValid)
        assertTrue(report.violations.any { "invites" in it })
    }

    @Test
    fun missingUserProfileConnectorIsRejectedForBadgesAndFollowLists() {
        val source = CapabilitySource(
            SourceCapabilities(supportsUserBadges = true, supportsFollowLists = true),
        )

        val report = SourceConformance.inspect(source)

        assertTrue(!report.isValid)
        assertTrue(report.violations.any { "user badges" in it })
        assertTrue(report.violations.any { "follow lists" in it })
    }

    private class CapabilitySource(override val capabilities: SourceCapabilities) : Source,
        ai.saniou.thread.domain.source.ForumSearchConnector,
        ai.saniou.thread.domain.source.UserContentConnector {
        override val id: String = SOURCE_ID
        override val sourceId: String = SOURCE_ID
        override val name: String = "Forum"
        override val isInitialized: Flow<Boolean> = flowOf(true)
        override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")

        override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
        override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
        override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
            Result.failure(UnsupportedOperationException())
        override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
        override fun searchTopics(query: String) =
            kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty<Topic>())
        override fun searchComments(query: String) =
            kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty<ai.saniou.thread.domain.model.forum.Comment>())
        override fun searchUsers(query: String) =
            kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty<ai.saniou.thread.domain.model.forum.Author>())
        override fun getUserTopics(userId: String) =
            kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty<Topic>())
        override fun getUserComments(userId: String) =
            kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty<ai.saniou.thread.domain.model.forum.Comment>())
    }

    private object FakePosting : PostingConnector {
        override val sourceId: String = SOURCE_ID
        override suspend fun createThread(channelId: String, draft: PostDraft) = PostResult(sourceId)
        override suspend fun createReply(topicId: String, draft: PostDraft) = PostResult(sourceId)
    }

    private object FakeLogin : LoginConnector {
        override val sourceId: String = SOURCE_ID
        override val strategy: LoginStrategy = LoginStrategy.Api("Login")
        override suspend fun login(inputs: Map<String, String>): Account {
            val now = kotlin.time.Clock.System.now()
            return Account(
                id = sourceId,
                sourceId = sourceId,
                alias = "Forum",
                value = "key",
                uid = null,
                avatar = null,
                extraData = null,
                sort = 0,
                isCurrent = true,
                lastUsedAt = now,
                createdAt = now,
            )
        }
    }

    private companion object {
        const val SOURCE_ID = "forum"
    }
}
