package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.InviteLink
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

class SourceConformanceTest {
    @Test
    fun acceptsCapabilitiesBackedByMatchingConnectors() {
        val source = ContractSource(
            capabilities = SourceCapabilities(supportsReplies = true, supportsAttachments = true),
        )
        val report = SourceConformance.inspect(source, posting = ContractPosting(source.id))

        assertTrue(report.isValid)
        report.requireValid()
    }

    @Test
    fun rejectsAMultipleAttachmentPromiseWithoutAttachmentSupport() {
        val source = ContractSource(
            capabilities = SourceCapabilities(
                supportsMultipleAttachments = true,
                maxAttachmentsPerPost = 5,
            ),
        )
        val report = SourceConformance.inspect(source, posting = ContractPosting(source.id))

        assertTrue(
            report.violations.any { it.contains("multiple attachments require attachment support") },
            report.violations.joinToString("; "),
        )
    }

    @Test
    fun rejectsAMultiAttachmentPromiseWithACeilingBelowTwo() {
        val source = ContractSource(
            capabilities = SourceCapabilities(
                supportsTopicCreation = true,
                supportsAttachments = true,
                supportsMultipleAttachments = true,
                maxAttachmentsPerPost = 1,
            ),
        )
        val report = SourceConformance.inspect(source, posting = ContractPosting(source.id))

        assertTrue(
            report.violations.any { it.contains("maxAttachmentsPerPost >= 2") },
            report.violations.joinToString("; "),
        )
    }

    @Test
    fun acceptsAMultiAttachmentSourceWithARealCeiling() {
        val source = ContractSource(
            capabilities = SourceCapabilities(
                supportsTopicCreation = true,
                supportsAttachments = true,
                supportsMultipleAttachments = true,
                maxAttachmentsPerPost = 10,
            ),
        )
        val report = SourceConformance.inspect(source, posting = ContractPosting(source.id))

        assertTrue(report.isValid, report.violations.joinToString("; "))
    }

    @Test
    fun rejectsAdvertisedCapabilityWithoutConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsSearch = true))

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source).requireValid()
        }
    }

    @Test
    fun rejectsHiddenRegisteredCapability() {
        val source = ContractSource()

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source, posting = ContractPosting(source.id)).requireValid()
        }
    }

    @Test
    fun rejectsAdvertisedNotificationCapabilityWithoutConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsNotifications = true))

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source).requireValid()
        }
    }

    @Test
    fun rejectsAdvertisedFeedFiltersWithoutConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(feed = FeedCapabilities(setOf(FeedFilter.LATEST, FeedFilter.HOT))))

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source).requireValid()
        }
    }

    @Test
    fun rejectsRegisteredFeedConnectorThatIsNotAdvertised() {
        val source = ContractSource()

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source, feed = ContractFeed(source.id)).requireValid()
        }
    }

    @Test
    fun acceptsFeedCapabilityBackedByConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(feed = FeedCapabilities(setOf(FeedFilter.LATEST, FeedFilter.HOT))))

        SourceConformance.inspect(source, feed = ContractFeed(source.id)).requireValid()
    }

    @Test
    fun rejectsAdvertisedChatCapabilityWithoutConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsChat = true))

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source).requireValid()
        }
    }

    @Test
    fun acceptsChatCapabilityBackedByConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsChat = true))

        SourceConformance.inspect(source, chat = ContractChat(source.id)).requireValid()
    }

    @Test
    fun rejectsAdvertisedPrivateMessagesWithoutConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsPrivateMessages = true))

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source).requireValid()
        }
    }

    @Test
    fun rejectsRegisteredPrivateMessageConnectorThatIsNotAdvertised() {
        val source = ContractSource()

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(
                source,
                privateMessages = ContractPrivateMessages(source.id),
            ).requireValid()
        }
    }

    @Test
    fun rejectsAdvertisedInvitesWithoutConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsInvites = true))

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source).requireValid()
        }
    }

    @Test
    fun rejectsRegisteredInviteConnectorThatIsNotAdvertised() {
        val source = ContractSource()

        assertFailsWith<IllegalArgumentException> {
            SourceConformance.inspect(source, invites = ContractInvites(source.id)).requireValid()
        }
    }

    @Test
    fun acceptsInvitesCapabilityBackedByConnector() {
        val source = ContractSource(capabilities = SourceCapabilities(supportsInvites = true))

        SourceConformance.inspect(source, invites = ContractInvites(source.id)).requireValid()
    }

    @Test
    fun rejectsBadgesAndFollowListsWithoutProfileConnector() {
        val source = ContractSource(
            capabilities = SourceCapabilities(
                supportsUserBadges = true,
                supportsFollowLists = true,
            ),
        )

        val report = SourceConformance.inspect(source)

        assertTrue(!report.isValid)
        assertTrue(report.violations.any { "user badges" in it })
        assertTrue(report.violations.any { "follow lists" in it })
    }

    @Test
    fun acceptsBadgesAndFollowListsWithProfileConnector() {
        val source = ContractSource(
            capabilities = SourceCapabilities(
                supportsUserProfile = true,
                supportsUserBadges = true,
                supportsFollowLists = true,
            ),
        )

        SourceConformance.inspect(
            source,
            userProfile = ContractUserProfile(source.id),
        ).requireValid()
    }
}

private class ContractFeed(override val sourceId: String) : FeedConnector {
    override suspend fun getFeedPage(request: FeedRequest) =
        Result.success(PagedResult<Topic>(emptyList(), null, null))
}

private class ContractPosting(override val sourceId: String) : PostingConnector {
    override suspend fun createThread(channelId: String, draft: PostDraft) = PostResult(sourceId)
    override suspend fun createReply(topicId: String, draft: PostDraft) = PostResult(sourceId)
}

private class ContractChat(override val sourceId: String) : ChatConnector

private class ContractPrivateMessages(override val sourceId: String) : PrivateMessageConnector

private class ContractInvites(override val sourceId: String) : InviteConnector {
    override suspend fun list(): Result<List<InviteLink>> = Result.success(emptyList())

    override suspend fun create(
        email: String?,
        maxRedemptions: Int?,
        expiresAt: Instant?,
    ): Result<InviteLink> = Result.failure(UnsupportedOperationException())

    override suspend fun revoke(id: String): Result<Unit> = Result.success(Unit)
}

private class ContractUserProfile(
    override val sourceId: String,
) : UserProfileConnector {
    override suspend fun getProfile(username: String): Result<UserProfile> =
        Result.failure(UnsupportedOperationException())

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        Result.failure(UnsupportedOperationException())

    override suspend fun getSummary(username: String): Result<UserSummary> =
        Result.failure(UnsupportedOperationException())

    override suspend fun getActions(
        username: String,
        filter: String?,
        offset: Int,
    ): Result<List<UserActionItem>> = Result.failure(UnsupportedOperationException())

    override suspend fun getCreatedTopics(
        username: String,
        page: Int,
    ): Result<PagedResult<Topic>> = Result.failure(UnsupportedOperationException())
}

private class ContractSource(
    override val capabilities: SourceCapabilities = SourceCapabilities(),
) : Source {
    override val id = "contract"
    override val name = "Contract"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels() = Result.success(Unit)
    override suspend fun getChannelTopics(channelId: String, cursor: String?, isTimeline: Boolean) =
        Result.success(PagedResult<Topic>(emptyList(), null, null))
    override suspend fun getTopicDetail(threadId: String, page: Int) =
        Result.failure<Topic>(UnsupportedOperationException())
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}
