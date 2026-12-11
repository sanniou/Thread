package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad
import ai.saniou.coreui.design.primitives.ThreadAvatarInitialsTestTag
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.channels.ChannelTopicRow
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.wiring.toChannelTopic
import ai.saniou.thread.feature.wiring.toFeedItem
import ai.saniou.thread.ui.pages.feed.ThreadFeedRow
import ai.saniou.thread.ui.pages.library.HistoryLibraryRow
import ai.saniou.thread.ui.pages.search.SearchKind
import ai.saniou.thread.ui.pages.search.SearchResultRow
import ai.saniou.thread.ui.pages.search.SearchRow
import ai.saniou.thread.ui.pages.search.SearchTab
import ai.saniou.thread.ui.pages.search.SourceSearchConnector
import ai.saniou.thread.ui.pages.search.searchSource
import ai.saniou.thread.ui.pilot.WorkspaceInboxRepository
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import androidx.paging.PagingData

/**
 * G5a list surfaces: an A岛 (NMB) row shows the author hash, paints no initials disc, and never
 * prints the payload's 无名氏/无标题 sentinels. Tieba keeps its display name and its avatar.
 *
 * Covers the surfaces the reader/title fix did not reach: home list/rail, the feed row, the
 * channel topic list, search results and the library history row.
 */
@OptIn(ExperimentalTestApi::class)
class NmbListRowsPresentationTest {

    private val nmbCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsPagination = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    private fun nmbTopic(title: String = "无标题") = Topic(
        id = "1001",
        channelId = "4",
        channelName = "综合版1",
        title = title,
        content = "主楼正文",
        summary = null,
        author = Author(id = "po-hash", name = "无名氏", sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = 3,
        sourceId = "nmb",
        sourceName = "A岛",
        sourceUrl = "https://nmb.ai/thread/1001",
    )

    private fun tiebaTopic() = Topic(
        id = "2002",
        channelId = "dev",
        channelName = "开发",
        title = "贴吧标题",
        content = "正文",
        summary = null,
        author = Author(id = "uid-1", name = "吧友甲", sourceName = "tieba"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = 1,
        sourceId = "tieba",
        sourceName = "贴吧",
        sourceUrl = "https://tieba.baidu.com/p/2002",
    )

    private fun homeDependencies(
        capabilities: SourceCapabilities = nmbCapabilities,
        topic: Topic = nmbTopic(),
    ) = ThreadHomeDependencies(
            historyRepository = ParityHistoryRepository(emptyList()),
            inboxRepository = WorkspaceInboxRepository(),
            sourceRepository = ParitySourceRepository(
                recommendedTopics = listOf(topic),
                defaultHasMore = false,
            ),
            capabilitiesOf = { capabilities },
            onOpenDestination = {},
        )

    private fun ComposeUiTest.assertNoSentinelsAndNoDisc() {
        onAllNodesWithText("无名氏").assertCountEquals(0)
        onAllNodesWithText("无标题").assertCountEquals(0)
        onAllNodesWithTag(ThreadAvatarInitialsTestTag).assertCountEquals(0)
        // The channel/feed primitives paint a letter, not a tagged disc; neither may appear.
        onAllNodesWithText("PO").assertCountEquals(0)
    }

    @Test
    fun homeListsTheHashWithoutADiscOrSentinel() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadHomePage(dependencies = homeDependencies())
            }
        }
        waitForIdle()

