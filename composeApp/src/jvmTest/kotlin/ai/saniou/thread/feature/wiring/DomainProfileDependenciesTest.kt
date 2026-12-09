package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Account as DomainAccount
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.FollowUser
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserBadgePage
import ai.saniou.thread.domain.model.user.PendingPost as DomainPendingPost
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.profile.ProfileStatKey
import ai.saniou.thread.feature.profile.ProfileStatsPrefs
import ai.saniou.thread.feature.wiring.StoredProfileStatsPrefs
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.feature.profile.PROFILE_AVATAR_MAX_BYTES
import ai.saniou.thread.feature.profile.ProfileFollowKind
import ai.saniou.thread.feature.profile.ProfileOrigin
import ai.saniou.thread.feature.profile.ProfileTab
import ai.saniou.thread.feature.profile.ProfileUnsupportedException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.reflect.KType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest

class DomainProfileDependenciesTest {

    private val nowMs = 2_000_000_000L

    @Test
    fun fullProfileConnectorMapsEveryReturnedField() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()

        assertEquals(ProfileOrigin.Full, profile.origin)
        assertEquals("discourse", profile.sourceId)
        assertEquals("Discourse", profile.sourceName)
        assertEquals("alice", profile.username)
        assertEquals("Alice", profile.displayName)
        assertEquals("https://cdn.example.com/alice.png", profile.avatarUrl)
        assertEquals("Hello world", profile.bio)
        assertEquals("Regular", profile.title)
        assertEquals(3, profile.trustLevel)
        assertTrue(profile.isModerator)
        assertFalse(profile.isAdmin)
        assertEquals(12, profile.topicCount)
        assertEquals(345, profile.postCount)
        assertEquals(890, profile.likesReceived)
        assertEquals(90, profile.followerCount)
        assertEquals(8, profile.followingCount)
        assertFalse(profile.isFollowing)
        // No relation connector is registered here, so the follow affordance stays off even
        // though the payload says `can_follow`: the adapter is the authority on capability.
        assertFalse(profile.canFollow)
        assertFalse(profile.canReport)
        assertNotNull(profile.joinedLabel)
        assertNotNull(profile.lastSeenLabel)
        assertEquals(ThreadSource.Discourse, profile.accent)
    }

    @Test
    fun relationFallbackMapsOnlyTheFieldsItProvides() = runTest {
        val relation = ProfileTestUserRelationConnector(
            sourceId = "tieba",
            profile = Result.success(
                UserRelationProfile(
                    userId = "778899",
                    name = "贴吧用户",
                    avatar = "https://cdn.example.com/tieba.png",
                    intro = "只在贴吧出现。",
                    isFollowing = true,
                    fansCount = 41L,
                    followCount = 7L,
                    sex = 2,
                ),
            ),
        )
        val dependencies = dependencies(
            profile = null,
            relation = relation,
            source = profileTestSource("tieba", "贴吧"),
        )

        val profile = dependencies.load("tieba", "778899").getOrThrow()

        assertEquals(ProfileOrigin.RelationOnly, profile.origin)
        assertEquals("贴吧用户", profile.displayName)
        assertEquals("", profile.username)
        assertEquals("只在贴吧出现。", profile.bio)
        assertEquals(41, profile.followerCount)
        assertEquals(7, profile.followingCount)
        assertTrue(profile.isFollowing)
        assertTrue(profile.canFollow)
        assertNull(profile.trustLevel)
        assertNull(profile.topicCount)
        assertNull(profile.postCount)
        assertNull(profile.joinedLabel)
        assertFalse(profile.isAdmin)
        assertFalse(profile.isModerator)
        assertEquals(ThreadSource.Tieba, profile.accent)
    }

    @Test
    fun sourceWithoutProfileOrRelationIsUnsupported() = runTest {
        val dependencies = dependencies(
            profile = null,
            relation = null,
            source = profileTestSource("nmb", "A岛"),
        )

        val result = dependencies.load("nmb", "anon")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ProfileUnsupportedException)
    }

    @Test
    fun summaryTopicsAndActionsKeepRealFieldsAndPaging() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile()),
            summary = Result.success(
                UserSummary(
                    daysVisited = 128,
                    postsReadCount = 9_876,
                    topicsEntered = 543,
                    likesGiven = 67,
                    likesReceived = 890,
                    topicCount = 12,
                    postCount = 345,
                    timeReadSeconds = 7_200,
                    bookmarkCount = 21,
                ),
            ),
            topics = Result.success(
                PagedResult(
                    data = listOf(domainTopic("t1", "第一条")),
                    nextCursor = "2",
                ),
            ),
            actions = Result.success(
                listOf(
                    domainAction("t1", postNumber = 12, title = "第一条", excerpt = "真实摘要"),
                ),
            ),
        )
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val summary = dependencies.summary("discourse", "alice").getOrThrow()
        assertEquals(128, summary.daysVisited)
        assertEquals(9_876, summary.postsReadCount)
        assertEquals(543, summary.topicsEntered)
        assertEquals(7_200, summary.timeReadSeconds)
        assertEquals(21, summary.bookmarkCount)

        val topics = dependencies.topics(
            "discourse",
            "alice",
            anchor = PageAnchor.Start,
        ).getOrThrow()
        assertEquals(listOf("t1"), topics.items.map { it.topicId })
        assertEquals("第一条", topics.items.single().feed.title)
        // `more_topics_url` 是真实的 more 信号；令牌解回连接器第 1 页。
        assertEquals(
            1,
            profileTopicsTokens("discourse", "alice").decode(checkNotNull(topics.nextToken)),
        )
        assertEquals(listOf(0), connector.topicRequests)

        // 适配器把令牌里的 native 页码翻成 user_actions 的 offset（零基 30）。
        val actionsAnchor = PageAnchor.After(
            profileActionsTokens(
                sourceId = "discourse",
                userId = "alice",
                tab = ProfileTab.Activity,
                filter = "5",
            ).encode(1),
        )
        val actions = dependencies.actions(
            sourceId = "discourse",
            userId = "alice",
            tab = ProfileTab.Activity,
            filter = "5",
            anchor = actionsAnchor,
        ).getOrThrow()
        assertEquals(1, actions.items.size)
        assertEquals("回复 #12", actions.items.single().label)
        assertEquals("t1", actions.items.single().topicId)
        // user_actions 没有 more/total 标记：适配器不伪造下一页令牌。
        assertNull(actions.nextToken)
        assertEquals(Triple("alice", "5", 30), connector.actionRequests.single())
    }

    @Test
    fun followBlockCopyAndOpenThreadReachTheirPorts() = runTest {
        val relation = ProfileTestUserRelationConnector(
            sourceId = "tieba",
            followResult = Result.success("已关注"),
            unfollowResult = Result.success("已取消关注"),
        )
        val blocks = ProfileTestContentBlockRepository()
        var copied: String? = null
        var opened: Pair<String, String>? = null
        val dependencies = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(
                listOf(profileTestSource("tieba", "贴吧")),
            ),
            registry = DefaultConnectorRegistry(
                sources = setOf(profileTestSource("tieba", "贴吧")),
                userRelationConnectors = setOf(relation),
            ),
            contentBlockRepository = blocks,
            onCopy = { copied = it },
            onOpenThread = { sourceId, topicId -> opened = sourceId to topicId },
            nowMs = { nowMs },
        )

        assertEquals("已关注", dependencies.follow("tieba", "778899").getOrThrow())
        assertEquals("已取消关注", dependencies.unfollow("tieba", "778899").getOrThrow())
        assertEquals(listOf("778899"), relation.follows)
        assertEquals(listOf("778899"), relation.unfollows)

        dependencies.block("tieba", "778899").getOrThrow()
        assertEquals(listOf("778899"), blocks.blockedUsers)
        assertEquals(listOf("778899"), blocks.rules.map { it.userId })

        dependencies.copyId("778899")
        assertEquals("778899", copied)

        dependencies.openThread("tieba", "t1")
        assertEquals("tieba" to "t1", opened)
    }

    @Test
    fun reportRemainsUnavailable() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()
        val report = dependencies.report("discourse", "alice")

        assertFalse(profile.canReport)
        assertTrue(report.isFailure)
    }

    @Test
    fun currentAccountMarksTheProfileAsSelfAndDisablesFollow() = runTest {
        val account = DomainAccount(
            id = "account-1",
            sourceId = "discourse",
            alias = "alice",
            value = "cookie",
            uid = "alice",
            avatar = null,
            extraData = null,
            sort = 0,
            isCurrent = true,
            lastUsedAt = Instant.fromEpochMilliseconds(0),
            createdAt = Instant.fromEpochMilliseconds(0),
        )
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val relation = ProfileTestUserRelationConnector(sourceId = "discourse")
        val dependencies = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(
                listOf(profileTestSource("discourse", "Discourse")),
            ),
            registry = DefaultConnectorRegistry(
                sources = setOf(profileTestSource("discourse", "Discourse")),
                userProfileConnectors = setOf(connector),
                userRelationConnectors = setOf(relation),
            ),
            accountRepository = ProfileTestAccountRepository(listOf(account)),
            nowMs = { nowMs },
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()

        assertTrue(profile.isCurrentUser)
        assertFalse(profile.canFollow)
        assertTrue(profile.canEditProfile)
    }

    @Test
    fun canEditProfileRequiresBothSelfAndAWriter() = runTest {
        val relation = ProfileTestUserRelationConnector(sourceId = "tieba")
        val selfWithoutRelation = dependencies(
            profile = ProfileTestUserProfileConnector(profile = Result.success(domainProfile())),
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
            account = profileTestAccount("discourse", "alice"),
        )
        assertFalse(selfWithoutRelation.load("discourse", "alice").getOrThrow().canEditProfile)

        val relationSource = profileTestSource("tieba", "贴吧")
        val otherUser = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(relationSource)),
            registry = DefaultConnectorRegistry(
                sources = setOf(relationSource),
                userRelationConnectors = setOf(relation),
            ),
            accountRepository = ProfileTestAccountRepository(listOf(profileTestAccount("tieba", "778899"))),
            nowMs = { nowMs },
        )
        assertFalse(otherUser.load("tieba", "someone-else").getOrThrow().canEditProfile)

        assertTrue(otherUser.load("tieba", "778899").getOrThrow().canEditProfile)
    }

    @Test
    fun updateProfileMapsTheRequestAndReturnsSuccess() = runTest {
        val relation = ProfileTestUserRelationConnector(sourceId = "tieba")
        val dependencies = relationDependencies(relation)

        val result = dependencies.updateProfile(
            sourceId = "tieba",
            userId = "778899",
            nickname = "  新昵称  ",
            intro = "  新的简介  ",
            sex = 2,
            birthdayTimeSec = 1_234_567L,
        )

        assertTrue(result.isSuccess)
        assertEquals(
            listOf(
                ProfileEditRequest(
                    nickName = "新昵称",
                    intro = "新的简介",
                    sex = 2,
                    birthdayTimeSec = 1_234_567L,
                ),
            ),
            relation.updates,
        )
    }

    @Test
    fun updateProfileRejectsBlankAndOversizedFieldsWithoutCallingTheConnector() = runTest {
        val relation = ProfileTestUserRelationConnector(sourceId = "tieba")
        val dependencies = relationDependencies(relation)

        assertTrue(
            dependencies.updateProfile("tieba", "778899", "   ", "", null, null).isFailure,
        )
        assertTrue(
            dependencies.updateProfile("tieba", "778899", "昵称", "i".repeat(501), null, null)
                .isFailure,
        )
        assertTrue(
            dependencies.updateProfile("tieba", "778899", "昵称", "i".repeat(500), null, null)
                .isSuccess,
        )
        assertEquals(1, relation.updates.size)
    }

    @Test
    fun updateProfileWithoutARelationConnectorIsUnsupported() = runTest {
        val source = profileTestSource("nmb", "A岛")
        val dependencies = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(sources = setOf(source)),
            nowMs = { nowMs },
        )

        val result = dependencies.updateProfile("nmb", "anon", "昵称", "", null, null)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ProfileUnsupportedException)
    }

    @Test
    fun uploadAvatarPicksBytesAndReturnsTheConnectorUrl() = runTest {
        val attachment = PostAttachment(
            fileName = "avatar.png",
            bytes = byteArrayOf(1, 2, 3),
            contentType = "image/png",
        )
        val relation = ProfileTestUserRelationConnector(
            sourceId = "tieba",
            uploadResult = Result.success("https://cdn.example.com/new-avatar.png"),
        )
        val dependencies = relationDependencies(
            relation,
            picker = AttachmentPicker { attachment },
        )

        val result = dependencies.uploadAvatar("tieba", "778899")

        assertEquals("https://cdn.example.com/new-avatar.png", result.getOrThrow())
        assertEquals(
            listOf(Triple("avatar.png", "image/png", attachment.bytes.toList())),
            relation.uploads.map { Triple(it.fileName, it.contentType, it.bytes.toList()) },
        )
    }

    @Test
    fun cancelledAvatarPickerIsANullSuccessNotAFailure() = runTest {
        val relation = ProfileTestUserRelationConnector(sourceId = "tieba")
        val dependencies = relationDependencies(relation, picker = AttachmentPicker { null })

        val result = dependencies.uploadAvatar("tieba", "778899")

        assertTrue(result.isSuccess)
        assertNull(result.getOrThrow())
        assertTrue(relation.uploads.isEmpty())
    }

    @Test
    fun avatarValidationAndMissingPickerFailHonestly() = runTest {
        val relation = ProfileTestUserRelationConnector(sourceId = "tieba")

        val empty = relationDependencies(
            relation,
            picker = AttachmentPicker { PostAttachment("empty.png", byteArrayOf(), "image/png") },
        ).uploadAvatar("tieba", "778899")
        assertTrue(empty.isFailure)

        val tooLarge = relationDependencies(
            relation,
            picker = AttachmentPicker {
                PostAttachment(
                    "huge.png",
                    ByteArray(PROFILE_AVATAR_MAX_BYTES + 1),
                    "image/png",
                )
            },
        ).uploadAvatar("tieba", "778899")
        assertTrue(tooLarge.isFailure)

        val noPicker = relationDependencies(relation).uploadAvatar("tieba", "778899")
        assertTrue(noPicker.isFailure)
        assertTrue(relation.uploads.isEmpty())
    }

    @Test
    fun uploadAvatarWithoutARelationConnectorIsUnsupported() = runTest {
        val source = profileTestSource("nmb", "A岛")
        val dependencies = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(sources = setOf(source)),
            attachmentPicker = AttachmentPicker {
                PostAttachment("avatar.png", byteArrayOf(1), "image/png")
            },
            nowMs = { nowMs },
        )

        val result = dependencies.uploadAvatar("nmb", "anon")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ProfileUnsupportedException)
    }

    @Test
    fun badgesAndFollowListsMapOnlyRealConnectorData() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile()),
            badges = Result.success(
                listOf(
                    UserBadge(
                        id = "7",
                        name = "资深读者",
                        description = "阅读了大量主题",
                        iconUrl = "https://cdn.example.com/badges/reader.png",
                        grantedAt = Instant.fromEpochMilliseconds(nowMs - 90L * 24 * 60 * 60 * 1000),
                        count = 3,
                        badgeTypeId = 2,
                    ),
                    UserBadge(
                        id = "8",
                        name = "欢迎",
                        description = "完成第一次发帖",
                        iconUrl = "hand-wave",
                    ),
                ),
            ),
            followers = Result.success(
                FollowListPage(
                    users = listOf(
                        FollowUser(
                            id = "42",
                            username = "bob",
                            name = "Bob",
                            avatar = "https://cdn.example.com/bob.png",
                            title = "Regular",
                        ),
                    ),
                    page = 0,
                    more = true,
                ),
            ),
            following = Result.success(
                FollowListPage(
                    users = listOf(FollowUser(id = "43", username = "carol")),
                    page = 1,
                    more = false,
                ),
            ),
        )
        val source = profileTestSource(
            id = "discourse",
            name = "Discourse",
            capabilities = SourceCapabilities(
                supportsUserBadges = true,
                supportsFollowLists = true,
            ),
        )
        val dependencies = dependencies(profile = connector, relation = null, source = source)

        val profile = dependencies.load("discourse", "alice").getOrThrow()
        assertTrue(profile.supportsBadges)
        assertTrue(profile.supportsFollowLists)

        val badges = dependencies.badges("discourse", "alice").getOrThrow()
        assertEquals(listOf("7", "8"), badges.map { it.id })
        assertEquals("资深读者", badges.first().name)
        assertEquals(3, badges.first().count)
        assertEquals("https://cdn.example.com/badges/reader.png", badges.first().iconImageUrl)
        assertNull(badges.first().iconName)
        assertNotNull(badges.first().grantedLabel)
        // Discourse `icon` is a font name, not a URL: it must not become an image.
        assertNull(badges[1].iconImageUrl)
        assertEquals("hand-wave", badges[1].iconName)

        val followers = dependencies.followers(
            "discourse",
            "alice",
            anchor = PageAnchor.Start,
        ).getOrThrow()
        assertEquals(listOf("bob"), followers.users.map { it.username })
        assertEquals("Bob", followers.users.single().displayName)
        assertEquals("bob", followers.users.single().routeId)
        assertEquals("https://cdn.example.com/bob.png", followers.users.single().avatarUrl)
        assertTrue(followers.hasMore)
        assertEquals(
            1,
            profileFollowersTokens("discourse", "alice", ProfileFollowKind.Followers)
                .decode(checkNotNull(followers.nextToken)),
        )

        val followingAnchor = PageAnchor.After(
            profileFollowersTokens("discourse", "alice", ProfileFollowKind.Following).encode(1),
        )
        val following = dependencies.following(
            "discourse",
            "alice",
            anchor = followingAnchor,
        ).getOrThrow()
        assertEquals("carol", following.users.single().routeId)
        assertFalse(following.hasMore)
        assertNull(following.nextToken)
        assertEquals(listOf(0), connector.followerRequests)
        assertEquals(listOf(1), connector.followingRequests)
    }

    @Test
    fun extrasStayHiddenWithoutTheDeclaredCapability() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()
        assertFalse(profile.supportsBadges)
        assertFalse(profile.supportsBadgeCatalog)
        assertFalse(profile.supportsFollowLists)
        assertTrue(dependencies.badges("discourse", "alice").isFailure)
        assertTrue(dependencies.badgeCatalog("discourse").isFailure)
        assertTrue(
            dependencies.followers("discourse", "alice", PageAnchor.Start).isFailure,
        )
        assertTrue(connector.badgeRequests == 0)
        assertEquals(0, connector.badgeCatalogRequests)
    }

    @Test
    fun badgeCatalogUsesTheConnectorAndMapsCatalogEntries() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile()),
            badgeCatalog = Result.success(
                UserBadgePage(
                    badges = listOf(
                        UserBadge(
                            id = "7",
                            name = "Welcome",
                            description = "Joined the forum",
                            iconUrl = "hand-wave",
                            badgeTypeId = 3,
                        ),
                    ),
                    total = 1,
                ),
            ),
        )
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource(
                "discourse",
                "Discourse",
                SourceCapabilities(
                    supportsUserProfile = true,
                    supportsUserBadges = true,
                    supportsBadgeCatalog = true,
                ),
            ),
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()
        val catalog = dependencies.badgeCatalog("discourse").getOrThrow()

        assertTrue(profile.supportsBadgeCatalog)
        assertEquals(1, catalog.total)
        assertEquals("Welcome", catalog.items.single().name)
        assertEquals("hand-wave", catalog.items.single().iconUrl)
        assertEquals(3, catalog.items.single().badgeTypeId)
        assertEquals(1, connector.badgeCatalogRequests)
    }

    private fun relationDependencies(
        relation: UserRelationConnector,
        picker: AttachmentPicker? = null,
    ): DomainProfileDependencies {
        val source = profileTestSource("tieba", "贴吧")
        return DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                userRelationConnectors = setOf(relation),
            ),
            attachmentPicker = picker,
            nowMs = { nowMs },
        )
    }

    @Test
    fun activityFilterCapabilityNeedsBothTheDeclarationAndTheProfileConnector() = runTest {
        val declared = SourceCapabilities.Default.copy(supportsUserActionFilters = true)
        val withConnector = dependencies(
            profile = ProfileTestUserProfileConnector(profile = Result.success(domainProfile())),
            relation = null,
            source = profileTestSource("discourse", "Discourse", declared),
        ).load("discourse", "alice").getOrThrow()
        assertTrue(withConnector.supportsActionFilters)

        val withoutDeclaration = dependencies(
            profile = ProfileTestUserProfileConnector(profile = Result.success(domainProfile())),
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        ).load("discourse", "alice").getOrThrow()
        assertFalse(withoutDeclaration.supportsActionFilters)

        // A declared capability on a relation-only page is not a filterable stream.
        val relationOnly = dependencies(
            profile = null,
            relation = ProfileTestUserRelationConnector(
                sourceId = "tieba",
                profile = Result.success(
                    UserRelationProfile(
                        userId = "778899",
                        name = "贴吧用户",
                        avatar = null,
                        intro = null,
                        isFollowing = false,
                        fansCount = 0L,
                        followCount = 0L,
                        sex = 0,
                    ),
                ),
            ),
            source = profileTestSource("tieba", "贴吧", declared),
        ).load("tieba", "778899").getOrThrow()
        assertFalse(relationOnly.supportsActionFilters)
    }

    @Test
    fun activityFilterIsForwardedUnchangedAndTheTokenMapsToTheOffset() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile()),
            actions = Result.success(
                listOf(
                    domainAction("1", 1, "First", "one"),
                    domainAction("2", 2, "Second", "two"),
                ),
            ),
        )
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )
        val anchor = PageAnchor.After(
            profileActionsTokens(
                sourceId = "discourse",
                userId = "alice",
                tab = ProfileTab.Replies,
                filter = "1",
            ).encode(1),
        )

        val page = dependencies.actions(
            sourceId = "discourse",
            userId = "alice",
            tab = ProfileTab.Replies,
            filter = "1",
            anchor = anchor,
        ).getOrThrow()

        assertEquals(1, connector.actionRequests.size)
        val (username, filter, offset) = connector.actionRequests.single()
        assertEquals("alice", username)
        assertEquals("1", filter)
        assertEquals(30, offset)
        assertEquals(2, page.items.size)
        // 端点没有 more 标记：不伪造 (offset + size) 的下一页。
        assertNull(page.nextToken)
        assertFalse(page.hasMore)
    }

    private fun dependencies(
        profile: UserProfileConnector?,
        relation: UserRelationConnector?,
        source: Source,
        account: DomainAccount? = null,
    ): DomainProfileDependencies = DomainProfileDependencies(
        sourceRepository = ProfileTestSourceRepository(listOf(source)),
        registry = DefaultConnectorRegistry(
            sources = setOf(source),
            userProfileConnectors = setOfNotNull(profile),
            userRelationConnectors = setOfNotNull(relation),
        ),
        accountRepository = account?.let { ProfileTestAccountRepository(listOf(it)) },
        nowMs = { nowMs },
    )

    private fun reportDependencies(
        connector: ProfileTestUserProfileConnector,
    ): DomainProfileDependencies = DomainProfileDependencies(
        sourceRepository = ProfileTestSourceRepository(
            listOf(profileTestSource("discourse", "Discourse")),
        ),
        registry = DefaultConnectorRegistry(
            sources = setOf(profileTestSource("discourse", "Discourse")),
            userProfileConnectors = setOf(connector),
        ),
        nowMs = { nowMs },
    )

    @Test
    fun reportUserFlagsTheProfileWithTheServersOwnFirstFlagId() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile().copy(availableProfileFlagIds = listOf(3, 7))),
        )
        val dependencies = reportDependencies(connector)

        dependencies.report("discourse", "42").getOrThrow()

        // The id comes from the payload's own list: the app must never invent a flag type.
        assertEquals(listOf("alice" to 3), connector.profileReports)
    }

    @Test
    fun reportUserFailsLoudlyWhenTheServerOffersNoFlag() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile().copy(availableProfileFlagIds = emptyList())),
        )
        val dependencies = reportDependencies(connector)

        val result = dependencies.report("discourse", "42")

        assertTrue(result.isFailure)
        assertTrue(connector.profileReports.isEmpty(), "nothing is sent when the site forbids it")
    }

    @Test
    fun reportUserSurfacesTheServerRejection() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile().copy(availableProfileFlagIds = listOf(3))),
            reportProfile = Result.failure(IllegalStateException("举报次数过多")),
        )
        val dependencies = reportDependencies(connector)

        val result = dependencies.report("discourse", "42")

        assertEquals("举报次数过多", result.exceptionOrNull()?.message)
    }

}

