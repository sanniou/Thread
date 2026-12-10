package ai.saniou.thread.ui.pages.search

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.ForumSearchConnector
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.flowOf

/**
 * The search tabs show the *real* per-tab counts of the current result set.
 *
 * Two rules are under test, and both are about not inventing numbers:
 *  1. when the answer carries counts, each tab prints its own (`全部 6`, `帖子 2`, …);
 *  2. when it does not (a filtered request only enumerates one kind, and a source that
 *     failed cannot be counted), the tab keeps its bare label instead of printing `0`.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadSearchTabCountTest {

    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private fun topic(id: String) = Topic(
        id = id,
        channelId = "c1",
        channelName = "综合版",
        title = "主题 $id",
        content = "正文 $id",
        summary = null,
        author = Author(id = "a$id", name = "作者$id", avatar = null),
        createdAt = now,
        commentCount = 1,
        agreeCount = 0,
        sourceId = "discourse",
        sourceName = "Discourse",
        sourceUrl = "https://forum.example.com",
    )

    private fun comment(id: String) = Comment(
        id = id,
        topicId = "t1",
        author = Author(id = "c$id", name = "回复者$id", avatar = null),
        createdAt = now,
        title = null,
        content = "回复 $id",
        isAdmin = false,
        floor = 2,
        agreeCount = 0,
    )

    private fun user(id: String) = Author(id = id, name = "用户$id", avatar = null)

    private fun channel(id: String) = Channel(
        id = id,
        name = "板块$id",
        displayName = "板块$id",
        description = "板块简介 $id",
        descriptionText = null,
        groupId = "g1",
        groupName = "综合",
        sourceName = "Discourse",
        sort = null,
        topicCount = 1,
        postCount = 1,
        autoDelete = null,
    )

    /** A source that answers the rich route with every group, like a real 全部 search. */
    private inner class RichConnector(
        override val sourceId: String = "discourse",
        private val topics: List<Topic> = listOf(topic("t1"), topic("t2")),
        private val posts: List<Comment> = listOf(comment("p1")),
        private val users: List<Author> = listOf(user("u1"), user("u2")),
        private val channels: List<Channel> = listOf(channel("c1")),
        private val tags: List<String> = emptyList(),
    ) : ForumSearchConnector {
        /** The last server-side scope the page asked for; TAG is the 标签 tab. */
        var lastFilter: SearchTypeFilter? = null

        override fun searchTopics(query: String) = flowOf(androidx.paging.PagingData.empty<Topic>())
        override fun searchComments(query: String) = flowOf(androidx.paging.PagingData.empty<Comment>())

        override suspend fun searchPage(
            query: String,
            spec: ai.saniou.thread.domain.model.search.SearchSpec,
            request: PageRequest,
        ): Result<SearchHitPage> {
            lastFilter = spec.typeFilter
            return Result.success(
                SearchHitPage(
                    topics = Page(items = topics),
                    posts = posts,
                    users = users,
                    channels = channels,
                    tags = tags,
                ),
            )
        }
    }

    /** A source that has no rich route: the page falls back to the grouped request. */
    private inner class GroupedConnector(
        override val sourceId: String = "nmb",
        private val topics: List<Topic> = listOf(topic("n1")),
    ) : ForumSearchConnector {
        override fun searchTopics(query: String) = flowOf(androidx.paging.PagingData.empty<Topic>())
        override fun searchComments(query: String) = flowOf(androidx.paging.PagingData.empty<Comment>())

        override suspend fun search(
            request: ForumSearchRequest,
        ): Result<ForumSearchResult> = Result.success(
            ForumSearchResult(
                topics = topics,
                posts = emptyList(),
                users = emptyList(),
                categories = emptyList(),
                tags = emptyList(),
            ),
        )
    }

    private fun countOf(tab: SearchTab, hits: List<SourceHits>): Int? {
        val everyAnswerCarriesIt = hits.all { it.counts.containsKey(tab) }
        if (hits.isEmpty() || !everyAnswerCarriesIt) return null
        return hits.sumOf { it.counts.getValue(tab) }
    }

    @Test
    fun anUnfilteredAnswerCountsEveryTab() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSearchPage(
                    dependencies = ThreadSearchDependencies(
                        connectors = listOf(SourceSearchConnector("discourse", RichConnector())),
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        waitForIdle()

        onNode(hasSetTextAction()).performTextInput("邮件")
        onNodeWithContentDescription("搜索").performClick()
        waitForIdle()

        // 2 topics + 1 reply + 2 users + 1 channel = 6, and each tab shows its own share.
        onNodeWithText("全部 6").assertExists()
        onNodeWithText("帖子 2").assertExists()
        onNodeWithText("用户 2").assertExists()
        onNodeWithText("板块 1").assertExists()
    }

    @Test
    fun aSourceWithoutARichRouteStillCountsTheGroupedAnswer() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadSearchPage(
                        dependencies = ThreadSearchDependencies(
                            connectors = listOf(SourceSearchConnector("nmb", GroupedConnector())),
                        ),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            waitForIdle()

            onNode(hasSetTextAction()).performTextInput("邮件")
            onNodeWithContentDescription("搜索").performClick()
            waitForIdle()

            onNodeWithText("全部 1").assertExists()
            onNodeWithText("帖子 1").assertExists()
        }

    @Test
    fun theTagsTabIsTheFifthTabAndAsksTheSourceForTagScope() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val connector = RichConnector(tags = listOf("邮件", "工具"))
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadSearchPage(
                        dependencies = ThreadSearchDependencies(
                            connectors = listOf(SourceSearchConnector("discourse", connector)),
                        ),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            waitForIdle()

            onNode(hasSetTextAction()).performTextInput("邮件")
            onNodeWithContentDescription("搜索").performClick()
            waitForIdle()

            // 2 topics + 1 reply + 2 users + 1 channel + 2 tags = 8, all from one answer.
            onNodeWithText("全部 8").assertExists()
            onNodeWithText("标签 2").assertExists()

            onNode(hasText("标签 2") and hasClickAction()).performClick()
            waitForIdle()

            assertEquals(SearchTypeFilter.TAG, connector.lastFilter)
            onNodeWithText("#邮件").assertExists()
            onNodeWithText("#工具").assertExists()
        }

    @Test
    fun twoSourcesAddUpAndASilentOneLeavesTheTabUncounted() {
        val one = SourceHits(rows = emptyList(), counts = mapOf(SearchTab.Topics to 2))
        val two = SourceHits(rows = emptyList(), counts = mapOf(SearchTab.Topics to 3))
        assertEquals(5, countOf(SearchTab.Topics, listOf(one, two)))

        // A source that could not be asked does not silently shrink the number.
        val silent = SourceHits(rows = emptyList(), counts = emptyMap())
        assertEquals(null, countOf(SearchTab.Topics, listOf(one, silent)))
    }

    @Test
    fun aFilteredTabKeepsItsBareLabelWhenOnlyItsOwnKindWasEnumerated() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadSearchPage(
                        dependencies = ThreadSearchDependencies(
                            connectors = listOf(SourceSearchConnector("discourse", RichConnector())),
                        ),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            waitForIdle()

            onNode(hasSetTextAction()).performTextInput("邮件")
            onNodeWithContentDescription("搜索").performClick()
            waitForIdle()
            // Switch to 帖子: that request enumerates topics only, so the other tabs must
            // lose their counts rather than print the stale 全部 answer's numbers.
            onNode(hasText("帖子 2") and hasClickAction()).performClick()
            waitForIdle()

            onNodeWithText("帖子 2").assertExists()
            onNodeWithText("全部 6").assertDoesNotExist()
            onNodeWithText("用户 2").assertDoesNotExist()
        }
}
