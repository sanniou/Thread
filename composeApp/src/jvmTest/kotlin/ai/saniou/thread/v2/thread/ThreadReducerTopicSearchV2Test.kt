package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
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
class ThreadReducerTopicSearchV2Test {

    private fun discourse(
        search: TopicSearchStateV2 = TopicSearchStateV2(),
        viewMode: ThreadViewModeV2 = ThreadViewModeV2.Flat,
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(PreviewDiscourseCapabilities),
        dialect = threadDialectV2(PreviewDiscourseCapabilities),
        posts = previewPosts(),
        phase = ThreadPhaseV2.Ready,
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
        val tieba = ThreadStateV2(
            header = previewHeader(PreviewTiebaCapabilities),
            dialect = threadDialectV2(PreviewTiebaCapabilities),
            posts = previewPosts(),
            phase = ThreadPhaseV2.Ready,
            topicSearch = TopicSearchStateV2(query = "宽"),
        )

        val reduction = ThreadReducerV2.reduce(tieba, ThreadEventV2.SubmitTopicSearch)

        assertNull(reduction.state.topicSearch.shownTerm)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aBlankTermShowsAnErrorInsteadOfSearchingTheWholeSite() {
        val state = discourse(search = TopicSearchStateV2(query = "   "))

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SubmitTopicSearch)

        assertEquals("请输入搜索词", reduction.state.topicSearch.error)
        assertNull(reduction.state.topicSearch.shownTerm)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun submittingBindsTheTermAndRequestsOnlyThisTopic() {
        val state = discourse(search = TopicSearchStateV2(query = " 阅读宽度 "))

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SubmitTopicSearch)

        val search = reduction.state.topicSearch
        assertEquals("阅读宽度", search.shownTerm)
        assertTrue(search.active)
        assertTrue(search.loading)
        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.SearchInTopic>().single()
        assertEquals("1001", effect.topicId)
        assertEquals("阅读宽度", effect.term)
        assertNull(effect.token)
        assertFalse(effect.append)
    }

    @Test
    fun aLoadedPageReplacesHitsAndKeepsTheOpaqueNextToken() {
        val submitted = ThreadReducerV2.reduce(
            discourse(search = TopicSearchStateV2(query = "阅读")),
            ThreadEventV2.SubmitTopicSearch,
        ).state

        val loaded = ThreadReducerV2.reduce(
            submitted,
            ThreadEventV2.TopicSearchLoaded(
                term = "阅读",
                page = TopicSearchPageV2(
                    hits = listOf(hit(2), hit(3)),
                    nextToken = PageToken("search-page-two"),
                ),
            ),
        )

        assertEquals(listOf("p2", "p3"), loaded.state.topicSearch.hits.map { it.postId })
        assertEquals(PageToken("search-page-two"), loaded.state.topicSearch.nextToken)
        assertFalse(loaded.state.topicSearch.loading)

        val more = ThreadReducerV2.reduce(loaded.state, ThreadEventV2.LoadMoreTopicSearchHits)
        val effect = more.effects.filterIsInstance<ThreadEffectV2.SearchInTopic>().single()
        assertEquals(PageToken("search-page-two"), effect.token)
        assertTrue(effect.append)

        val appended = ThreadReducerV2.reduce(
            more.state,
            ThreadEventV2.TopicSearchLoaded(
                term = "阅读",
                page = TopicSearchPageV2(hits = listOf(hit(4))),
                append = true,
            ),
        )
        assertEquals(listOf("p2", "p3", "p4"), appended.state.topicSearch.hits.map { it.postId })
        assertNull(appended.state.topicSearch.nextToken)
    }

    @Test
    fun aStaleResultForAnOlderTermIsDropped() {
        val submitted = ThreadReducerV2.reduce(
            discourse(search = TopicSearchStateV2(query = "新词")),
            ThreadEventV2.SubmitTopicSearch,
        ).state

        val stale = ThreadReducerV2.reduce(
            submitted,
            ThreadEventV2.TopicSearchLoaded(
                term = "旧词",
                page = TopicSearchPageV2(hits = listOf(hit(9))),
            ),
        )

        assertTrue(stale.state.topicSearch.hits.isEmpty())
        assertTrue(stale.state.topicSearch.loading, "the current query is still in flight")
        assertEquals("新词", stale.state.topicSearch.shownTerm)
    }

    @Test
    fun clearingReturnsToTheFlatStreamAndIgnoresLateResults() {
        val active = ThreadReducerV2.reduce(
            discourse(search = TopicSearchStateV2(query = "阅读")),
            ThreadEventV2.SubmitTopicSearch,
        ).state

        val cleared = ThreadReducerV2.reduce(active, ThreadEventV2.ClearTopicSearch)

        assertFalse(cleared.state.topicSearch.active)
        assertEquals("", cleared.state.topicSearch.query)
        assertTrue(cleared.state.topicSearch.hits.isEmpty())

        val late = ThreadReducerV2.reduce(
            cleared.state,
            ThreadEventV2.TopicSearchLoaded("阅读", TopicSearchPageV2(hits = listOf(hit(2)))),
        )
        assertFalse(late.state.topicSearch.active)
        assertTrue(late.state.topicSearch.hits.isEmpty())
    }

    @Test
    fun tappingAHitReturnsToFlatAndReusesTheFloorJump() {
        val hit = hit(99)
        val state = discourse(
            search = TopicSearchStateV2(
                query = "阅读",
                submittedTerm = "阅读",
                hits = listOf(hit),
            ),
            viewMode = ThreadViewModeV2.Tree,
        )

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.OpenTopicSearchHit(hit))

        assertEquals(ThreadViewModeV2.Flat, reduction.state.viewMode)
        assertFalse(reduction.state.topicSearch.active)
        assertTrue(reduction.state.topicSearch.hits.isEmpty())
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Jump, load.mode)
        val jump = assertNotNull(load.request.jump)
        assertEquals(JumpTarget.POST_NUMBER, jump.target)
        assertEquals(99L, jump.value)
    }

    @Test
    fun aFailedPageKeepsTheResultPageAndShowsTheServersMessage() {
        val active = ThreadReducerV2.reduce(
            discourse(search = TopicSearchStateV2(query = "阅读")),
            ThreadEventV2.SubmitTopicSearch,
        ).state

        val failed = ThreadReducerV2.reduce(
            active,
            ThreadEventV2.TopicSearchFailed("阅读", "服务器限流"),
        )

        assertTrue(failed.state.topicSearch.active)
        assertEquals("服务器限流", failed.state.topicSearch.error)
        assertFalse(failed.state.topicSearch.loading)
    }
}