internal fun domainProfile(): UserProfile = UserProfile(
    id = "42",
    username = "alice",
    name = "Alice",
    avatar = "https://cdn.example.com/alice.png",
    title = "Regular",
    bio = "<p>Hello <strong>world</strong></p>",
    trustLevel = 3,
    admin = false,
    moderator = true,
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 90L * 24 * 60 * 60 * 1000),
    lastSeenAt = Instant.fromEpochMilliseconds(2_000_000_000L - 3L * 60 * 60 * 1000),
    topicCount = 12,
    postCount = 345,
    likesGiven = 67,
    likesReceived = 890,
    isFollowed = false,
    canFollow = true,
    followerCount = 90,
    followingCount = 8,
)

internal fun domainTopic(id: String, title: String): Topic = Topic(
    id = id,
    channelId = "dev",
    channelName = "开发",
    title = title,
    content = "正文",
    summary = "摘要 $id",
    author = Author(id = "alice", name = "Alice"),
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 60_000),
    commentCount = 31,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://discourse.example.com/t/$id",
    tags = emptyList(),
)

internal fun domainAction(
    topicId: String,
    postNumber: Int,
    title: String,
    excerpt: String,
): UserActionItem = UserActionItem(
    kind = "900",
    topicId = topicId,
    postNumber = postNumber,
    postId = "900",
    title = title,
    excerpt = excerpt,
    username = "alice",
    name = "Alice",
    slug = "topic",
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 120_000),
    url = "https://discourse.example.com/t/$topicId/$postNumber",
)

