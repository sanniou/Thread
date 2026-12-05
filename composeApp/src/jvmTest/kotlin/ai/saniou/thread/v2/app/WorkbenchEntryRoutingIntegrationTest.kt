package ai.saniou.thread.v2.app

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.AppEntrySource
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.v2.EmptyInboxPortV2
import ai.saniou.thread.v2.EmptyLibraryPortV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.inbox.INBOX_PAGE_TAG
import ai.saniou.thread.v2.library.LIBRARY_PAGE_TAG
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.social.SOCIAL_PAGE_TAG
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialPostV2
import ai.saniou.thread.v2.social.SocialSourceV2
import ai.saniou.thread.v2.social.socialPostV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.v2.testHomeState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Root-level entry routing: the real shell receives [AppEntryController] entries,
 * applies them exactly once, and stops consuming when the host leaves composition.
 * No tray, no OS notification, no window is created here.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchEntryRoutingIntegrationTest {

    @Test
    fun notificationEntryAfterFirstFrameNavigatesToInbox() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val controller = AppEntryController()
            var nav: WorkbenchNavState? = null

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    EntryHost(controller = controller, onNavChange = { nav = it })
                }
            }
            waitForIdle()
            assertEquals(WorkbenchDestination.Home, nav?.destination)

            // The exact payload DesktopSystemNotificationService enqueues on a tray click.
            controller.open("thread://inbox", AppEntrySource.NOTIFICATION)
            waitForIdle()

            assertEquals(WorkbenchDestination.Inbox, nav?.destination)
            assertEquals(1, nav?.stackFor(WorkbenchDestination.Inbox)?.size)
            onNodeWithTag(INBOX_PAGE_TAG).assertExists()
        }

    @Test
    fun consumedLaunchEntryIsNotReplayedWhenTheHostIsRecreated() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val controller = AppEntryController()
            controller.open("thread://inbox", AppEntrySource.LAUNCH_ARG)
            var show by mutableStateOf(true)
            var nav: WorkbenchNavState? = null

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    if (show) {
                        EntryHost(controller = controller, onNavChange = { nav = it })
                    } else {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            waitForIdle()

            // A launch argument enqueued before the first composition is delivered once.
            assertEquals(WorkbenchDestination.Inbox, nav?.destination)
            onNodeWithTag(INBOX_PAGE_TAG).assertExists()

            runOnUiThread { show = false }
            waitForIdle()
            runOnUiThread { show = true }
            waitForIdle()

            // New collector, fresh default nav: the consumed entry must not come back.
            assertEquals(WorkbenchDestination.Home, nav?.destination)
            onNodeWithTag(INBOX_PAGE_TAG).assertDoesNotExist()
        }

    @Test
    fun disposedHostStopsConsumingEntries() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val controller = AppEntryController()
        var show by mutableStateOf(true)
        var nav: WorkbenchNavState? = null

        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                if (show) {
                    EntryHost(controller = controller, onNavChange = { nav = it })
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        waitForIdle()
        assertEquals(WorkbenchDestination.Home, nav?.destination)

        runOnUiThread { show = false }
        waitForIdle()

        controller.open("thread://library", AppEntrySource.NOTIFICATION)
        waitForIdle()

        assertEquals(WorkbenchDestination.Home, nav?.destination)
        onNodeWithTag(LIBRARY_PAGE_TAG).assertDoesNotExist()

        // Still queued: the disposed collector never consumed it.
        val queued = withTimeout(2_000) { controller.entries.first() }
        assertEquals("thread://library", queued.url)
    }

    @Test
    fun aSocialDeepLinkOpensTheRealTimelineInsideTheFeedDestination() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val controller = AppEntryController()
            var nav: WorkbenchNavState? = null
            val dependencies = RecordingSocialDependencies()

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    EntryHost(
                        controller = controller,
                        social = dependencies,
                        onNavChange = { nav = it },
                    )
                }
            }
            waitForIdle()

            // The exact payload a `thread://social` link or notification click carries.
            controller.open("thread://social", AppEntrySource.NOTIFICATION)
            waitForIdle()

            assertEquals(WorkbenchDestination.Feed, nav?.destination)
            assertEquals(WorkbenchRoutes.social.key, nav?.topRoute?.key)
            onNodeWithTag(SOCIAL_PAGE_TAG).assertExists()
            // Timeline header in the list pane + the reading-pane placeholder.
            onAllNodesWithText("社交")[0].assertExists()
            onAllNodesWithText("第一条真实动态")[0].assertExists()
            onAllNodesWithText("第二条真实动态")[0].assertExists()
        }

    @Test
    fun aSocialPostDeepLinkOpensThatPostsReadingRoute() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val controller = AppEntryController()
            var nav: WorkbenchNavState? = null
            val dependencies = RecordingSocialDependencies()

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    EntryHost(
                        controller = controller,
                        social = dependencies,
                        onNavChange = { nav = it },
                    )
                }
            }
            waitForIdle()

            controller.open("thread://social/mastodon/a", AppEntrySource.LAUNCH_ARG)
            waitForIdle()

            assertEquals(
                WorkbenchRoutes.socialPost("mastodon", "a").key,
                nav?.topRoute?.key,
            )
            onAllNodesWithText("第一条真实动态")[0].assertExists()
            // The store asked the repository for exactly that post.
            assertEquals(listOf("mastodon" to "a"), dependencies.detailRequests)
        }

    @Test
    fun theFeedSocialChipOpensTheTimelineAndARowOpensItsReadingRoute() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            var nav: WorkbenchNavState? = null
            val dependencies = RecordingSocialDependencies()
            val controller = AppEntryController()

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    EntryHost(
                        controller = controller,
                        social = dependencies,
                        onNavChange = { nav = it },
                    )
                }
            }
            waitForIdle()
            // Start the Feed destination the way a user would: its own root link.
            controller.open("thread://feed")
            waitForIdle()
            assertEquals(WorkbenchDestination.Feed, nav?.destination)

            onNodeWithText("社交").performClick()
            waitForIdle()

            assertEquals(WorkbenchDestination.Feed, nav?.destination)
            assertEquals(WorkbenchRoutes.social.key, nav?.topRoute?.key)
            onNodeWithTag(SOCIAL_PAGE_TAG).assertExists()

            onAllNodesWithText("第二条真实动态")[0].performClick()
            waitForIdle()

            // The row's canonical link travels with the route so the reading pane
            // can offer 打开原帖 even before the post is re-read.
            assertEquals(
                WorkbenchRoutes.socialPost("mastodon", "b", "https://social.example/@jia/b").key,
                nav?.topRoute?.key,
            )
            assertEquals(listOf("mastodon" to "b"), dependencies.detailRequests)
        }

    @Test
    fun aMalformedSocialLinkDoesNotNavigate() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val controller = AppEntryController()
            var nav: WorkbenchNavState? = null

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    EntryHost(controller = controller, onNavChange = { nav = it })
                }
            }
            waitForIdle()

            controller.open("thread://social/mastodon", AppEntrySource.NOTIFICATION)
            waitForIdle()

            // A source without a post id is reported, never guessed into a route.
            assertEquals(WorkbenchDestination.Home, nav?.destination)
            assertEquals(WorkbenchRoutes.Home, nav?.topRoute?.name)
        }

    @Test
    fun httpTopicResolvesToAThreadRouteAndUnresolvedOpensExternally() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val controller = AppEntryController()
            val links = MutableContentLinks(
                LinkResolution.Internal(
                    ContentReference(
                        kind = ContentReferenceKind.TOPIC,
                        id = "42",
                        sourceId = "tieba",
                        canonicalUrl = "https://tieba.baidu.com/p/42",
                    ),
                    availableOffline = true,
                ),
            )
            var openedExternally: String? = null
            var nav: WorkbenchNavState? = null

            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    EntryHost(
                        controller = controller,
                        contentLinks = links,
                        onOpenExternal = { openedExternally = it },
                        onNavChange = { nav = it },
                    )
                }
            }
            waitForIdle()

            controller.open("https://tieba.baidu.com/p/42")
            waitForIdle()

            assertEquals(WorkbenchDestination.Channels, nav?.destination)
            assertEquals(WorkbenchRoutes.thread("tieba", "42").key, nav?.topRoute?.key)
            assertEquals("tieba", nav?.sourceId)
            assertNull(openedExternally)

            links.resolution = LinkResolution.External("https://example.com/unrelated")
            controller.open("https://example.com/unrelated")
            waitForIdle()

            assertEquals("https://example.com/unrelated", openedExternally)
            // A link that does not resolve to local content never navigates.
            assertEquals(WorkbenchRoutes.thread("tieba", "42").key, nav?.topRoute?.key)
        }
}

