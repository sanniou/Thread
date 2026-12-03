package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatChannelsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatMessagesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatSendMessageResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseLatestPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mapping coverage independent of HTTP: string/number ids, nullable nested objects and
 * representative channel/message/PM payloads.
 */
class DiscourseChatMappingTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun channelPayloadToleratesNumericAndStringIdsAndTrackingKeys() {
        val response = json.decodeFromString<DiscourseChatChannelsResponse>(
            """
            {
              "public_channels": [
                {
                  "id": "9",
                  "title": "Engineering",
                  "chatable_type": "Category",
                  "memberships_count": 12,
                  "current_user_membership": {"muted": true, "starred": true},
                  "last_message": {
                    "id": 104,
                    "chat_channel_id": 9,
                    "created_at": "2026-07-16T09:00:00.000Z"
                  }
                }
              ],
              "direct_message_channels": [
                {
                  "id": 10,
                  "chatable_type": "DirectMessage",
                  "chatable": {"users": [{"id": 3, "username": "alice"}]}
                }
              ],
              "tracking": {
                "channel_tracking": {
                  "9": {"unread_count": 3, "mention_count": 1},
                  "10": {"unread_count": 1, "mention_count": 0}
                }
              }
            }
            """.trimIndent(),
        )

        val tracking = response.tracking.channelTracking
        val channel = response.publicChannels.single().toDomain(tracking)
        val direct = response.directMessageChannels.single().toDomain(tracking)

        assertEquals("9", channel.id)
        assertEquals(true, channel.muted)
        assertEquals(true, channel.starred)
        assertEquals(3, channel.unreadCount)
        assertEquals(1, channel.mentionCount)
        assertEquals(12, channel.membersCount)
        assertNotNull(channel.lastMessageAt)
        assertEquals("10", direct.id)
        assertEquals("@alice", direct.title)
        assertEquals(true, direct.isDirect)
        assertEquals(1, direct.unreadCount)
    }

    @Test
    fun messagePayloadToleratesMissingUserDeletedAtAndFallbackChannelId() {
        val response = json.decodeFromString<DiscourseChatMessagesResponse>(
            """
            {
              "messages": [
                {
                  "id": 101,
                  "chat_channel_id": 9,
                  "message": "Hello",
                  "created_at": "2026-07-16T09:00:00.000Z",
                  "user": {"id": 2, "username": "bob", "avatar_template": "/avatar/{size}/2.png"}
                },
                {
                  "id": "102",
                  "message": "Gone",
                  "deleted_at": "2026-07-16T09:02:00.000Z",
                  "user": null
                }
              ],
              "meta": {"can_load_more_past": true}
            }
            """.trimIndent(),
        )

        val first = response.messages[0].toDomain("https://forum.example", "9")
        val second = response.messages[1].toDomain("https://forum.example", "9")

        assertEquals("101", first.id)
        assertEquals("bob", first.username)
        assertEquals("https://forum.example/avatar/80/2.png", first.avatar)
        assertNull(first.deletedAt)
        assertEquals("102", second.id)
        assertEquals("9", second.channelId)
        assertEquals("", second.userId)
        assertEquals("", second.username)
        assertNotNull(second.deletedAt)
        assertTrue(response.meta.canLoadMorePast)
    }

    @Test
    fun sendResponseAcceptsStringOrNumericMessageId() {
        val stringId = json.decodeFromString<DiscourseChatSendMessageResponse>(
            """{"success":true,"message_id":"123"}""",
        )
        val numericId = json.decodeFromString<DiscourseChatSendMessageResponse>(
            """{"success":true,"message_id":124}""",
        )

        assertEquals("123", stringId.messageId)
        assertEquals("124", numericId.messageId)
    }

    @Test
    fun privateMessageListReusesTheTopicMapper() {
        val response = json.decodeFromString<DiscourseLatestPostsResponse>(
            """
            {
              "users": [
                {"id": 2, "username": "bob", "name": "Bob", "avatar_template": "/avatar/{size}/2.png"}
              ],
              "topic_list": {
                "more_topics_url": "/topics/private-messages/alice?page=1",
                "topics": [
                  {
                    "id": 300,
                    "title": "Re: Deploy plan",
                    "slug": "re-deploy-plan",
                    "reply_count": 1,
                    "created_at": "2026-07-16T09:00:00.000Z",
                    "last_posted_at": "2026-07-16T09:30:00.000Z",
                    "archetype": "private_message",
                    "posters": [{"description": "Original Poster", "user_id": 2}]
                  }
                ]
              }
            }
            """.trimIndent(),
        )

        val topic = response.topicList.topics.single().toDomainTopic(
            usersMap = response.users.associateBy { it.id },
            sourceId = "forum",
            sourceName = "Forum",
            sourceBaseUrl = "https://forum.example",
        )

        assertEquals("300", topic.id)
        assertEquals("Re: Deploy plan", topic.title)
        assertEquals("bob", topic.author.id)
        assertEquals("Bob", topic.author.name)
        assertEquals("Forum", topic.channelName)
        assertEquals("https://forum.example/t/re-deploy-plan/300", topic.sourceUrl)
    }
}