internal class ProfileTestUserProfileConnector(
    override val sourceId: String = "discourse",
    var profile: Result<UserProfile> = Result.failure(UnsupportedOperationException("unused")),
    var summary: Result<UserSummary> = Result.success(UserSummary()),
    var topics: Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList())),
    var actions: Result<List<UserActionItem>> = Result.success(emptyList()),
    var badges: Result<List<UserBadge>> = Result.success(emptyList()),
    var badgeCatalog: Result<UserBadgePage> = Result.success(UserBadgePage()),
    var followers: Result<FollowListPage> = Result.success(FollowListPage()),
    var following: Result<FollowListPage> = Result.success(FollowListPage()),
    var pending: Result<List<DomainPendingPost>> = Result.success(emptyList()),
    var reportProfile: Result<Unit> = Result.success(Unit),
) : UserProfileConnector {
    /** Every flag the app asked the server to record, as `username to flagTypeId`. */
    val profileReports = mutableListOf<Pair<String, Int>>()
    val topicRequests = mutableListOf<Int>()
    val actionRequests = mutableListOf<Triple<String, String?, Int>>()
    var badgeRequests = 0
    var badgeCatalogRequests = 0
    val followerRequests = mutableListOf<Int>()
    val followingRequests = mutableListOf<Int>()

    override suspend fun getProfile(username: String): Result<UserProfile> = profile

    override suspend fun reportProfile(
        username: String,
        flagTypeId: Int,
        message: String?,
        confirmed: Boolean,
    ): Result<Unit> {
        profileReports += username to flagTypeId
        return reportProfile
    }

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> = profile

    override suspend fun getSummary(username: String): Result<UserSummary> = summary

    override suspend fun getActions(
        username: String,
        filter: String?,
        offset: Int,
    ): Result<List<UserActionItem>> {
        actionRequests += Triple(username, filter, offset)
        return actions
    }

    override suspend fun getCreatedTopics(
        username: String,
        page: Int,
    ): Result<PagedResult<Topic>> {
        topicRequests += page
        return topics
    }

    override suspend fun getUserBadges(username: String): Result<List<UserBadge>> {
        badgeRequests += 1
        return badges
    }

    override suspend fun getBadges(): Result<UserBadgePage> {
        badgeCatalogRequests += 1
        return badgeCatalog
    }

    override suspend fun getFollowers(username: String, page: Int): Result<FollowListPage> {
        followerRequests += page
        return followers
    }

    override suspend fun getFollowing(username: String, page: Int): Result<FollowListPage> {
        followingRequests += page
        return following
    }

    override suspend fun getPendingPosts(username: String): Result<List<DomainPendingPost>> = pending

    override suspend fun withdrawPendingPost(reviewableId: String): Result<Unit> =
        Result.success(Unit)
}

