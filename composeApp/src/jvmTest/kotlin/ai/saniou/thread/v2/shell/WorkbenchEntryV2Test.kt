package ai.saniou.thread.v2.shell

import ai.saniou.coreui.platform.AppEntry
import ai.saniou.coreui.platform.AppEntrySource
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.repository.ContentLinkRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure entry-routing contract: URL grammar, id preservation and the
 * repository-backed http(s) branch. No Compose, no database.
 */
class WorkbenchEntryV2Test {

    @Test
    fun destinationLinksOpenTheirDestinationRoot() {
        listOf(
            "thread://home" to WorkbenchDestination.Home,
            "thread://channels" to WorkbenchDestination.Channels,
            "thread://feed" to WorkbenchDestination.Feed,
            "thread://library" to WorkbenchDestination.Library,
            "thread://inbox" to WorkbenchDestination.Inbox,
        ).forEach { (url, destination) ->
            val navigate = navigate(url)
            assertEquals(destination, navigate.destination, url)
            assertEquals(destination.id, navigate.route.name, url)
            assertNull(navigate.sourceId, url)
        }
    }

    @Test
    fun settingsIsARouteInsideTheCurrentDestination() {
        val navigate = navigate("thread://settings")
        assertNull(navigate.destination)
        assertEquals(WorkbenchRoutes.Settings, navigate.route.name)
    }

    @Test
    fun chatCarriesTheChannelIdOrFallsBackToTheChatRoot() {
        val channel = navigate("thread://chat/42")
        assertEquals(WorkbenchDestination.Chat, channel.destination)
        assertEquals("42", channel.route.arguments["channel"])

        assertEquals(
            WorkbenchDestination.Chat,
            navigate("thread://chat").destination,
        )
        assertEquals(
            WorkbenchRoutes.Chat,
            navigate("thread://chat/").route.name,
        )
    }

    @Test
    fun forumLinksKeepTheSourceAndTopicIds() {
        val navigate = navigate("thread://forum/tieba/42")
        assertEquals(WorkbenchDestination.Channels, navigate.destination)
        assertEquals(WorkbenchRoutes.Thread, navigate.route.name)
        assertEquals("tieba", navigate.route.arguments["source"])
        assertEquals("42", navigate.route.arguments["thread"])
        assertEquals("tieba", navigate.sourceId)

        // A comment fragment still opens its parent topic; the id is the URL's own.
        val comment = navigate("thread://forum/tieba/42#comment-9")
        assertEquals("42", comment.route.arguments["thread"])
    }

    @Test
    fun readerLinksOpenTheReaderNamespaceArticle() {
        val navigate = navigate("thread://reader/article-7")
        assertEquals(WorkbenchDestination.Library, navigate.destination)
        assertEquals(WorkbenchRoutes.Article, navigate.route.name)
        assertEquals("feed", navigate.route.arguments["source"])
        assertEquals("article-7", navigate.route.arguments["article"])
    }

    @Test
    fun trailingSlashesQueriesAndCaseAreNormalized() {
        assertEquals(
            WorkbenchDestination.Inbox,
            navigate("  THREAD://INBOX/  ").destination,
        )
        assertEquals("42", navigate("thread://chat/42?tab=thread").route.arguments["channel"])
        assertEquals(
            WorkbenchDestination.Home,
            navigate("thread://home/").destination,
        )
    }

    @Test
    fun malformedAndUnknownThreadLinksAreUnsupported() {
        listOf(
            "",
            "   ",
            "thread://",
            "thread://forum",
            "thread://forum/tieba",
            "thread://reader",
            "thread://social/mastodon",
            "thread://social/mastodon/1/extra",
            "thread://does-not-exist/1",
            "mailto:someone@example.com",
            "javascript:alert(1)",
            "not a url",
        ).forEach { url ->
            assertIs<WorkbenchEntryIntentV2.Unsupported>(
                WorkbenchDeepLinkV2.parse(url),
                "expected $url to be unsupported",
            )
        }
    }

    @Test
    fun httpLinksNeedRepositoryResolution() {
        assertEquals(
            WorkbenchEntryIntentV2.Resolve("https://example.com/topic/1"),
            WorkbenchDeepLinkV2.parse("https://example.com/topic/1"),
        )
        assertEquals(
            WorkbenchEntryIntentV2.Resolve("http://example.com/topic/1"),
            WorkbenchDeepLinkV2.parse("http://example.com/topic/1"),
        )
    }