@Composable
private fun EntryHost(
    controller: AppEntryController,
    contentLinks: ContentLinkRepository? = null,
    onOpenExternal: ((String) -> Unit)? = null,
    onNavChange: ((WorkbenchNavState) -> Unit)? = null,
    social: SocialDependenciesV2 = SocialDependenciesV2.Empty,
) {
    ThreadV2ShellHost(
        homeState = testHomeState(),
        sources = entrySources,
        feedDependencies = EntryFeedDependencies,
        threadDependencies = EntryThreadDependencies,
        libraryDependencies = EmptyLibraryPortV2,
        inboxDependencies = EmptyInboxPortV2,
        socialDependencies = social,
        appEntryController = controller,
        contentLinks = contentLinks,
        onOpenExternal = onOpenExternal,
        onNavChange = onNavChange,
    )
}

private class MutableContentLinks(
    @Volatile var resolution: LinkResolution,
) : ContentLinkRepository {
    override suspend fun resolveUrl(url: String): LinkResolution = resolution

    override suspend fun resolveReference(reference: ContentReference): LinkResolution = resolution
}

private val entrySources = listOf(
    ThreadV2Source(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
    ),
)

private val EntryFeedDependencies: FeedDependenciesV2 = object : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private val EntryThreadDependencies: ThreadDependenciesV2 = object : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this routing test"))
}