internal class ProfileTestUserRelationConnector(
    override val sourceId: String,
    var profile: Result<UserRelationProfile> = Result.success(
        UserRelationProfile(userId = "778899", name = "贴吧用户"),
    ),
    var followResult: Result<String> = Result.success("已关注"),
    var unfollowResult: Result<String> = Result.success("已取消关注"),
    var updateResult: Result<String> = Result.success("资料已更新"),
    var uploadResult: Result<String> = Result.success("https://cdn.example.com/avatar.png"),
) : UserRelationConnector {
    val follows = mutableListOf<String>()
    val unfollows = mutableListOf<String>()
    val updates = mutableListOf<ProfileEditRequest>()
    val uploads = mutableListOf<ProfileTestUpload>()

    override suspend fun getProfile(userId: String): Result<UserRelationProfile> = profile

    override suspend fun follow(userId: String): Result<String> {
        follows += userId
        return followResult
    }

    override suspend fun unfollow(userId: String): Result<String> {
        unfollows += userId
        return unfollowResult
    }

    override suspend fun updateProfile(request: ProfileEditRequest): Result<String> {
        updates += request
        return updateResult
    }

    override suspend fun uploadPortrait(
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        uploads += ProfileTestUpload(fileName, bytes, contentType)
        return uploadResult
    }
}

