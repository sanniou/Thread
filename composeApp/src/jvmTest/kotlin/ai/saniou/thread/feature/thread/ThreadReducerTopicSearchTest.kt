package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 话题内搜索：提交绑定关键词、翻页只传令牌、旧查询的结果被丢弃、清空回到楼层流、
 * 点击命中复用既有跳楼路径。没有 `supportsTopicSearch` 的来源不产生任何请求。
 */
class ThreadReducerTopicSearchTest {

    private fun discourse(
        search: TopicSearchState = TopicSearchState(),
        viewMode: ThreadViewMode = ThreadViewMode.Flat,
    ): ThreadState = ThreadState(
        header = previewHeader(PreviewDiscourseCapabilities),
        dialect = threadDialect(PreviewDiscourseCapabilities),
        posts = previewPosts(),
        phase = ThreadPhase.Ready,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT),
        viewMode = viewMode,
        topicSearch = search,
    )

    private fun hit(floor: Long, id: String = "p$floor", author: String? = "bob") =
        TopicSearchHitV2(
            postNumber = floor,
            postId = id,
            blurb = "第 $floor 楼命中",
            authorName = author,
        )

    @Test
    fun anUnsupportedSourceIgnoresSubmitAndRendersNoEffect() {
        val tieba = ThreadState(
            header = previewHeader(PreviewTiebaCapabilities),
            dialect = threadDialect(PreviewTiebaCapabilities),
            posts = previewPosts(),
            phase = ThreadPhase.Ready,
            topicSearch = TopicSearchState(query = "宽"),
        )

        val reduction = ThreadReducer.reduce(tieba, ThreadEvent.SubmitTopicSearch)

        assertNull(reduction.state.topicSearch.shownTerm)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aBlankTermShowsAnErrorInsteadOfSearchingTheWholeSite() {
        val state = discourse(search = TopicSearchState(query = "   "))

        val reduction = ThreadReducer.reduce(state, ThreadEvent.SubmitTopicSearch)

        assertEquals("请输入搜索词", reduction.state.topicSearch.error)
        assertNull(reduction.state.topicSearch.shownTerm)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun submittingBindsTheTermAndRequestsOnlyThisTopic() {
        val state = discourse(search = TopicSearchState(query = " 阅读宽度 "))

        val reduction = ThreadReducer.reduce(state, ThreadEvent.SubmitTopicSearch)

        val search = reduction.state.topicSearch
        assertEquals("阅读宽度", search.shownTerm)
        assertTrue(search.active)
        assertTrue(search.loading)
        val effect = reduction.effects.filterIsInstance<ThreadEffect.SearchInTopic>().single()
        assertEquals("1001", effect.topicId)
        assertEquals("阅读宽度", effect.term)
        assertNull(effect.token)
        assertFalse(effect.append)
    }

    @Test
    fun aLoadedPageReplacesHitsAndKeepsTheOpaqueNextToken() {
        val submitted = ThreadReducer.reduce(
            discourse(search = TopicSearchState(query = "阅读")),
            ThreadEvent.SubmitTopicSearch,
        ).state

        val loaded = ThreadReducer.reduce(
            submitted,
            ThreadEvent.TopicSearchLoaded(
                term = "阅读",
                page = TopicSearchPage(
                    hits = listOf(hit(2), hit(3)),
                    nextToken = PageToken("search-page-two"),
                ),
            ),
        )

        assertEquals(listOf("p2", "p3"), loaded.state.topicSearch.hits.map { it.postId })
        assertEquals(PageToken("search-page-two"), loaded.state.topicSearch.nextToken)
        assertFalse(loaded.state.topicSearch.loading)

        val more = ThreadReducer.reduce(loaded.state, ThreadEvent.LoadMoreTopicSearchHits)
        val effect = more.effects.filterIsInstance<ThreadEffect.SearchInTopic>().single()
        assertEquals(PageToken("search-page-two"), effect.token)
        assertTrue(effect.append)

        val appended = ThreadReducer.reduce(
            more.state,
            ThreadEvent.TopicSearchLoaded(
                term = "阅读",
                page = TopicSearchPage(hits = listOf(hit(4))),
                append = true,
            ),
        )
        assertEquals(listOf("p2", "p3", "p4"), appended.state.topicSearch.hits.map { it.postId })
        assertNull(appended.state.topicSearch.nextToken)
    }

    @Test
    fun aStaleResultForAnOlderTermIsDropped() {
        val submitted = ThreadReducer.reduce(
            discourse(search = TopicSearchState(query = "新词")),
            ThreadEvent.SubmitTopicSearch,
        ).state

        val stale = ThreadReducer.reduce(
            submitted,
            ThreadEvent.TopicSearchLoaded(
                term = "旧词",
                page = TopicSearchPage(hits = listOf(hit(9))),
            ),
        )

        assertTrue(stale.state.topicSearch.hits.isEmpty())
        assertTrue(stale.state.topicSearch.loading, "the current query is still in flight")
        assertEquals("新词", stale.state.topicSearch.shownTerm)
    }

    @Test
    fun clearingReturnsToTheFlatStreamAndIgnoresLateResults() {
        val active = ThreadReducer.reduce(
            discourse(search = TopicSearchState(query = "阅读")),
            ThreadEvent.SubmitTopicSearch,
        ).state

        val cleared = ThreadReducer.reduce(active, ThreadEvent.ClearTopicSearch)

        assertFalse(cleared.state.topicSearch.active)
        assertEquals("", cleared.state.topicSearch.query)
        assertTrue(cleared.state.topicSearch.hits.isEmpty())

        val late = ThreadReducer.reduce(
            cleared.state,
            ThreadEvent.TopicSearchLoaded("阅读", TopicSearchPage(hits = listOf(hit(2)))),
        )
        assertFalse(late.state.topicSearch.active)
        assertTrue(late.state.topicSearch.hits.isEmpty())
    }

    @Test
    fun tappingAHitReturnsToFlatAndReusesTheFloorJump() {
        val hit = hit(99)
        val state = discourse(
            search = TopicSearchState(
                query = "阅读",
                submittedTerm = "阅读",
                hits = listOf(hit),
            ),
            viewMode = ThreadViewMode.Tree,
        )

        val reduction = ThreadReducer.reduce(state, ThreadEvent.OpenTopicSearchHit(hit))

        assertEquals(ThreadViewMode.Flat, reduction.state.viewMode)
        assertFalse(reduction.state.topicSearch.active)
        assertTrue(reduction.state.topicSearch.hits.isEmpty())
        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(ThreadPageLoad.Jump, load.mode)
        val jump = assertNotNull(load.request.jump)
        assertEquals(JumpTarget.POST_NUMBER, jump.target)
        assertEquals(99L, jump.value)
    }

    @Test
    fun aFailedPageKeepsTheResultPageAndShowsTheServersMessage() {
        val active = ThreadReducer.reduce(
            discourse(search = TopicSearchState(query = "阅读")),
            ThreadEvent.SubmitTopicSearch,
        ).state

        val failed = ThreadReducer.reduce(
            active,
            ThreadEvent.TopicSearchFailed("阅读", "服务器限流"),
        )

        assertTrue(failed.state.topicSearch.active)
        assertEquals("服务器限流", failed.state.topicSearch.error)
        assertFalse(failed.state.topicSearch.loading)
    }
}