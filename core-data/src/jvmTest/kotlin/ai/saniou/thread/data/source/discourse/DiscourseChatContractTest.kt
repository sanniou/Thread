package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.contract.multipartField
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatReactionAction
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.ktor.http.HttpMethod

class DiscourseChatContractTest {

    @Test
    fun channelsAndBrowseCoverTrackingMembershipAndQueryContract() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/me/channels",
                200,
                "discourse/chat-channels.json",
            ),
            FixtureExchange(HttpMethod.Get, "/chat/api/channels", 200, "discourse/chat-browse.json"),
        ).use { contract ->
            val connector = contract.chatConnector()

            val channels = connector.getChannels().getOrThrow()
            val browsed = connector.browseChannels(filter = "eng", offset = 25, limit = 10)
                .getOrThrow()

            assertEquals(2, channels.size)
            channels[0].let { channel ->
                assertEquals("9", channel.id)
                assertEquals("Engineering", channel.title)
                assertEquals("engineering", channel.slug)
                assertEquals("Team chat", channel.description)
                assertEquals(3, channel.unreadCount)
                assertEquals(1, channel.mentionCount)
                assertEquals(false, channel.muted)
                assertEquals(true, channel.starred)
                assertEquals(false, channel.isDirect)
                assertEquals(12, channel.membersCount)
                assertNotNull(channel.lastMessageAt)
            }
            channels[1].let { channel ->
                assertEquals("10", channel.id)
                assertEquals("@alice", channel.title)
                assertEquals(true, channel.isDirect)
                assertEquals(true, channel.muted)
                assertEquals(0, channel.unreadCount)
            }
            assertEquals("11", browsed.single().id)
            assertEquals(42, browsed.single().membersCount)

            val requests = contract.harness.requests
            assertEquals(
                mapOf("filter" to listOf("eng"), "offset" to listOf("25"), "limit" to listOf("10"), "status" to listOf("open")),
                requests[1].queryParameters(),
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun messageWindowsMapMessagesAndSendDirectionQuery() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/channels/9/messages",
                200,
                "discourse/chat-messages.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/channels/9/messages",
                200,
                "discourse/chat-messages.json",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            val page = connector.getMessages(
                channelId = "9",
                direction = ChatMessageDirection.Past,
                targetMessageId = "101",
                fetchFromLastRead = true,
            ).getOrThrow()
            val future = connector.getMessages(
                channelId = "9",
                direction = ChatMessageDirection.Future,
            ).getOrThrow()

            assertEquals(2, page.messages.size)
            page.messages[0].let { message ->
                assertEquals("101", message.id)
                assertEquals("9", message.channelId)
                assertEquals("2", message.userId)
                assertEquals("bob", message.username)
                assertEquals("Bob", message.name)
                assertEquals("https://fixture.thread.test/user_avatar/forum/bob/80/2.png", message.avatar)
                assertEquals("Hello **world**", message.message)
                assertTrue(message.createdAt.toEpochMilliseconds() > 0)
                assertTrue(message.edited)
                assertNull(message.deletedAt)
                assertEquals("55", message.threadId)
                assertEquals(listOf("77"), message.uploadIds)
                assertEquals("heart", message.reactions.single().emoji)
                assertEquals(2, message.reactions.single().count)
                assertTrue(message.reactions.single().reacted)
                assertEquals("100", message.inReplyToId)
                assertTrue(message.pinned)
            }
            page.messages[1].let { message ->
                assertEquals("102", message.id)
                assertEquals("9", message.channelId)
                assertEquals("3", message.userId)
                assertNotNull(message.deletedAt)
            }
            assertTrue(page.canLoadMore)
            assertTrue(page.canLoadMorePast)
            assertEquals(false, page.canLoadMoreFuture)
            assertEquals("100", page.lastReadMessageId)
            assertEquals(2, future.messages.size)

            val requests = contract.harness.requests
            assertEquals(
                mapOf(
                    "page_size" to listOf("50"),
                    "direction" to listOf("past"),
                    "target_message_id" to listOf("101"),
                    "fetch_from_last_read" to listOf("true"),
                ),
                requests[0].queryParameters(),
            )
            assertEquals(
                mapOf("page_size" to listOf("50"), "direction" to listOf("future")),
                requests[1].queryParameters(),
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun sendEditDeleteRestoreAndReactUseTheDocumentedVerbsAndBodies() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/chat/9", 200, "discourse/chat-send.json"),
            FixtureExchange(
                HttpMethod.Put,
                "/chat/api/channels/9/messages/101",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(HttpMethod.Delete, "/chat/api/channels/9/messages/101", 200),
            FixtureExchange(
                HttpMethod.Put,
                "/chat/api/channels/9/messages/101/restore",
                200,
            ),
            FixtureExchange(HttpMethod.Put, "/chat/9/react/101", 200, "discourse/success.json"),
        ).use { contract ->
            val connector = contract.chatConnector()

            val sentId = connector.sendMessage(
                channelId = "9",
                message = "Hello there",
                threadId = "55",
                uploadIds = listOf("77", "not-a-number"),
            ).getOrThrow()
            connector.editMessage(
                channelId = "9",
                messageId = "101",
                message = "Edited",
                uploadIds = listOf("78"),
            ).getOrThrow()
            connector.deleteMessage("9", "101").getOrThrow()
            connector.restoreMessage("9", "101").getOrThrow()
            connector.react("9", "101", "heart", ChatReactionAction.Remove).getOrThrow()

            assertEquals("123", sentId)

            val requests = contract.harness.requests
            val sendBody = Json.parseToJsonElement(requests[0].bodyText).jsonObject
            assertEquals("Hello there", sendBody["message"]?.jsonPrimitive?.content)
            assertEquals("55", sendBody["thread_id"]?.jsonPrimitive?.content)
            assertEquals(
                listOf("77"),
                (sendBody["upload_ids"] as kotlinx.serialization.json.JsonArray)
                    .map { it.jsonPrimitive.content },
            )

            val editBody = Json.parseToJsonElement(requests[1].bodyText).jsonObject
            assertEquals("Edited", editBody["message"]?.jsonPrimitive?.content)
            assertEquals(
                listOf("78"),
                (editBody["upload_ids"] as kotlinx.serialization.json.JsonArray)
                    .map { it.jsonPrimitive.content },
            )

            val reactBody = Json.parseToJsonElement(requests[4].bodyText).jsonObject
            assertEquals("heart", reactBody["emoji"]?.jsonPrimitive?.content)
            assertEquals("remove", reactBody["react_action"]?.jsonPrimitive?.content)
            assertExhausted(contract)
        }
    }

    @Test
    fun threadsPinsAndPinActionsMapAndUseExpectedPaths() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/channels/9/threads",
                200,
                "discourse/chat-threads.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/channels/9/pins",
                200,
                "discourse/chat-pins.json",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/channels/9/messages/101/pin",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Delete,
                "/chat/api/channels/9/messages/101/pin",
                200,
            ),
            FixtureExchange(HttpMethod.Put, "/chat/api/channels/9/pins/read", 200),
        ).use { contract ->
            val connector = contract.chatConnector()

            val threads = connector.getThreads("9").getOrThrow()
            val pins = connector.getPins("9").getOrThrow()
            connector.pin("9", "101").getOrThrow()
            connector.unpin("9", "101").getOrThrow()
            connector.markPinsRead("9").getOrThrow()

            threads.single().let { thread ->
                assertEquals("55", thread.id)
                assertEquals("9", thread.channelId)
                assertEquals("Deploy plan", thread.title)
                assertEquals(4, thread.replyCount)
                assertNotNull(thread.lastReplyAt)
                assertEquals("101", thread.originalMessageId)
                assertEquals(listOf("bob", "alice"), thread.participantUsernames)
            }
            pins.single().let { pin ->
                assertEquals("101", pin.message.id)
                assertNotNull(pin.pinnedAt)
                assertEquals("bob", pin.pinnedByUsername)
                assertEquals("Hello world", pin.excerpt)
            }
            assertExhausted(contract)
        }
    }

    @Test
    fun notificationsMembersJoinLeaveSearchAndFlagMatchTheApiContract() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Put,
                "/chat/api/channels/9/notifications-settings/me",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Put,
                "/chat/api/channels/9/notifications-settings/me",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/channels/9/memberships",
                200,
                "discourse/chat-memberships.json",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/channels/9/memberships/me",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Delete,
                "/chat/api/channels/9/memberships/me/follows",
                200,
            ),
            FixtureExchange(HttpMethod.Get, "/chat/api/search", 200, "discourse/chat-search.json"),
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/channels/9/messages/101/flags",
                200,
                "discourse/success.json",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            connector.setNotificationLevel("9", ChatNotificationLevel.Mention).getOrThrow()
            connector.setNotificationLevel("9", ChatNotificationLevel.Muted).getOrThrow()
            val members = connector.getMembers("9", offset = 0, limit = 50, username = "bo")
                .getOrThrow()
            connector.join("9").getOrThrow()
            connector.leave("9").getOrThrow()
            val search = connector.search("deploy", channelId = "9", offset = 0, limit = 20)
                .getOrThrow()
            connector.flag("9", "101", flagTypeId = 4, message = "spam").getOrThrow()

            assertEquals(2, members.size)
            assertEquals("bob", members[0].username)
            assertEquals("https://fixture.thread.test/user_avatar/forum/bob/80/2.png", members[0].avatar)
            assertTrue(members[0].following)
            assertEquals("alice", members[1].username)
            assertTrue(members[1].muted)
            assertEquals("130", search.messages.single().id)
            assertEquals("Deploy is green", search.messages.single().message)
            assertTrue(search.hasMore)

            val requests = contract.harness.requests
            val mentionBody = Json.parseToJsonElement(requests[0].bodyText).jsonObject
            val mentionSettings = mentionBody["notifications_settings"]?.jsonObject
            assertEquals("false", mentionSettings?.get("muted")?.jsonPrimitive?.content)
            assertEquals(
                "mention",
                mentionSettings?.get("notification_level")?.jsonPrimitive?.content,
            )
            val mutedBody = Json.parseToJsonElement(requests[1].bodyText).jsonObject
            val mutedSettings = mutedBody["notifications_settings"]?.jsonObject
            assertEquals("true", mutedSettings?.get("muted")?.jsonPrimitive?.content)
            assertEquals("never", mutedSettings?.get("notification_level")?.jsonPrimitive?.content)
            assertEquals(
                mapOf("offset" to listOf("0"), "limit" to listOf("50"), "username" to listOf("bo")),
                requests[2].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "query" to listOf("deploy"),
                    "channel_id" to listOf("9"),
                    "offset" to listOf("0"),
                    "limit" to listOf("20"),
                ),
                requests[5].queryParameters(),
            )
            val flagBody = Json.parseToJsonElement(requests[6].bodyText).jsonObject
            assertEquals("4", flagBody["flag_type_id"]?.jsonPrimitive?.content)
            assertEquals("spam", flagBody["message"]?.jsonPrimitive?.content)
            assertExhausted(contract)
        }
    }

    @Test
    fun draftsReadFromSessionAndSaveWithThreadVariant() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                "discourse/session-current.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                "discourse/session-current.json",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/channels/9/drafts",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/channels/9/threads/55/drafts",
                200,
                "discourse/success.json",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            val channelDraft = connector.getDraft("9").getOrThrow()
            val threadDraft = connector.getDraft("9", threadId = "55").getOrThrow()
            connector.saveDraft(
                ChatDraft(
                    channelId = "9",
                    message = "new draft",
                    uploadIds = listOf("77"),
                    replyToMessageId = "101",
                ),
            ).getOrThrow()
            connector.saveDraft(
                ChatDraft(channelId = "9", threadId = "55", message = "thread draft", editing = true),
            ).getOrThrow()

            assertEquals("draft text", channelDraft?.message)
            assertEquals(listOf("77"), channelDraft?.uploadIds)
            assertEquals("101", channelDraft?.replyToMessageId)
            assertEquals(false, channelDraft?.editing)
            assertEquals("thread draft", threadDraft?.message)
            assertEquals("55", threadDraft?.threadId)
            assertEquals(true, threadDraft?.editing)

            val requests = contract.harness.requests
            val channelBody = Json.parseToJsonElement(requests[2].bodyText).jsonObject
            val channelData = Json.parseToJsonElement(
                channelBody["data"]?.jsonPrimitive?.content.orEmpty(),
            ).jsonObject
            assertEquals("new draft", channelData["message"]?.jsonPrimitive?.content)
            assertEquals(
                listOf("77"),
                (channelData["uploads"] as kotlinx.serialization.json.JsonArray)
                    .map { it.jsonPrimitive.content },
            )
            assertEquals("101", channelData["replyToMsg"]?.jsonPrimitive?.content)
            assertEquals("false", channelData["editing"]?.jsonPrimitive?.content)

            val threadBody = Json.parseToJsonElement(requests[3].bodyText).jsonObject
            val threadData = Json.parseToJsonElement(
                threadBody["data"]?.jsonPrimitive?.content.orEmpty(),
            ).jsonObject
            assertEquals("thread draft", threadData["message"]?.jsonPrimitive?.content)
            assertEquals("true", threadData["editing"]?.jsonPrimitive?.content)
            assertExhausted(contract)
        }
    }

    @Test
    fun uploadAttachmentPostsChatUploadTypeAndReturnsTheServerId() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/uploads.json",
                200,
                body = """
                    {
                      "id": 77,
                      "url": "/uploads/chat-diagram.png",
                      "short_url": "upload://chat-diagram",
                      "original_filename": "chat-diagram.png",
                      "content_type": "image/png",
                      "filesize": 128
                    }
                """.trimIndent(),
            ),
        ).use { contract ->
            val connector = contract.chatConnector()
            val events = mutableListOf<UploadProgress>()

            val upload = connector.uploadAttachment(
                channelId = "9",
                attachment = PostAttachment(
                    fileName = "chat-diagram.png",
                    bytes = ByteArray(128) { 7 },
                    contentType = "image/png",
                ),
                onProgress = events::add,
            ).getOrThrow()

            assertEquals("77", upload.id)
            assertEquals("/uploads/chat-diagram.png", upload.url)
            assertEquals("upload://chat-diagram", upload.shortUrl)
            assertEquals("chat-diagram.png", upload.fileName)
            assertEquals("image/png", upload.contentType)
            assertEquals(128L, upload.sizeBytes)
            assertTrue(connector.supportsAttachments)

            val request = contract.harness.requests.single()
            assertEquals("chat", request.multipartField("upload_type"))
            assertEquals("true", request.multipartField("synchronous"))
            assertExhausted(contract)
        }
    }

    @Test
    fun typingUsesTheChatReplyPresenceChannel() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/presence/update", 200, body = "{}"),
            FixtureExchange(HttpMethod.Post, "/presence/update", 200, body = "{}"),
            FixtureExchange(HttpMethod.Post, "/presence/update", 200, body = "{}"),
            FixtureExchange(
                HttpMethod.Get,
                "/presence/get",
                200,
                body = """
                    {
                      "/chat-reply/9": {
                        "count": 1,
                        "last_message_id": 12,
                        "users": [
                          {
                            "id": 2,
                            "username": "bob",
                            "name": "Bob",
                            "avatar_template": "/user_avatar/forum/bob/{size}/2.png"
                          }
                        ]
                      }
                    }
                """.trimIndent(),
            ),
        ).use { contract ->
            val connector = contract.chatConnector()
            assertTrue(connector.supportsTypingPresence)

            connector.sendTyping("9", threadId = null, typing = true).getOrThrow()
            connector.sendTyping("9", threadId = "55", typing = true).getOrThrow()
            connector.sendTyping("9", threadId = null, typing = false).getOrThrow()

            val start = contract.harness.requests[0].formFields()
            assertTrue(start["client_id"].orEmpty().isNotBlank())
            assertEquals("/chat-reply/9", start["present_channels[]"])
            assertEquals("/chat-reply/9/thread/55", contract.harness.requests[1].formFields()["present_channels[]"])
            assertEquals("/chat-reply/9", contract.harness.requests[2].formFields()["leave_channels[]"])

            val users = connector.typingUsers("9", threadId = null).getOrThrow()
            assertEquals(listOf("bob"), users)
            assertEquals(
                listOf("/chat-reply/9"),
                contract.harness.requests[3].queryParameters()["channels[]"],
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun threadWindowReadAndMembershipMutationsUseTheReferenceRoutes() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/chat/api/channels/9/threads/55/messages",
                200,
                "discourse/chat-messages.json",
            ),
            FixtureExchange(
                HttpMethod.Put,
                "/chat/api/channels/9/threads/55/read",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/channels/9/memberships",
                200,
                "discourse/success.json",
            ),
            FixtureExchange(
                HttpMethod.Delete,
                "/chat/api/channels/9/memberships/2",
                200,
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/post_action_types.json",
                200,
                "discourse/post-action-types.json",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            val thread = connector.getThreadMessages(
                channelId = "9",
                threadId = "55",
                direction = ChatMessageDirection.Past,
                targetMessageId = "101",
                fetchFromLastRead = true,
            ).getOrThrow()
            connector.markThreadRead("9", "55").getOrThrow()
            connector.addMembers("9", listOf("alice", " bob ")).getOrThrow()
            connector.removeMember("9", "2").getOrThrow()
            val reasons = connector.flagReasons().getOrThrow()

            assertEquals("101", thread.messages.first().id)
            assertEquals("501", thread.messages.first().bookmarkId)
            assertTrue(thread.messages.first().bookmarked)
            assertEquals(listOf("off_topic", "inappropriate"), thread.messages.first().availableFlagKeys)
            assertEquals(2, reasons.size)
            assertEquals("off_topic", reasons[0].nameKey)
            assertTrue(reasons[1].requireMessage)

            val requests = contract.harness.requests
            assertEquals(
                mapOf(
                    "direction" to listOf("past"),
                    "target_message_id" to listOf("101"),
                    "fetch_from_last_read" to listOf("true"),
                ),
                requests[0].queryParameters(),
            )
            assertEquals("PUT", requests[1].method)
            assertEquals("/chat/api/channels/9/threads/55/read", requests[1].path)
            assertEquals("POST", requests[2].method)
            val addBody = requests[2].bodyText
            assertTrue(addBody.contains("usernames=alice"))
            assertTrue(addBody.contains("usernames=bob"))
            assertTrue(!addBody.contains("%20bob"))
            assertEquals("/chat/api/channels/9/memberships/2", requests[3].path)
            assertEquals("DELETE", requests[3].method)
            assertExhausted(contract)
        }
    }

    @Test
    fun renamingAGroupDmPutsTheTrimmedNameOnTheChannelRoute() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Put,
                "/chat/api/channels/10",
                200,
                body = """{"channel":{"id":10,"title":"周末计划"}}""",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            connector.renameChannel("10", "  周末计划  ").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/chat/api/channels/10", request.path)
            val body = Json.parseToJsonElement(request.bodyText).jsonObject
            assertEquals("周末计划", body["name"]?.jsonPrimitive?.content)
            assertNull(body["description"])
            assertNull(body["threading_enabled"])
            assertExhausted(contract)
        }
    }

    @Test
    fun creatingAGroupDmPostsTheRecipientArrayAndName() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/direct-message-channels",
                200,
                body = """{"channel":{"id":901,"title":"周末计划"}}""",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            val channelId = connector
                .createDirectMessageChannel(listOf("  akari ", "@bob", "AKARI"), "  周末计划  ")
                .getOrThrow()

            assertEquals("901", channelId)
            val request = contract.harness.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/chat/api/direct-message-channels", request.path)
            val body = Json.parseToJsonElement(request.bodyText).jsonObject
            val recipients = body["target_usernames"]!!.jsonArray.map { element -> element.jsonPrimitive.content }
            // Trimmed, `@` stripped, case-insensitive duplicates dropped before the request.
            assertEquals(listOf("akari", "bob"), recipients)
            assertEquals("周末计划", body["name"]?.jsonPrimitive?.content)
            assertNull(body["upsert"])
            assertExhausted(contract)
        }
    }

    @Test
    fun aOneToOneConversationOmitsTheNameAndRejectsAnEmptyList() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/chat/api/direct-message-channels",
                200,
                body = """{"channel":{"id":902,"title":"akari"}}""",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            connector.createDirectMessageChannel(listOf("akari"), "   ").getOrThrow()

            val body = Json.parseToJsonElement(contract.harness.requests.single().bodyText).jsonObject
            assertNull(body["name"])
            assertEquals(
                listOf("akari"),
                body["target_usernames"]!!.jsonArray.map { element -> element.jsonPrimitive.content },
            )
            assertExhausted(contract)
        }

        contract().use { contract ->
            val failure = contract.chatConnector()
                .createDirectMessageChannel(listOf(" ", "@"), null)
                .exceptionOrNull()

            assertTrue(failure is IllegalArgumentException)
            assertTrue(contract.harness.requests.isEmpty())
        }
    }

    @Test
    fun aBlankChannelNameNeverReachesTheServer() = runBlocking {
        contract().use { contract ->
            val connector = contract.chatConnector()

            val failure = connector.renameChannel("10", "   ").exceptionOrNull()

            assertTrue(failure is IllegalArgumentException)
            assertTrue(contract.harness.requests.isEmpty())
        }
    }

    @Test
    fun bookmarkUsesTheFormContractAndDeleteUsesTheServerId() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/bookmarks.json",
                200,
                body = """{"id":501,"bookmarkable_type":"Chat::Message","bookmarkable_id":101}""",
            ),
            FixtureExchange(HttpMethod.Delete, "/bookmarks/501.json", 200),
        ).use { contract ->
            val connector = contract.chatConnector()

            val id = connector.bookmarkMessage("9", "101").getOrThrow()
            assertEquals("501", id)
            connector.unbookmarkMessage("9", "101", bookmarkId = id).getOrThrow()

            val requests = contract.harness.requests
            val create = requests[0]
            assertEquals("POST", create.method)
            assertEquals("/bookmarks.json", create.path)
            val fields = create.formFields()
            assertEquals("101", fields["bookmarkable_id"])
            assertEquals("Chat::Message", fields["bookmarkable_type"])
            assertEquals("DELETE", requests[1].method)
            assertEquals("/bookmarks/501.json", requests[1].path)
            assertExhausted(contract)
        }
    }

    @Test
    fun unbookmarkWithoutAnIdResolvesItFromTheUsersBookmarkList() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                "discourse/session-current.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/bookmarks.json",
                200,
                body = """{
                  "user_bookmark_list": {
                    "bookmarks": [
                      {"id":777,"bookmarkable_type":"Chat::Message","bookmarkable_id":101}
                    ]
                  }
                }""",
            ),
            FixtureExchange(HttpMethod.Delete, "/bookmarks/777.json", 200),
        ).use { contract ->
            val connector = contract.chatConnector()

            connector.unbookmarkMessage("9", "101", bookmarkId = null).getOrThrow()

            val requests = contract.harness.requests
            assertEquals("/session/current.json", requests[0].path)
            assertEquals(
                mapOf("limit" to listOf("20")),
                requests[1].queryParameters(),
            )
            assertEquals("/bookmarks/777.json", requests[2].path)
            assertEquals("DELETE", requests[2].method)
            assertExhausted(contract)
        }
    }

    @Test
    fun anUnknownBookmarkNeverDeletesAGuessedId() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                "discourse/session-current.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/bookmarks.json",
                200,
                body = """{"user_bookmark_list":{"bookmarks":[]}}""",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()

            val result = connector.unbookmarkMessage("9", "101", bookmarkId = null)

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("没有找到"))
            // Only the two reads happened; no DELETE was sent for a fabricated id.
            assertEquals(2, contract.harness.requests.size)
            assertExhausted(contract)
        }
    }

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private fun assertExhausted(contract: KtorfitContract) = contract.harness.assertExhausted()

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.chatConnector(): DiscourseChatConnector =
        DiscourseChatConnector(
            DiscourseConnectorContext(
                api = api,
                sourceId = SOURCE_ID,
                sourceName = SOURCE_NAME,
                baseUrl = "https://fixture.thread.test",
            ),
        )

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
