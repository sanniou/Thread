package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ai.saniou.thread.network.SaniouResult
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MockEngine contract coverage for the Discourse read/write surface added for the new UI.
 * Every assertion pins the path, the repeated-query encoding, the form/JSON body or the
 * authentication header the connector is expected to send.
 */
class DiscourseCapabilityContractTest {

    @Test
    fun tagNotificationRoutesAndStaffComeFromTheRealDiscourseContract() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/tag/kotlin/notifications.json",
                200,
                body = """{"tag_notification":{"id":3,"name":"kotlin","notification_level":2}}""",
            ),
            FixtureExchange(HttpMethod.Put, "/tag/kotlin/notifications.json", 200, body = "{}"),
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                body = """{"current_user":{"id":42,"username":"alice","admin":false,"moderator":true}}""",
            ),
        ).use { contract ->
            val connector = contract.tagConnector()

            assertEquals(
                TopicNotificationLevel.TRACKING,
                connector.notificationLevel("kotlin").getOrThrow(),
            )
            connector.setNotificationLevel("kotlin", TopicNotificationLevel.WATCHING).getOrThrow()
            val put = contract.harness.requests.first { it.method == "PUT" }
            assertEquals("3", put.formFields()["tag_notification[notification_level]"])
            assertTrue(connector.isCurrentUserStaff().getOrThrow())
        }
    }

    @Test
    fun feedFiltersUseDiscoursePathsAndQueryContract() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/new.json", 200, "discourse/latest-success.json"),
            FixtureExchange(HttpMethod.Get, "/unread.json", 200, "discourse/latest-success.json"),
            FixtureExchange(HttpMethod.Get, "/unseen.json", 200, "discourse/latest-success.json"),
            FixtureExchange(HttpMethod.Get, "/hot.json", 200, "discourse/latest-success.json"),
            FixtureExchange(HttpMethod.Get, "/top.json", 200, "discourse/latest-success.json"),
            FixtureExchange(
                HttpMethod.Get,
                "/c/engineering/7/l/top.json",
                200,
                "discourse/latest-success.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/c/parent/engineering/7/l/latest.json",
                200,
                "discourse/latest-success.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/tag/kotlin/l/latest.json",
                200,
                "discourse/latest-success.json",
            ),
            FixtureExchange(HttpMethod.Get, "/filtered.json", 200, "discourse/latest-success.json"),
            // A first page must not carry `page=0`: Discourse is zero-based, so an absent
            // parameter and `page=0` mean the same page and the parameter only breaks caching.
            FixtureExchange(HttpMethod.Get, "/latest.json", 200, "discourse/latest-success.json"),
        ).use { contract ->
            val connector = contract.feedConnector()

            connector.getFeedPage(FeedRequest(filter = FeedFilter.LATEST)).getOrThrow()
            connector.getFeedPage(
                FeedRequest(
                    filter = FeedFilter.NEW,
                    page = 2,
                    order = "created",
                    ascending = true,
                    subset = "topics",
                ),
            ).getOrThrow()
            connector.getFeedPage(FeedRequest(filter = FeedFilter.UNREAD, page = 1)).getOrThrow()
            connector.getFeedPage(FeedRequest(filter = FeedFilter.UNSEEN, page = 1)).getOrThrow()
            connector.getFeedPage(FeedRequest(filter = FeedFilter.HOT, page = 1)).getOrThrow()
            connector.getFeedPage(
                FeedRequest(filter = FeedFilter.TOP, page = 1, period = "weekly"),
            ).getOrThrow()
            connector.getFeedPage(
                FeedRequest(
                    filter = FeedFilter.TOP,
                    categoryId = "7",
                    categorySlug = "engineering",
                    page = 1,
                    period = "monthly",
                ),
            ).getOrThrow()
            connector.getFeedPage(
                FeedRequest(
                    filter = FeedFilter.LATEST,
                    categoryId = "7",
                    categorySlug = "engineering",
                    parentCategorySlug = "parent",
                    tags = listOf("kotlin"),
                ),
            ).getOrThrow()
            connector.getFeedPage(
                FeedRequest(
                    filter = FeedFilter.LATEST,
                    tags = listOf("kotlin", "ktor"),
                    matchAllTags = true,
                    page = 3,
                ),
            ).getOrThrow()
            connector.getFeedPage(FeedRequest(filterPath = "filtered", page = 1)).getOrThrow()

            val requests = contract.harness.requests
            assertEquals(emptyMap(), requests[0].queryParameters(), "a first page omits `page`")
            assertEquals(
                mapOf(
                    "page" to listOf("2"),
                    "order" to listOf("created"),
                    "ascending" to listOf("true"),
                    "subset" to listOf("topics"),
                ),
                requests[1].queryParameters(),
            )
            assertEquals(mapOf("page" to listOf("1")), requests[2].queryParameters())
            assertEquals(mapOf("page" to listOf("1"), "period" to listOf("weekly")), requests[5].queryParameters())
            assertEquals(
                mapOf("page" to listOf("1"), "period" to listOf("monthly")),
                requests[6].queryParameters(),
            )
            assertEquals(
                mapOf("tags[]" to listOf("kotlin")),
                requests[7].queryParameters(),
                "a first category page sends the tag filter and no `page`",
            )
            assertEquals(
                mapOf(
                    "page" to listOf("3"),
                    "tags[]" to listOf("ktor"),
                    "match_all_tags" to listOf("true"),
                ),
                requests[8].queryParameters(),
            )
            assertEquals(mapOf("page" to listOf("1")), requests[9].queryParameters())
            assertExhausted(contract)
        }
    }

    @Test
    fun topicWindowsSendPostNumberTrackVisitAndFilters() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/t/42/2.json", 200, "discourse/topic-detail.json"),
            FixtureExchange(HttpMethod.Get, "/t/42/posts.json", 200, "discourse/topic-posts.json"),
            FixtureExchange(HttpMethod.Get, "/t/offline-first.json", 200, "discourse/topic-detail.json"),
            FixtureExchange(
                HttpMethod.Get,
                "/posts/by_number/42/2.json",
                200,
                "discourse/post.json",
            ),
        ).use { contract ->
            val connector = contract.topicStreamConnector()

            val atFloor = connector.getTopicWindow(
                TopicWindowRequest(
                    topicId = "42",
                    postNumber = 2,
                    trackVisit = true,
                    filter = "author",
                    usernameFilters = "alice",
                    filterTopLevelReplies = true,
                ),
            ).getOrThrow()
            val bySlug = connector.getTopicWindow(
                TopicWindowRequest(slug = "offline-first", postNumber = 1, trackVisit = true),
            ).getOrThrow()
            val window = connector.getPostWindow(
                topicId = "42",
                postIds = listOf("103", "104"),
                ascending = true,
                includeSuggested = true,
            ).getOrThrow()
            val post = connector.getPostByNumber("42", 2).getOrThrow()

            assertEquals("42", atFloor.topic?.id)
            assertEquals(listOf("101", "102", "103", "104"), atFloor.stream)
            assertEquals(mapOf("101" to 1, "102" to 2), atFloor.postPositions)
            assertEquals(TopicNotificationLevel.WATCHING, atFloor.notificationLevel)
            assertTrue(atFloor.bookmarked)
            assertEquals("43", atFloor.suggestedTopics.single().id)
            assertEquals("Offline-first topic", bySlug.topic?.title)
            assertEquals(2, window.posts.size)
            assertEquals("103", window.posts.first().id)
            assertEquals(mapOf("103" to 3, "104" to 4), window.postPositions)
            assertEquals("bob", post.author.id)
            assertEquals(2L, post.floor)
            assertEquals(null, post.replyToId)

            val requests = contract.harness.requests
            assertEquals(
                mapOf(
                    "track_visit" to listOf("true"),
                    "filter" to listOf("author"),
                    "username_filters" to listOf("alice"),
                    "filter_top_level_replies" to listOf("true"),
                ),
                requests[0].queryParameters(),
            )
            assertEquals(
                mapOf("post_number" to listOf("1"), "track_visit" to listOf("true")),
                requests[1].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "post_ids[]" to listOf("103", "104"),
                    "asc" to listOf("true"),
                    "include_suggested" to listOf("true"),
                ),
                requests[2].queryParameters(),
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun searchEndpointsCoverQueryRecentTagsUsersAndMentions() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/search.json", 200, "discourse/search-grouped.json"),
            FixtureExchange(
                HttpMethod.Get,
                "/u/recent-searches.json",
                200,
                "discourse/recent-searches.json",
            ),
            FixtureExchange(HttpMethod.Delete, "/u/recent-searches.json", 200),
            FixtureExchange(
                HttpMethod.Get,
                "/tags/filter/search",
                200,
                "discourse/tags-search.json",
            ),
            FixtureExchange(HttpMethod.Get, "/u/search/users", 200, "discourse/user-search.json"),
            FixtureExchange(
                HttpMethod.Get,
                "/composer/mentions",
                200,
                "discourse/mention-check.json",
            ),
        ).use { contract ->
            val api = contract.api
            val search = api.search("offline", page = 2, typeFilter = "post").value()
            val recent = api.getRecentSearches().value()
            api.clearRecentSearches().value()
            val tags = api.searchTags(query = "kot", limit = 5).value()
            val users = api.searchUsers(term = "ali", limit = 4).value()
            val mentions = api.checkMentions(listOf("alice", "nobody")).value()

            assertEquals("Offline-first topic", search.topics.single().title)
            assertEquals(102L, search.posts.single().id)
            assertEquals(7, search.postsCount)
            assertEquals(listOf("kotlin", "ktor"), recent.recentSearches)
            assertEquals(listOf("kotlin", "ktor"), tags.results.map { it.name })
            assertEquals("alice", users.users.single().username)
            assertEquals(listOf("moderators"), mentions.groups)

            val requests = contract.harness.requests
            assertEquals(
                mapOf("q" to listOf("offline"), "page" to listOf("2"), "type_filter" to listOf("post")),
                requests[0].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "q" to listOf("kot"),
                    "limit" to listOf("5"),
                ),
                requests[3].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "term" to listOf("ali"),
                    "include_groups" to listOf("true"),
                    "include_messageable_groups" to listOf("false"),
                    "limit" to listOf("4"),
                ),
                requests[4].queryParameters(),
            )
            assertEquals(
                mapOf("names[]" to listOf("alice", "nobody")),
                requests[5].queryParameters(),
            )
            assertExhausted(contract)
        }
    }

    /**
     * The paged list must page by `offset = page * limit`; the server's
     * `notifications_controller.rb` reads `offset` and `limit` only, so a `page` parameter made
     * page 2+ re-serve page 1 forever.
     */
    @Test
    fun notificationsPageByOffsetAndReadTheServerLoadMoreFlag() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/notifications", 200, "discourse/notifications.json"),
            FixtureExchange(HttpMethod.Get, "/notifications", 200, "discourse/notifications-last-page.json"),
            FixtureExchange(HttpMethod.Get, "/notifications", 200, "discourse/notifications.json"),
            FixtureExchange(HttpMethod.Get, "/notifications", 200, "discourse/notifications.json"),
            FixtureExchange(HttpMethod.Put, "/notifications/mark-read", 200, "discourse/success.json"),
            FixtureExchange(HttpMethod.Put, "/notifications/mark-read", 200, "discourse/success.json"),
        ).use { contract ->
            val connector = contract.notificationConnector()

            val page = connector.getNotifications(page = 2, limit = 30).getOrThrow()
            val last = connector.getNotifications(page = 3, limit = 30).getOrThrow()
            val recent = connector.getRecentNotifications(limit = 10, silent = true).getOrThrow()
            val unread = connector.unreadCount().getOrThrow()
            connector.markRead("9001").getOrThrow()
            connector.markAllRead().getOrThrow()

            assertEquals(2, page.items.size)
            assertEquals("9001", page.items.first().id)
            assertEquals(2, page.items.first().typeId)
            assertTrue(page.items.first().highPriority)
            assertEquals("bob", page.items.first().actorUsername)
            assertEquals("Offline-first topic", page.items.first().title)
            assertEquals(12, page.total)
            assertEquals("8999", page.seenNotificationId)
            // `load_more_notifications` says there are rows after this page; page 4 is next.
            assertEquals(3, page.nextPage)
            // The last-page fixture carries no `load_more_notifications`, and
            // `total_rows_notifications` bounds the count, so paging stops.
            assertEquals(null, last.nextPage)
            assertEquals(1, recent.unreadCount)
            assertEquals(1, unread)

            val requests = contract.harness.requests
            assertEquals(
                mapOf("offset" to listOf("60"), "limit" to listOf("30")),
                requests[0].queryParameters(),
            )
            assertEquals(
                mapOf("offset" to listOf("90"), "limit" to listOf("30")),
                requests[1].queryParameters(),
            )
            assertEquals(
                mapOf("limit" to listOf("10"), "recent" to listOf("true"), "silent" to listOf("true")),
                requests[2].queryParameters(),
            )
            assertEquals(
                mapOf("limit" to listOf("60"), "recent" to listOf("true"), "silent" to listOf("true")),
                requests[3].queryParameters(),
            )
            assertEquals(mapOf("id" to "9001"), requests[4].formFields())
            assertEquals(emptyMap(), requests[5].formFields())
            assertExhausted(contract)
        }
    }

    /** A first page omits `offset` entirely, and a full page without server flags still pages. */
    @Test
    fun firstNotificationPageOmitsOffsetAndFallsBackToAFullPage() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/notifications", 200, "discourse/notifications-unflagged.json"),
        ).use { contract ->
            val connector = contract.notificationConnector()

            val page = connector.getNotifications(page = 0, limit = 2).getOrThrow()

            assertEquals(2, page.items.size)
            // Neither `load_more_notifications` nor `total_rows_notifications` is present, so the
            // only remaining evidence is the full page itself.
            assertEquals(1, page.nextPage)
            assertEquals(
                mapOf("limit" to listOf("2")),
                contract.harness.requests.single().queryParameters(),
            )
            assertExhausted(contract)
        }
    }

    /**
     * `GET /bookmarks.json` has no server route (`config/routes.rb` declares only create/destroy/
     * update plus `bookmarks/bulk`), so the connector surface is the user-scoped list and the cap
     * the server enforces is applied before the request.
     */
    @Test
    fun bookmarksListTheUserScopeAndClampTheServerLimit() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/bookmarks.json",
                200,
                "discourse/user-bookmarks.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/bookmarks.json",
                200,
                "discourse/user-bookmarks.json",
            ),
            FixtureExchange(HttpMethod.Post, "/bookmarks.json", 200, "discourse/bookmark-created.json"),
            FixtureExchange(HttpMethod.Put, "/bookmarks/500.json", 200, "discourse/bookmark-created.json"),
            FixtureExchange(HttpMethod.Put, "/bookmarks/bulk.json", 200, "discourse/success.json"),
            FixtureExchange(HttpMethod.Delete, "/bookmarks/500.json", 200),
        ).use { contract ->
            val connector = contract.bookmarkConnector()

            val entries = connector.getUserBookmarks("alice", page = 1, limit = 20).getOrThrow()
            connector.getUserBookmarks("alice", page = 0, limit = 100).getOrThrow()
            val created = connector.createBookmark(
                BookmarkTarget(BookmarkableType.POST, "102"),
                BookmarkMutation(name = "Follow up"),
            ).getOrThrow()
            val updated = connector.updateBookmark(
                "500",
                BookmarkMutation(name = "Renamed"),
            ).getOrThrow()
            connector.clearReminders(listOf("500")).getOrThrow()
            connector.deleteBookmark("500").getOrThrow()

            assertEquals(BookmarkableType.POST, entries.data.single().type)
            assertEquals("Offline-first topic", entries.data.single().title)
            assertNotNull(entries.data.single().reminderAt)
            assertEquals("500", created.id)
            assertEquals(2, updated.postNumber)

            val requests = contract.harness.requests
            assertEquals(
                mapOf("page" to listOf("1"), "limit" to listOf("20")),
                requests[0].queryParameters(),
            )
            assertEquals(
                mapOf("limit" to listOf("20")),
                requests[1].queryParameters(),
                "`limit` is clamped to the server cap of 20, and page 0 is omitted",
            )
            val createBody = Json.parseToJsonElement(requests[2].bodyText).jsonObject
            assertEquals("102", createBody["bookmarkable_id"]?.jsonPrimitive?.content)
            assertEquals("Post", createBody["bookmarkable_type"]?.jsonPrimitive?.content)
            assertEquals("Follow up", createBody["name"]?.jsonPrimitive?.content)

            val updateBody = Json.parseToJsonElement(requests[3].bodyText).jsonObject
            assertEquals("Renamed", updateBody["name"]?.jsonPrimitive?.content)

            val bulkBody = Json.parseToJsonElement(requests[4].bodyText).jsonObject
            assertEquals(
                listOf("500"),
                bulkBody["bookmark_ids"]?.jsonArray?.map { it.jsonPrimitive.content },
            )
            assertEquals(
                "clear_reminder",
                bulkBody["operation"]?.jsonObject?.get("type")?.jsonPrimitive?.content,
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun userProfileEndpointsResolveProfileCardSummaryActionsAndTopics() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/u/alice.json", 200, "discourse/user-profile.json"),
            FixtureExchange(HttpMethod.Get, "/u/alice/card.json", 200, "discourse/user-profile.json"),
            FixtureExchange(HttpMethod.Get, "/u/alice/summary.json", 200, "discourse/user-summary.json"),
            FixtureExchange(
                HttpMethod.Get,
                "/user_actions.json",
                200,
                "discourse/user-actions.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/topics/created-by/alice.json",
                200,
                "discourse/latest-success.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/user_actions.json",
                200,
                "discourse/user-actions.json",
            ),
        ).use { contract ->
            val connector = contract.userProfileConnector()

            val profile = connector.getProfile("alice").getOrThrow()
            val card = connector.getCard("alice", topicId = "42").getOrThrow()
            val summary = connector.getSummary("alice").getOrThrow()
            val actions = connector.getActions("alice", filter = "4,5", offset = 20).getOrThrow()
            val topics = connector.getCreatedTopics("alice", page = 1).getOrThrow()
            // The secondary activity chips send a single action type; the connector
            // forwards the opaque string unchanged.
            val likes = connector.getActions("alice", filter = "1", offset = 0).getOrThrow()

            assertEquals("alice", profile.username)
            assertEquals(3, profile.trustLevel)
            assertEquals("https://fixture.thread.test/avatar/120/9.png", profile.avatar)
            assertEquals(3, card.topicPostCounts["42"])
            assertEquals(900, summary.postsReadCount)
            assertEquals("Offline-first topic", summary.topTopics.single().title)
            assertEquals("Latest reply", summary.topReplies.single().content)
            assertEquals("alice", actions.single().username)
            assertEquals("https://fixture.thread.test/t/offline-first/42/2", actions.single().url)
            assertEquals("Offline-first topic", topics.data.single().title)

            val requests = contract.harness.requests
            assertEquals(
                mapOf("include_post_count_for" to listOf("42")),
                requests[1].queryParameters(),
            )
            assertEquals(
                mapOf("username" to listOf("alice"), "filter" to listOf("4,5"), "offset" to listOf("20")),
                requests[3].queryParameters(),
            )
            assertEquals(mapOf("page" to listOf("1")), requests[4].queryParameters())
            assertEquals(
                mapOf("username" to listOf("alice"), "filter" to listOf("1"), "offset" to listOf("0")),
                requests[5].queryParameters(),
            )
            assertEquals("alice", likes.single().username)
            assertExhausted(contract)
        }
    }

    @Test
    fun aStaleDraftSequenceSurfacesAsRemoteDraftConflict() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/drafts.json",
                409,
                body = """{"errors":["Draft is out of date"]}""",
            ),
        ).use { contract ->
            val connector = contract.draftConnector()

            val result = connector.saveDraft(
                key = "thread:new:5",
                data = """{"reply":"local"}""",
                sequence = 2,
            )

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is ai.saniou.thread.domain.model.forum.RemoteDraftConflictException)
            // The local payload and sequence travelled unchanged; no force_save was invented.
            assertEquals(
                mapOf(
                    "draft_key" to "thread:new:5",
                    "data" to """{"reply":"local"}""",
                    "sequence" to "2",
                ),
                contract.harness.requests.single().formFields(),
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun draftsCoverListGetSaveAndDelete() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/drafts.json", 200, "discourse/drafts.json"),
            FixtureExchange(HttpMethod.Get, "/drafts/topic_12.json", 200, "discourse/draft.json"),
            FixtureExchange(HttpMethod.Post, "/drafts.json", 200, "discourse/draft.json"),
            FixtureExchange(HttpMethod.Delete, "/drafts/topic_12.json", 200),
        ).use { contract ->
            val connector = contract.draftConnector()

            val list = connector.getDrafts(offset = 0, limit = 20).getOrThrow()
            val draft = connector.getDraft("topic_12").getOrThrow()
            val saved = connector.saveDraft(
                key = "topic_12",
                data = "{\"reply\":\"hello\"}",
                sequence = 3,
                force = true,
            ).getOrThrow()
            connector.deleteDraft("topic_12", sequence = 3).getOrThrow()

            assertEquals("topic_12", list.single().key)
            assertEquals(3, list.single().sequence)
            assertEquals("{\"reply\":\"hello\"}", draft?.data)
            assertEquals(3, saved.sequence)

            val requests = contract.harness.requests
            assertEquals(
                mapOf("offset" to listOf("0"), "limit" to listOf("20")),
                requests[0].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "draft_key" to "topic_12",
                    "data" to "{\"reply\":\"hello\"}",
                    "sequence" to "3",
                    "force_save" to "true",
                ),
                requests[2].formFields(),
            )
            assertEquals(mapOf("sequence" to listOf("3")), requests[3].queryParameters())
            assertExhausted(contract)
        }
    }

    @Test
    fun postActionsAndTopicTrackingUseFormAndQueryContract() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/post_actions", 200, "discourse/success.json"),
            FixtureExchange(HttpMethod.Delete, "/post_actions/102", 200),
            FixtureExchange(
                HttpMethod.Get,
                "/post_action_types.json",
                200,
                "discourse/post-action-types.json",
            ),
            FixtureExchange(HttpMethod.Post, "/post_actions", 200, "discourse/success.json"),
            FixtureExchange(HttpMethod.Delete, "/posts/102.json", 200),
            FixtureExchange(HttpMethod.Put, "/posts/102/recover.json", 200),
            FixtureExchange(HttpMethod.Post, "/t/42/notifications", 200),
            FixtureExchange(HttpMethod.Delete, "/t/42/timings.json", 200),
            FixtureExchange(HttpMethod.Delete, "/t/42/timings.json", 200),
            FixtureExchange(HttpMethod.Get, "/t/42.json", 200, "discourse/topic-detail.json"),
        ).use { contract ->
            val actions = contract.postActionConnector()
            val tracking = contract.topicTrackingConnector()

            actions.like("42", "102").getOrThrow()
            actions.unlike("42", "102").getOrThrow()
            val reasons = actions.flagReasons().getOrThrow()
            actions.report(
                PostReport(postId = "102", reasonId = 4, message = "spam", flagTopic = true),
            ).getOrThrow()
            actions.deletePost("102").getOrThrow()
            actions.recoverPost("102").getOrThrow()
            tracking.setNotificationLevel("42", TopicNotificationLevel.WATCHING).getOrThrow()
            tracking.markUnread("42").getOrThrow()
            tracking.markUnread("42", all = true).getOrThrow()
            tracking.trackVisit("42").getOrThrow()

            assertEquals(listOf(3, 4), reasons.map { it.id })
            assertTrue(reasons.all { it.isFlag })

            val requests = contract.harness.requests
            assertEquals(mapOf("id" to "102", "post_action_type_id" to "2"), requests[0].formFields())
            assertEquals(
                mapOf("post_action_type_id" to listOf("2")),
                requests[1].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "id" to "102",
                    "post_action_type_id" to "4",
                    "message" to "spam",
                    "flag_topic" to "true",
                ),
                requests[3].formFields(),
            )
            assertEquals(
                mapOf("notification_level" to "3"),
                requests[6].formFields(),
            )
            assertEquals(mapOf("last" to listOf("1")), requests[7].queryParameters())
            assertEquals(emptyMap(), requests[8].queryParameters())
            assertEquals(
                mapOf("track_visit" to listOf("true")),
                requests[9].queryParameters(),
            )
            assertEquals("1", requests[9].header("Discourse-Track-View"))
            assertExhausted(contract)
        }
    }

    @Test
    fun uploadLookupResolvesShortUrls() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/uploads/lookup-urls",
                200,
                "discourse/uploads-lookup.json",
            ),
        ).use { contract ->
            val connector = contract.uploadConnector()
            val assets = connector.lookupUrls(listOf("upload://abc123")).getOrThrow()

            assertEquals(1, assets.size)
            assertEquals("77", assets.single().id)
            assertEquals("/uploads/default/original/1X/abc.png", assets.single().url)
            assertEquals("upload://abc123", assets.single().shortUrl)

            val body = Json.parseToJsonElement(contract.harness.requests.single().bodyText).jsonObject
            assertEquals(
                listOf("upload://abc123"),
                body["short_urls"]?.jsonArray?.map { it.jsonPrimitive.content },
            )
            assertExhausted(contract)
        }
    }

    /**
     * `POST /posts.json` must thread a reply (`reply_to_post_number`, the quoted **floor**) and
     * carry the composer `draft_key`; a new topic sends the channel-scoped key and no floor.
     */
    @Test
    fun createPostSendsTheReplyFloorAndTheDraftKey() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/posts.json", 200, "discourse/post-created.json"),
            FixtureExchange(HttpMethod.Post, "/posts.json", 200, "discourse/post-created.json"),
        ).use { contract ->
            val connector = contract.postingConnector()

            connector.createReply(
                topicId = "42",
                draft = PostDraft(content = "回复", quotePostId = "102", quotePostFloor = 7L),
            )
            connector.createThread(channelId = "5", draft = PostDraft(title = "标题", content = "正文"))

            val requests = contract.harness.requests
            assertEquals(
                mapOf(
                    "raw" to "回复",
                    "topic_id" to "42",
                    "reply_to_post_number" to "7",
                    "draft_key" to "thread:$SOURCE_ID:42",
                ),
                requests[0].formFields(),
            )
            assertEquals(
                mapOf(
                    "raw" to "正文",
                    "title" to "标题",
                    "category" to "5",
                    "draft_key" to "thread:new:5",
                ),
                requests[1].formFields(),
            )
            assertExhausted(contract)
        }
    }

    /** A moderated site queues the post: the connector reports the pending state, not a failure. */
    @Test
    fun anEnqueuedPostDecodesAsPendingModeration() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/posts.json", 200, "discourse/post-enqueued.json"),
        ).use { contract ->
            val result = contract.postingConnector()
                .createReply("42", PostDraft(content = "回复"))

            assertEquals("等待审核", result.message)
            assertEquals(null, result.postId)
            assertEquals(null, result.topicId)
            assertExhausted(contract)
        }
    }

    /**
     * The dismiss endpoints need the server's own vocabulary: `topics/bulk.json` takes an
     * `operation` **hash** (`operation[type]`) and selects rows with `filter=unread`, while
     * `topics/reset-new.json` needs `dismiss_topics`/`dismiss_posts` to have anything to dismiss.
     */
    @Test
    fun dismissEndpointsSendTheServerOperationShape() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Put, "/topics/reset-new.json", 200, "discourse/success.json"),
            FixtureExchange(HttpMethod.Put, "/topics/reset-new.json", 200, "discourse/success.json"),
            FixtureExchange(HttpMethod.Put, "/topics/bulk.json", 200, "discourse/success.json"),
        ).use { contract ->
            val connector = contract.feedConnector()

            connector.dismissNewTopics().getOrThrow()
            connector.dismissNewTopics(categoryId = "7").getOrThrow()
            connector.dismissUnreadTopics(emptyList()).getOrThrow()

            val requests = contract.harness.requests
            assertEquals(
                mapOf("dismiss_topics" to "true", "dismiss_posts" to "false"),
                requests[0].formFields(),
            )
            assertEquals(
                mapOf(
                    "category_id" to "7",
                    "dismiss_topics" to "true",
                    "dismiss_posts" to "false",
                ),
                requests[1].formFields(),
            )
            assertEquals(
                mapOf("operation[type]" to "dismiss_posts", "filter" to "unread"),
                requests[2].formFields(),
            )
            assertExhausted(contract)
        }
    }

    /** The invite response is rooted under `user`; the flat DTO decoded to an empty participant. */
    @Test
    fun inviteParticipantUnwrapsTheUserRoot() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/t/42/invite.json", 200, "discourse/invite-participant.json"),
        ).use { contract ->
            val response = contract.api
                .invitePrivateMessageParticipant("42", "bob")
                .value()

            assertEquals("9", response.user?.id)
            assertEquals("bob", response.user?.username)
            assertEquals("Bob", response.user?.name)
            assertExhausted(contract)
        }
    }

    /**
     * `TopicView#filter_posts` checks `post_number` before `page`, so asking for a floor must not
     * also send a page: the server would answer the window around that floor either way, but the
     * two parameters together make the request ambiguous and the page silently ignored.
     */
    @Test
    fun topicDetailSendsOnlyTheFloorItWasAskedFor() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/t/42.json", 200, "discourse/topic-detail.json"),
            FixtureExchange(HttpMethod.Get, "/t/42.json", 200, "discourse/topic-detail.json"),
        ).use { contract ->
            val source = contract.source()

            source.getTopicDetail("42", page = 1).getOrThrow()
            source.getTopicDetail("42", page = 3).getOrThrow()

            val requests = contract.harness.requests
            assertEquals(emptyMap(), requests[0].queryParameters(), "page 1 asks for no floor")
            assertEquals(
                mapOf("post_number" to listOf("3")),
                requests[1].queryParameters(),
                "a specific floor travels as `post_number`, never as `page`",
            )
            assertExhausted(contract)
        }
    }

    @Test
    fun discourseHasNoNativeProfileWriterButExposesItsPreferencesPage() = runBlocking {
        contract().use { contract ->
            val source = contract.source()

            // The connector has no `updateProfile`, so the native 编辑资料 sheet must stay
            // hidden; the site's own account page is the honest alternative.
            assertFalse(source.capabilities.supportsProfileEdit)
            assertEquals(
                "https://fixture.thread.test/u/alice/preferences/account",
                source.profilePreferencesUrl("alice"),
            )
            assertNull(source.profilePreferencesUrl("  "))
            assertExhausted(contract)
        }
    }

    @Test
    fun authenticatedRequestsCarryRedactedApiKeyHeader() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/latest.json", 200, "discourse/latest-success.json"),
        ).use { contract ->
            contract.api.getLatestTopics().value()

            val request = contract.harness.requests.single()
            assertTrue(request.header("User-Api-Key") != null)
            assertEquals("<redacted>", request.header("User-Api-Key"))
            assertExhausted(contract)
        }
    }

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private fun assertExhausted(contract: KtorfitContract) = contract.harness.assertExhausted()

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.context(): DiscourseConnectorContext = DiscourseConnectorContext(
        api = api,
        sourceId = SOURCE_ID,
        sourceName = SOURCE_NAME,
        baseUrl = "https://fixture.thread.test",
    ) { mapOf("7" to "Engineering") }

    /**
     * A real `DiscourseSource` over the contract API, for adapter-level assertions
     * (`getTopicDetail` lives on `Source`, not on a connector).
     */
    private fun KtorfitContract.source(): DiscourseSource {
        val database = TestDb().database
        val context = context()
        return DiscourseSource(
            api = api,
            cache = SqlDelightSourceCache(database),
            db = database,
            settingsRepository = SettingsRepositoryImpl(database),
            feedConnector = DiscourseFeedConnector(context),
            connection = DiscourseConnectionConfig(
                sourceId = SOURCE_ID,
                displayName = SOURCE_NAME,
                baseUrl = "https://fixture.thread.test/",
                sourceType = SourceType.DISCOURSE,
            ),
        )
    }

    private fun KtorfitContract.feedConnector() = DiscourseFeedConnector(context())
    private fun KtorfitContract.tagConnector() = DiscourseTagConnector(context())
    private fun KtorfitContract.topicStreamConnector() = DiscourseTopicStreamConnector(context())
    private fun KtorfitContract.topicTrackingConnector() = DiscourseTopicTrackingConnector(context())
    private fun KtorfitContract.notificationConnector() = DiscourseNotificationConnector(context())
    private fun KtorfitContract.bookmarkConnector() = DiscourseBookmarkConnector(context())
    private fun KtorfitContract.userProfileConnector() = DiscourseUserProfileConnector(context())
    private fun KtorfitContract.draftConnector() = DiscourseDraftConnector(context())
    private fun KtorfitContract.postActionConnector() = DiscoursePostActionConnector(context())
    private fun KtorfitContract.uploadConnector() = DiscourseUploadConnector(context())
    private fun KtorfitContract.postingConnector() =
        DiscoursePostingConnector(SOURCE_ID, ContractDiscoursePostTransport(api))

    private fun <T> SaniouResult<T>.value(): T = when (this) {
        is SaniouResult.Success -> data
        is SaniouResult.Error -> throw ex
    }

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}

/**
 * Post transport over the real contract API, so the assertions cover the DTO decode and the
 * exact form fields the connector builds instead of a hand-written fake response.
 */
private class ContractDiscoursePostTransport(
    private val api: DiscourseApi,
) : DiscoursePostTransport {
    override suspend fun upload(
        attachment: PostAttachment,
    ): DiscourseUploadResponse = error("this contract test posts text only")

    override suspend fun createPost(
        raw: String,
        title: String?,
        category: String?,
        topicId: String?,
        replyToPostNumber: Int?,
        draftKey: String?,
        tags: List<String>,
        whisper: Boolean,
    ): DiscourseCreatePostResponse = when (
        val result = api.createPost(
            raw = raw,
            title = title,
            category = category,
            topicId = topicId,
            replyToPostNumber = replyToPostNumber,
            draftKey = draftKey,
            tags = tags,
            whisper = whisper.takeIf { it },
        )
    ) {
        is SaniouResult.Success -> result.data
        is SaniouResult.Error -> throw result.ex
    }
}