internal data class ProfileTestUpload(
    val fileName: String,
    val bytes: ByteArray,
    val contentType: String,
)

internal fun profileTestAccount(sourceId: String, uid: String): DomainAccount = DomainAccount(
    id = "account-$sourceId",
    sourceId = sourceId,
    alias = uid,
    value = "cookie",
    uid = uid,
    avatar = null,
    extraData = null,
    sort = 0,
    isCurrent = true,
    lastUsedAt = Instant.fromEpochMilliseconds(0),
    createdAt = Instant.fromEpochMilliseconds(0),
)

private class ProfileTestContentBlockRepository : ContentBlockRepository {
    val rules = mutableListOf<ContentBlock>()
    val blockedUsers = mutableListOf<String>()

    override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(rules.toList())

    override suspend fun getBlocks(): List<ContentBlock> = rules.toList()

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock {
        val block = ContentBlock(id = rules.size + 1L, type = ContentBlockType.KEYWORD, keywords = keywords)
        rules += block
        return block
    }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock {
        userId?.let { blockedUsers += it }
        val block = ContentBlock(
            id = rules.size + 1L,
            type = ContentBlockType.USER,
            userId = userId,
            userName = userName,
        )
        rules += block
        return block
    }

    override suspend fun removeBlock(id: Long) {
        rules.removeAll { it.id == id }
    }