/**
 * A real social port over two stored posts. Only the read paths the entry routes
 * need are exercised; the detail request is recorded so the test can prove the
 * route's ids reached the repository layer.
 */
private class RecordingSocialDependencies : SocialDependenciesV2 {
    val detailRequests = mutableListOf<Pair<String, String>>()

    private val sources = listOf(SocialSourceV2("mastodon", "Mastodon 实例"))

    private val posts = listOf(
        entrySocialPost(id = "a", body = "<p>第一条真实动态</p>"),
        entrySocialPost(id = "b", body = "<p>第二条真实动态</p>"),
    )

    override suspend fun sources(): List<SocialSourceV2> = sources

    override suspend fun sourceAccounts(): List<ai.saniou.thread.v2.social.SocialSourceAccountV2> =
        sources.map {
            ai.saniou.thread.v2.social.SocialSourceAccountV2(
                id = it.id,
                name = it.name,
                baseUrl = "https://${it.id}.example",
                enabled = true,
            )
        }

    override suspend fun saveSource(
        draft: ai.saniou.thread.v2.social.SocialSourceDraftV2,
    ): Result<ai.saniou.thread.v2.social.SocialSourceAccountV2> = Result.failure(
        UnsupportedOperationException("社交来源管理未接入"),
    )

    override suspend fun setSourceEnabled(id: String, enabled: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("社交来源管理未接入"))

    override suspend fun removeSource(id: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("社交来源管理未接入"))

    override suspend fun load(query: ai.saniou.thread.v2.social.SocialQueryV2): Result<ai.saniou.thread.v2.social.SocialPageDataV2> =
        Result.success(ai.saniou.thread.v2.social.SocialPageDataV2(items = posts))

    override suspend fun sync(
        query: ai.saniou.thread.v2.social.SocialQueryV2,
        older: Boolean,
    ): Result<ai.saniou.thread.v2.social.SocialSyncResultV2> = Result.success(
        ai.saniou.thread.v2.social.SocialSyncResultV2(
            page = ai.saniou.thread.v2.social.SocialPageDataV2(items = posts),
            refreshedSourceIds = setOf("mastodon"),
        ),
    )

    override suspend fun interact(
        item: SocialPostV2,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPostV2> = Result.success(item)

    override suspend fun detail(
        sourceId: String,
        postId: String,
    ): Result<ai.saniou.thread.v2.social.SocialDetailDataV2?> {
        detailRequests += sourceId to postId
        val post = posts.firstOrNull { it.post.id == postId }
        return Result.success(
            post?.let { ai.saniou.thread.v2.social.SocialDetailDataV2(post = it, parents = emptyList()) },
        )
    }

    override suspend fun loadConversation(
        sourceId: String,
        postId: String,
    ): Result<List<SocialPostV2>> = Result.failure(UnsupportedOperationException("会话读取未接入"))

    override suspend fun reply(
        item: SocialPostV2,
        body: String,
        contentWarning: String?,
    ): Result<SocialPostV2> = Result.failure(UnsupportedOperationException("回复未接入"))
}

private fun entrySocialPost(id: String, body: String): SocialPostV2 {
    val now = 1_700_100_000_000L
    return socialPostV2(
        post = SocialPost(
            id = id,
            sourceId = "mastodon",
            author = SocialIdentity(
                id = "author-1",
                displayName = "岛民甲",
                handle = "@jia@social.example",
            ),
            body = body,
            createdAtEpochMillis = now - 60_000L,
            interactionCounts = mapOf(SocialInteraction.LIKE to 3),
            permittedInteractions = setOf(SocialInteraction.LIKE),
            canonicalUrl = "https://social.example/@jia/$id",
        ),
        sourceName = "Mastodon 实例",
        nowMs = now,
    )
}