        // The row meta names the author because the portrait slot is empty.
        onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
        // A title-less NMB topic lists its body instead of a placeholder.
        onAllNodesWithText("主楼正文").onFirst().assertExists()
        assertNoSentinelsAndNoDisc()
    }

    @Test
    fun homeTitleAndBodyLessNmbRowOmitsTheTitleLine() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(
                        dependencies = homeDependencies(
                            topic = nmbTopic().copy(content = "", summary = ""),
                        ),
                    )
                }
            }
            waitForIdle()

            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
            onAllNodesWithText("").assertCountEquals(0)
        }

    @Test
    fun homeKeepsTiebaNamesAndAvatars() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val sources = ParitySourceRepository(
            recommendedTopics = listOf(tiebaTopic()),
            defaultHasMore = false,
        )
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadHomePage(
                    dependencies = ThreadHomeDependencies(
                        historyRepository = ParityHistoryRepository(emptyList()),
                        inboxRepository = WorkspaceInboxRepository(),
                        sourceRepository = sources,
                        capabilitiesOf = { PreviewTiebaCapabilities },
                        onOpenDestination = {},
                    ),
                )
            }
        }
        waitForIdle()

        onAllNodesWithText("贴吧标题").onFirst().assertExists()
        // The avatar disc still paints the author's first character for a portrait source.
        onAllNodesWithText("吧").onFirst().assertExists()
    }

    @Test
    fun feedRowNamesTheHashAndKeepsTheSlot() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadFeedRow(
                    item = nmbTopic().toFeedItem(nowMs = 0, capabilities = nmbCapabilities),
                    selected = false,
                    focused = false,
                    onClick = {},
                )
            }
        }
        waitForIdle()

        onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
        onAllNodesWithText("主楼正文").onFirst().assertExists()
        assertNoSentinelsAndNoDisc()
    }

    @Test
    fun aTitleLessNmbFeedRowUsesOnePlainBodyLineAndNoPlaceholder() =
        runDesktopComposeUiTest(width = 960, height = 640) {
            val topic = nmbTopic().copy(
                content = "第一行\n第二行 **粗体**",
                summary = null,
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadFeedRow(
                        item = topic.toFeedItem(nowMs = 0, capabilities = nmbCapabilities),
                        selected = false,
                        focused = false,
                        onClick = {},
                    )
                }
            }
            waitForIdle()

            onNodeWithText("第一行 第二行 粗体").assertExists()
            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
        }

    @Test
    fun aTitleAndBodyLessNmbFeedRowOmitsTheTitleLine() =
        runDesktopComposeUiTest(width = 960, height = 640) {
            val topic = nmbTopic().copy(content = "", summary = null)
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadFeedRow(
                        item = topic.toFeedItem(nowMs = 0, capabilities = nmbCapabilities),
                        selected = false,
                        focused = false,
                        onClick = {},
                    )
                }
            }
            waitForIdle()

            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
        }

    @Test
    fun channelRowNamesTheHashAndKeepsTheSlot() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ChannelTopicRow(
                    topic = nmbTopic().toChannelTopic(nowMs = 0, capabilities = nmbCapabilities),
                    state = ChannelState(),
                    onClick = {},
                )
            }
        }
        waitForIdle()

        onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
        onAllNodesWithText("主楼正文").onFirst().assertExists()
        assertNoSentinelsAndNoDisc()
    }

    @Test
    fun channelRowKeepsTiebaNameAndAvatar() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ChannelTopicRow(
                    topic = tiebaTopic().toChannelTopic(
                        nowMs = 0,
                        capabilities = PreviewTiebaCapabilities,
                    ),
                    state = ChannelState(),
                    onClick = {},
                )
            }
        }
        waitForIdle()

        onNodeWithText("贴吧标题").assertExists()
        // The disc paints an initial; the row still names the author in its meta.
        onAllNodesWithText("吧友甲", substring = true).onFirst().assertExists()
        onAllNodesWithText("吧").onFirst().assertExists()
    }

    @Test
    fun continueReadingGridNamesTheFallbackNotTheSentinel() =
        runDesktopComposeUiTest(width = 960, height = 640) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    CompositionLocalProvider(
                        LocalThreadRemoteImageLoad provides { _ ->
                            ThreadRemoteImageLoad(ThreadImagePhase.Loading) {}
                        },
                    ) {
                        ContinueReadingGrid(
                            items = listOf(nmbHistoryPost()),
                            capabilitiesOf = { nmbCapabilities },
                            onOpen = {},
                        )
                    }
                }
            }
            waitForIdle()

            // The stored title's 无标题 sentinel is normalised away; the tile shows the body.
            onNodeWithText("主楼正文").assertExists()
            onAllNodesWithText("无标题").assertCountEquals(0)
            onAllNodesWithText("无名氏").assertCountEquals(0)
        }

    @Test
    fun continueReadingGridKeepsARealTitle() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides { _ ->
                        ThreadRemoteImageLoad(ThreadImagePhase.Loading) {}
                    },
                ) {
                    ContinueReadingGrid(
                        items = listOf(
                            HistoryPost(
                                post = tiebaTopic().copy(
                                    images = listOf(
                                        Image(
                                            originalUrl = "https://example.com/t.jpg",
                                            thumbnailUrl = "https://example.com/t.jpg",
                                        ),
                                    ),
                                ),
                                accessTime = Instant.fromEpochMilliseconds(0),
                            ),
                        ),
                        capabilitiesOf = { PreviewTiebaCapabilities },
                        onOpen = {},
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithText("贴吧标题").assertExists()
        onAllNodesWithText("（无标题）").assertCountEquals(0)
    }

    private fun nmbHistoryPost() = HistoryPost(
        post = nmbTopic().copy(
            images = listOf(
                Image(
                    originalUrl = "https://example.com/nmb.jpg",
                    thumbnailUrl = "https://example.com/nmb.jpg",
                ),
            ),
        ),
        accessTime = Instant.fromEpochMilliseconds(0),
    )

    @Test
    fun searchRowNamesTheHashWithoutADiscOrSentinel() = runDesktopComposeUiTest(width = 960, height = 640) {
        val row = searchRow(nmbCapabilities, NmbSearchConnector)
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                SearchResultRow(row = row, onClick = {})
            }
        }
        waitForIdle()

        onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
        onAllNodesWithText("主楼正文").onFirst().assertExists()
        assertNoSentinelsAndNoDisc()
    }

    @Test
    fun searchRowKeepsTiebaNameAndAvatar() = runDesktopComposeUiTest(width = 960, height = 640) {
        val row = searchRow(PreviewTiebaCapabilities, TiebaSearchConnector)
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                SearchResultRow(row = row, onClick = {})
            }
        }
        waitForIdle()

        onNodeWithText("贴吧标题").assertExists()
        onAllNodesWithText("吧").onFirst().assertExists()
    }

    @Test
    fun libraryHistoryRowShowsTheHonestFallbackNotTheSentinel() =
        runDesktopComposeUiTest(width = 960, height = 640) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    HistoryLibraryRow(
                        item = HistoryPost(
                            post = nmbTopic(),
                            accessTime = Instant.fromEpochMilliseconds(0),
                        ),
                        capabilities = nmbCapabilities,
                        sourceLabel = { "A岛" },
                        nowMs = 0,
                        onClick = null,
                    )
                }
            }
            waitForIdle()

            onNodeWithText("主楼正文").assertExists()
            onAllNodesWithText("（无标题）").assertCountEquals(0)
            onAllNodesWithText("无标题").assertCountEquals(0)
            onAllNodesWithText("无名氏").assertCountEquals(0)
        }

    @Test
    fun libraryHistoryRowKeepsARealTitle() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                HistoryLibraryRow(
                    item = HistoryPost(
                        post = tiebaTopic(),
                        accessTime = Instant.fromEpochMilliseconds(0),
                    ),
                    capabilities = PreviewTiebaCapabilities,
                    sourceLabel = { "贴吧" },
                    nowMs = 0,
                    onClick = null,
                )
            }
        }
        waitForIdle()

        onNodeWithText("贴吧标题").assertExists()
        onAllNodesWithText("（无标题）").assertCountEquals(0)
    }

    private fun searchRow(capabilities: SourceCapabilities, connector: ForumSearchConnector): SearchRow =
        runBlocking {
            searchSource(
                entry = SourceSearchConnector("nmb", connector, capabilities),
                sourceName = "A岛",
                capabilities = capabilities,
                query = "线程",
                tab = SearchTab.Topics,
                nowMs = 0,
            ).getOrThrow().rows.single()
        }
}