    override suspend fun clearBlocks() {
        rules.clear()
    }
}

internal class ProfileTestAccountRepository(
    accounts: List<DomainAccount>,
) : AccountRepository {
    private val flow = MutableStateFlow(accounts)

    override fun getCurrentAccounts(): Flow<List<DomainAccount>> =
        flow.map { list -> list.filter { it.isCurrent } }

    override fun getAccounts(sourceId: String): Flow<List<DomainAccount>> =
        flow.map { list -> list.filter { it.sourceId == sourceId } }

    override fun getCurrentAccount(sourceId: String): Flow<DomainAccount?> =
        flow.map { list -> list.firstOrNull { it.sourceId == sourceId && it.isCurrent } }

    override suspend fun addAccount(account: DomainAccount) {
        flow.value = flow.value + account
    }

    override suspend fun updateAccount(account: DomainAccount) {
        flow.value = flow.value.map { if (it.id == account.id) account else it }
    }

    override suspend fun deleteAccount(id: String) {
        flow.value = flow.value.filterNot { it.id == id }
    }

    override suspend fun switchAccount(sourceId: String, id: String) {
        flow.value = flow.value.map { account ->
            if (account.sourceId == sourceId) account.copy(isCurrent = account.id == id) else account
        }
    }
}

internal class ProfileTestSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

