package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBookmark
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseDraft
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseDraftsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNotification
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNotificationsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePost
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostActionType
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopic
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicDetailResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicPoster
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadLookup
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserBookmarksResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserProfile
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserProfileResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserSummaryResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUser
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainWindow
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscourseMappingTest {
    @Test
    fun mapsTopicIdentityTagsCategoryAndAbsoluteMedia() {
        val topic = DiscourseTopic(
            id = 42,
            title = "Architecture",
            slug = "architecture",
            replyCount = 3,
            imageUrl = "/uploads/default/topic.png",
            excerpt = "Summary",
            createdAt = "2026-01-01T00:00:00Z",
            lastPostedAt = "2026-01-02T00:00:00Z",
            categoryId = 7,
            tags = listOf("kotlin"),
            posters = listOf(DiscourseTopicPoster(description = "Original Poster", userId = 9)),
        ).toPost(
            usersMap = mapOf(9L to DiscourseUser(9, "alice", "Alice", "/avatar/{size}/9.png")),
            sourceId = "tech_forum",
            sourceName = "Tech Forum",
            sourceBaseUrl = "https://forum.example/",
            categoryNames = mapOf("7" to "Engineering"),
        )

        assertEquals("Engineering", topic.channelName)
        assertEquals("tech_forum:kotlin", topic.tags.single().id)
        assertEquals("https://forum.example/uploads/default/topic.png", topic.images.single().originalUrl)
        assertEquals("https://forum.example/avatar/80/9.png", topic.author.avatar)
    }

    @Test
    fun extractsImagesAndModerationStateFromPost() {
        val comment = DiscoursePost(
            id = 11,
            name = "Moderator",
            username = "mod",
            avatarTemplate = "/avatar/{size}/mod.png",
            cooked = "<p>Hello</p><img src='/uploads/a.webp'>",
            createdAt = "2026-01-01T00:00:00Z",
            postNumber = 1,
            replyToPostNumber = 1,
            moderator = true,
            trustLevel = 4,
        ).toDomainComment(
            sourceId = "forum",
            sourceName = "Forum",
            threadId = "42",
            sourceBaseUrl = "https://forum.example/",
            replyTargetId = "10",
        )

        assertTrue(comment.isAdmin)
        assertTrue(comment.isPo)
        assertEquals(4, comment.authorLevel)
        assertEquals("Forum", comment.author.sourceName)
        assertEquals("10", comment.replyToId)
        assertEquals("https://forum.example/uploads/a.webp", comment.images.single().originalUrl)
    }

    @Test
    fun absolutizesInlineEmojiButLeavesOrdinaryImages() {
        // Discourse cooks an emoji with a relative src; the reading surface has no base URL
        // of its own, so the mapper must make the emoji loadable while leaving post images
        // to extractDiscourseImages.
        val comment = DiscoursePost(
            id = 12,
            username = "alice",
            avatarTemplate = "/avatar/{size}/a.png",
            cooked = "<p>hi <img src=\"/images/emoji/twitter/smile.png?v=12\" " +
                "class=\"emoji\" alt=\":smile:\"> <img src=\"/uploads/a.webp\"></p>",
            createdAt = "2026-01-01T00:00:00Z",
            postNumber = 2,
        ).toDomainComment(
            sourceId = "forum",
            sourceName = "Forum",
            threadId = "42",
            sourceBaseUrl = "https://forum.example",
        )

        assertTrue(
            "src=\"https://forum.example/images/emoji/twitter/smile.png?v=12\"" in comment.content,
            "emoji src must be absolute: ${comment.content}",
        )
        assertTrue(
            "src=\"/uploads/a.webp\"" in comment.content,
            "ordinary image markup must stay untouched",
        )
        assertEquals(
            "https://forum.example/uploads/a.webp",
            comment.images.single().originalUrl,
        )
    }

    @Test
    fun mapsTopicDetailWindowStreamPositionsAndSubscription() {
        val window = fixture(
            "topic-detail.json",
            DiscourseTopicDetailResponse.serializer(),
        ).toDomainWindow(
            sourceId = "forum",
            sourceName = "Forum",
            sourceBaseUrl = "https://forum.example",
            categoryNames = mapOf("7" to "Engineering"),
        )

        val topic = assertNotNull(window.topic)
        assertEquals("42", topic.id)
        assertEquals("Engineering", topic.channelName)
        assertEquals(listOf("101", "102", "103", "104"), window.stream)
        assertEquals(mapOf("101" to 1, "102" to 2), window.postPositions)
        assertEquals(4, window.highestPostNumber)
        assertEquals(TopicNotificationLevel.WATCHING, window.notificationLevel)
        assertTrue(window.bookmarked)
        assertEquals(2, window.posts.size)
        assertEquals("101", window.posts[1].replyToId)
        assertEquals("43", window.suggestedTopics.single().id)
        assertEquals(
            "https://forum.example/uploads/default/topic.png",
            topic.images.single().originalUrl,
        )
        assertEquals(setOf("kotlin", "architecture"), topic.tags.map { it.name }.toSet())
    }

    @Test
    fun mapsNotificationActorTypeAndOpaqueData() {
        val page = fixture(
            "notifications.json",
            DiscourseNotificationsResponse.serializer(),
        )
        val first = page.notifications.first().toDomain("https://forum.example")

        assertEquals("9001", first.id)
        assertEquals(2, first.typeId)
        assertTrue(!first.read)
        assertTrue(first.highPriority)
        assertEquals("42", first.topicId)
        assertEquals(2, first.postNumber)
        assertEquals("Offline-first topic", first.title)
        assertEquals("bob", first.actorUsername)
        assertEquals("https://forum.example/avatar/80/10.png", first.actorAvatar)
        assertEquals("1", first.data["count"])
        assertEquals(12, page.totalRowsNotifications)
        assertEquals(8999L, page.seenNotificationId)
    }

    @Test
    fun chatNotificationIdsComeOnlyFromThePayload() {
        val notification = DiscourseNotification(
            id = 7,
            notificationType = 30,
            read = false,
            createdAt = "2026-01-02T00:00:00Z",
            data = buildJsonObject {
                put("chat_channel_id", JsonPrimitive(15))
                put("chat_message_id", JsonPrimitive(99))
                put("display_username", JsonPrimitive("alice"))
            },
        ).toDomain("https://forum.example")

        assertEquals(30, notification.typeId)
        assertEquals("15", notification.chatChannelId)
        assertEquals("99", notification.chatMessageId)
        assertNull(notification.chatThreadId)

        val plain = DiscourseNotification(
            id = 8,
            notificationType = 2,
            read = false,
            createdAt = "2026-01-02T00:00:00Z",
            data = buildJsonObject { put("topic_title", JsonPrimitive("普通回复")) },
        ).toDomain("https://forum.example")

        // No chat keys in the payload means no invented deep-link ids.
        assertNull(plain.chatChannelId)
        assertNull(plain.chatMessageId)
        assertNull(plain.chatThreadId)
    }

    @Test
    fun mapsBookmarkEntryFromTopicSnippet() {
        val response = fixture(
            "user-bookmarks.json",
            DiscourseUserBookmarksResponse.serializer(),
        )
        val bookmark = response.userBookmarkList.bookmarks.single().toDomain()

        assertEquals("500", bookmark.id)
        assertEquals(BookmarkableType.POST, bookmark.type)
        assertEquals("102", bookmark.bookmarkableId)
        assertEquals("42", bookmark.topicId)
        assertEquals(2, bookmark.postNumber)
        assertEquals("Follow up", bookmark.name)
        assertEquals("Offline-first topic", bookmark.title)
        assertNotNull(bookmark.reminderAt)
        assertEquals(1, bookmark.autoDeletePreference)
    }

    @Test
    fun mapsUserProfileAndSummary() {
        val profile = fixture(
            "user-profile.json",
            DiscourseUserProfileResponse.serializer(),
        ).user.toDomain("https://forum.example")

        assertEquals("alice", profile.username)
        assertEquals("https://forum.example/avatar/120/9.png", profile.avatar)
        assertEquals("Regular", profile.title)
        assertEquals("<p>Builder</p>", profile.bio)
        assertEquals(3, profile.trustLevel)
        assertTrue(profile.moderator)
        assertTrue(profile.isFollowed == true)
        assertEquals(21, profile.followerCount)
        assertEquals(3, profile.topicPostCounts["42"])

        val summary = fixture(
            "user-summary.json",
            DiscourseUserSummaryResponse.serializer(),
        ).toDomain(
            username = "alice",
            sourceId = "forum",
            sourceName = "Forum",
            sourceBaseUrl = "https://forum.example",
        )

        assertEquals(900, summary.postsReadCount)
        assertEquals(36000L, summary.timeReadSeconds)
        assertEquals("42", summary.topTopics.single().id)
        assertEquals("Latest reply", summary.topReplies.single().content)
        assertEquals(2L, summary.topReplies.single().floor)
    }

    @Test
    fun mapsDraftDataInStringAndObjectForm() {
        val response = fixture("drafts.json", DiscourseDraftsResponse.serializer())
        val fromList = response.drafts.single().toDomain()

        assertEquals("topic_12", fromList.key)
        assertEquals(3, fromList.sequence)
        assertEquals("{\"reply\":\"hello\"}", fromList.data)
        assertEquals("42", fromList.topicId)

        val objectDraft = DiscourseDraft(
            draftKey = "topic_13",
            data = buildJsonObject { put("reply", JsonPrimitive("object")) },
            draftSequence = 4,
        ).toDomain()

        assertEquals("topic_13", objectDraft.key)
        assertEquals("""{"reply":"object"}""", objectDraft.data)
        assertEquals(4, objectDraft.sequence)
        assertNull(objectDraft.title)
    }

    @Test
    fun mapsFlagReasonsAndUploadLookups() {
        val reason = DiscoursePostActionType(
            id = 3,
            name = "off_topic",
            description = "Off topic",
            isFlag = true,
            longForm = "off_topic",
        ).toDomain()

        assertEquals(3, reason.id)
        assertEquals("off_topic", reason.name)
        assertTrue(reason.isFlag)

        val upload = DiscourseUploadLookup(
            id = 77,
            url = "/uploads/a.png",
            shortUrl = "upload://a",
            originalFilename = "a.png",
            filesize = 12,
            width = 10,
            height = 5,
        ).toDomain()

        assertEquals("77", upload.id)
        assertEquals("upload://a", upload.shortUrl)
        assertEquals(10, upload.width)
    }

    private fun <T> fixture(name: String, strategy: DeserializationStrategy<T>): T {
        val resource = checkNotNull(javaClass.classLoader.getResource("connector-fixtures/discourse/$name")) {
            "Missing fixture $name"
        }
        val content = resource.readText()
        return json.decodeFromString(strategy, content)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