/** A topic hit whose payload still carries the A岛 blank-field sentinels. */
private object NmbSearchConnector : ForumSearchConnector {
    override val sourceId: String = "nmb"

    override fun searchTopics(query: String): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<Comment>> = flowOf(PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        Result.success(ForumSearchResult())

    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = Result.success(
        SearchHitPage(
            topics = Page(
                items = listOf(
                    Topic(
                        id = "1001",
                        channelId = "4",
                        channelName = "综合版1",
                        title = "无标题",
                        content = "主楼正文",
                        summary = null,
                        author = Author(id = "po-hash", name = "无名氏", sourceName = "nmb"),
                        createdAt = Instant.fromEpochMilliseconds(0),
                        commentCount = 3,
                        sourceId = "nmb",
                        sourceName = "A岛",
                        sourceUrl = "https://nmb.ai/thread/1001",
                    ),
                ),
            ),
        ),
    )
}

/** A Tieba hit with a real title and display name. */
private object TiebaSearchConnector : ForumSearchConnector {
    override val sourceId: String = "tieba"

    override fun searchTopics(query: String): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<Comment>> = flowOf(PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        Result.success(ForumSearchResult())

    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = Result.success(
        SearchHitPage(
            topics = Page(
                items = listOf(
                    Topic(
                        id = "2002",
                        channelId = "dev",
                        channelName = "开发",
                        title = "贴吧标题",
                        content = "正文",
                        summary = null,
                        author = Author(id = "uid-1", name = "吧友甲", sourceName = "tieba"),
                        createdAt = Instant.fromEpochMilliseconds(0),
                        commentCount = 1,
                        sourceId = "tieba",
                        sourceName = "贴吧",
                        sourceUrl = "https://tieba.baidu.com/p/2002",
                    ),
                ),
            ),
        ),
    )
}