internal fun profileTestSource(
    id: String,
    name: String,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = capabilities
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

/**
 * In-memory `SettingsRepository` for the local stat preference.
 *
 * It stores JSON-encoded values through the same `KType` key the production store uses, so a
 * round trip proves the serialized shape rather than just the in-memory object.
 */
internal class ProfileTestSettingsRepository : SettingsRepository {
    private val values = mutableMapOf<String, String>()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        if (value == null) values.remove(key) else values[key] = encode(value)
    }

    override suspend fun <T : Any> getValue(key: String, type: KType): T? =
        values[key]?.let { decode(it, type) }

    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> = flowOf(null)

    private fun encode(value: Any): String = when (value) {
        is StoredProfileStatsPrefs -> buildString {
            append('{')
            append("\"hero\":")
            append(value.hero?.joinToString(",", "[", "]") { "\"$it\"" } ?: "null")
            append(",\"summary\":")
            append(value.summary?.joinToString(",", "[", "]") { "\"$it\"" } ?: "null")
            append('}')
        }

        else -> value.toString()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> decode(raw: String, type: KType): T? {
        if (type.classifier != StoredProfileStatsPrefs::class) return null
        fun list(name: String): List<String>? {
            val marker = "\"$name\":"
            val start = raw.indexOf(marker).takeIf { it >= 0 } ?: return null
            val body = raw.substring(start + marker.length)
            if (body.startsWith("null")) return null
            val end = body.indexOf(']')
            if (end < 0) return null
            return body.substring(1, end)
                .split(',')
                .map { it.trim().trim('"') }
                .filter { it.isNotEmpty() }
        }
        return StoredProfileStatsPrefs(hero = list("hero"), summary = list("summary")) as T?
    }
}