    @Test
    fun resolvedTopicOpensARealThreadRoute() = runTest {
        val reference = ContentReference(
            kind = ContentReferenceKind.TOPIC,
            id = "42",
            sourceId = "tieba",
            canonicalUrl = "https://tieba.baidu.com/p/42",
        )
        val links = FakeContentLinks(LinkResolution.Internal(reference, availableOffline = true))

        val target = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchUrlV2("https://tieba.baidu.com/p/42", links),
        )
        assertEquals(WorkbenchDestination.Channels, target.destination)
        assertEquals(WorkbenchRoutes.Thread, target.route.name)
        assertEquals("tieba", target.route.arguments["source"])
        assertEquals("42", target.route.arguments["thread"])
        assertEquals("tieba", target.sourceId)
        assertEquals("https://tieba.baidu.com/p/42", links.lastUrl)
    }

    @Test
    fun resolvedCommentOpensItsParentTopic() = runTest {
        val reference = ContentReference(
            kind = ContentReferenceKind.COMMENT,
            id = "99",
            sourceId = "nmb",
            parentId = "77",
        )
        val target = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchUrlV2(
                "https://nmb.example/t/77",
                FakeContentLinks(LinkResolution.Internal(reference, availableOffline = false)),
            ),
        )
        assertEquals(WorkbenchRoutes.Thread, target.route.name)
        assertEquals("77", target.route.arguments["thread"])
        assertEquals("nmb", target.sourceId)
    }

    @Test
    fun resolvedArticleOpensTheLibraryArticleRoute() = runTest {
        val reference = ContentReference(
            kind = ContentReferenceKind.ARTICLE,
            id = "article-7",
            sourceId = "feed",
        )
        val target = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchUrlV2(
                "https://example.com/post/7",
                FakeContentLinks(LinkResolution.Internal(reference, availableOffline = true)),
            ),
        )
        assertEquals(WorkbenchDestination.Library, target.destination)
        assertEquals(WorkbenchRoutes.Article, target.route.name)
        assertEquals("article-7", target.route.arguments["article"])

        // ARTICLE does not require a source: the reader namespace is the fallback.
        val bare = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchUrlV2(
                "https://example.com/post/8",
                FakeContentLinks(
                    LinkResolution.Internal(
                        ContentReference(ContentReferenceKind.ARTICLE, "article-8"),
                        availableOffline = true,
                    ),
                ),
            ),
        )
        assertEquals("feed", bare.route.arguments["source"])
    }

    @Test
    fun unresolvedHttpLinksFallBackToTheExternalBrowser() = runTest {
        val target = assertIs<WorkbenchEntryTargetV2.External>(
            resolveWorkbenchUrlV2(
                "https://example.com/unrelated",
                FakeContentLinks(LinkResolution.External("https://example.com/unrelated")),
            ),
        )
        assertEquals("https://example.com/unrelated", target.url)
    }

    @Test
    fun unsupportedResolutionAndRepositoryFailuresAreVisibleNoOps() = runTest {
        val unsupported = assertIs<WorkbenchEntryTargetV2.Ignored>(
            resolveWorkbenchUrlV2(
                "https://example.com/x",
                FakeContentLinks(LinkResolution.Unsupported("not local content")),
            ),
        )
        assertEquals("not local content", unsupported.reason)

        val failure = assertIs<WorkbenchEntryTargetV2.Ignored>(
            resolveWorkbenchUrlV2("https://example.com/x", ThrowingContentLinks),
        )
        assertEquals("resolution exploded", failure.reason)

        assertEquals(
            WorkbenchEntryTargetV2.Ignored("内容链接解析不可用"),
            resolveWorkbenchUrlV2("https://example.com/x", null),
        )
    }

    @Test
    fun threadDestinationsNeverTouchTheRepository() = runTest {
        val target = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchEntryV2(
                AppEntry("thread://inbox", AppEntrySource.NOTIFICATION),
                ThrowingContentLinks,
            ),
        )
        assertEquals(WorkbenchDestination.Inbox, target.destination)
    }

    @Test
    fun fileImportEntriesAreIgnoredBeforeUrlParsing() = runTest {
        val target = assertIs<WorkbenchEntryTargetV2.Ignored>(
            resolveWorkbenchEntryV2(
                AppEntry("{\"not\":\"a url\"}", AppEntrySource.FILE_IMPORT),
                ThrowingContentLinks,
            ),
        )
        assertTrue(target.reason.contains("文件导入"))
    }

    @Test
    fun socialDeepLinksOpenTheTimelineOrOnePost() = runTest {
        val timeline = navigate("thread://social")
        assertEquals(WorkbenchDestination.Feed, timeline.destination)
        assertEquals(WorkbenchRoutes.Social, timeline.route.name)
        assertTrue(timeline.route.arguments.isEmpty())

        val post = navigate("thread://social/mastodon/1")
        assertEquals(WorkbenchDestination.Feed, post.destination)
        assertEquals(WorkbenchRoutes.SocialPost, post.route.name)
        assertEquals("mastodon", post.route.arguments["source"])
        assertEquals("1", post.route.arguments["post"])
        assertNull(post.sourceId)
    }

    @Test
    fun aStoredSocialPostOpensTheLocalReadingPaneWithItsCanonicalLink() = runTest {
        val target = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchUrlV2(
                "https://social.example/@a/1",
                FakeContentLinks(
                    LinkResolution.Internal(
                        ContentReference(
                            kind = ContentReferenceKind.SOCIAL_POST,
                            id = "1",
                            sourceId = "mastodon",
                            canonicalUrl = "https://social.example/@a/1",
                        ),
                        availableOffline = true,
                    ),
                ),
            ),
        )
        assertEquals(WorkbenchDestination.Feed, target.destination)
        assertEquals(WorkbenchRoutes.SocialPost, target.route.name)
        assertEquals("mastodon", target.route.arguments["source"])
        assertEquals("1", target.route.arguments["post"])
        assertEquals("https://social.example/@a/1", target.route.arguments["link"])

        // A social reference always carries its source; without a stored link the
        // local reading pane is still the destination and the pane reports it.
        val withoutLink = assertIs<WorkbenchEntryTargetV2.Navigate>(
            resolveWorkbenchUrlV2(
                "https://social.example/@a/2",
                FakeContentLinks(
                    LinkResolution.Internal(
                        ContentReference(
                            kind = ContentReferenceKind.SOCIAL_POST,
                            id = "2",
                            sourceId = "mastodon",
                        ),
                        availableOffline = false,
                    ),
                ),
            ),
        )
        assertEquals(WorkbenchRoutes.SocialPost, withoutLink.route.name)
        assertNull(withoutLink.route.arguments["link"])
    }

    @Test
    fun externalUrlReferencesOpenOnlyHttpSchemes() = runTest {
        val http = assertIs<WorkbenchEntryTargetV2.External>(
            resolveWorkbenchUrlV2(
                "https://example.com/a",
                FakeContentLinks(
                    LinkResolution.Internal(
                        ContentReference(ContentReferenceKind.EXTERNAL_URL, "https://example.com/a"),
                        availableOffline = false,
                    ),
                ),
            ),
        )
        assertEquals("https://example.com/a", http.url)

        assertIs<WorkbenchEntryTargetV2.Ignored>(
            resolveWorkbenchUrlV2(
                "file:///etc/passwd",
                FakeContentLinks(
                    LinkResolution.Internal(
                        ContentReference(ContentReferenceKind.EXTERNAL_URL, "file:///etc/passwd"),
                        availableOffline = false,
                    ),
                ),
            ),
        )
    }

    @Test
    fun historyAndReadLaterDeepLinksLandOnTheLibraryTabs() {
        listOf(
            "thread://history" to WorkbenchRoutes.History,
            "thread://read-later" to WorkbenchRoutes.ReadLater,
            "thread://readlater" to WorkbenchRoutes.ReadLater,
            "thread://library?tab=history" to WorkbenchRoutes.History,
            "thread://library?tab=read-later" to WorkbenchRoutes.ReadLater,
            "thread://library?tab=saved" to WorkbenchDestination.Library.id,
        ).forEach { (url, route) ->
            val navigate = navigate(url)
            assertEquals(WorkbenchDestination.Library, navigate.destination, url)
            assertEquals(route, navigate.route.name, url)
            assertNull(navigate.sourceId, url)
        }
    }

    @Test
    fun anUnknownLibraryTabIsRejectedInsteadOfSilentlyOpeningSaved() {
        val rejected = assertIs<WorkbenchEntryIntentV2.Unsupported>(
            WorkbenchDeepLinkV2.parse("thread://library?tab=nope"),
        )
        assertTrue(rejected.reason.contains("nope"))
    }

    private fun navigate(url: String): WorkbenchEntryIntentV2.Navigate =
        assertIs<WorkbenchEntryIntentV2.Navigate>(WorkbenchDeepLinkV2.parse(url))
}

private class FakeContentLinks(
    private val resolution: LinkResolution,
) : ContentLinkRepository {
    var lastUrl: String? = null

    override suspend fun resolveUrl(url: String): LinkResolution {
        lastUrl = url
        return resolution
    }

    override suspend fun resolveReference(reference: ContentReference): LinkResolution = resolution
}

private val ThrowingContentLinks: ContentLinkRepository = object : ContentLinkRepository {
    override suspend fun resolveUrl(url: String): LinkResolution =
        throw IllegalStateException("resolution exploded")

    override suspend fun resolveReference(reference: ContentReference): LinkResolution =
        throw IllegalStateException("resolution exploded")
}
