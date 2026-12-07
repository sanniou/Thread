package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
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
 * 平铺/树形 模式与嵌套节点分页的纯 reducer 转移。
 *
 * 每个断言针对一条产品规则：能力缺失时切换是空操作、根/子回复分页只传令牌、折叠丢弃
 * 整棵子树、失败只影响发起请求的节点、`childCount == null` 不能被当成 0。
 */
class ThreadReducerTreeV2Test {

    private fun discourse(
        roots: List<NestedNodeV2> = emptyList(),
        tree: NestedTreeStateV2 = NestedTreeStateV2(roots = roots),
        nextToken: PageToken? = null,
        hasNext: Boolean = false,
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(PreviewDiscourseCapabilities),
        dialect = threadDialectV2(PreviewDiscourseCapabilities),
        posts = previewPosts(),
        phase = ThreadPhaseV2.Ready,
        nextToken = nextToken,
        hasNext = hasNext,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT),
        viewMode = ThreadViewModeV2.Tree,
        nestedTree = tree,
    )

    private fun node(
        postId: String,
        postNumber: Long,
        childCount: Int? = null,
        parent: Long? = 1,
    ) = NestedNodeV2(
        postId = postId,
        postNumber = postNumber,
        depth = if (parent == null) 0 else 1,
        authorName = "user-$postId",
        timeLabel = "1 小时前",
        body = "节点 $postId",
        childCount = childCount,
        parentPostNumber = parent,
    )

    @Test
    fun switchingToTreeIsIgnoredWithoutTheCapability() {
        val tieba = ThreadStateV2(
            header = previewHeader(PreviewTiebaCapabilities),
            dialect = threadDialectV2(PreviewTiebaCapabilities),
            posts = previewPosts(),
            phase = ThreadPhaseV2.Ready,
        )

        val reduction = ThreadReducerV2.reduce(tieba, ThreadEventV2.SetViewMode(ThreadViewModeV2.Tree))

        assertEquals(ThreadViewModeV2.Flat, reduction.state.viewMode)
        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.dialect.supportsNestedTree)
    }

    @Test
    fun switchingToTreeClearsFlatPagingAndRequestsRoots() {
        val state = discourse(
            nextToken = PageToken("flat-next"),
            hasNext = true,
        ).copy(
            viewMode = ThreadViewModeV2.Flat,
            previousToken = PageToken("flat-previous"),
            pageErrors = listOf(ThreadPageErrorV2(2, "旧错误")),
            windowError = ThreadWindowErrorV2(earlier = true, message = "旧窗口错误"),
        )

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SetViewMode(ThreadViewModeV2.Tree))

        assertEquals(ThreadViewModeV2.Tree, reduction.state.viewMode)
        assertNull(reduction.state.nextToken)
        assertNull(reduction.state.previousToken)
        assertFalse(reduction.state.hasNext)
        assertFalse(reduction.state.hasPrevious)
        assertTrue(reduction.state.pageErrors.isEmpty())
        assertNull(reduction.state.windowError)
        assertTrue(reduction.state.nestedTree.loading)
        assertEquals(ThreadViewModeV2.Tree, reduction.state.viewMode)

        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedRoots>().single()
        assertEquals("1001", effect.topicId)
        assertEquals("old", effect.sort)
        assertNull(effect.token)
        assertFalse(effect.append)
    }

    @Test
    fun switchingBackToFlatRequestsAFreshFirstPage() {
        val treeState = ThreadReducerV2.reduce(
            discourse().copy(viewMode = ThreadViewModeV2.Flat),
            ThreadEventV2.SetViewMode(ThreadViewModeV2.Tree),
        ).state

        val reduction = ThreadReducerV2.reduce(
            treeState,
            ThreadEventV2.SetViewMode(ThreadViewModeV2.Flat),
        )

        assertEquals(ThreadViewModeV2.Flat, reduction.state.viewMode)
        assertEquals(ThreadPageLoadV2.Refresh, reduction.state.loadingPage)
        assertFalse(reduction.state.nestedTree.loading)
        assertTrue(reduction.effects.any { it is ThreadEffectV2.CancelNestedLoads })
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Refresh, load.mode)
        assertNull(load.request.token)
    }

    @Test
    fun expandingANodeAsksForDirectChildrenWithDepthOne() {
        val state = discourse(
            roots = listOf(node("n1", 2, childCount = 3), node("n2", 3, childCount = null)),
        )

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.ExpandNestedNode("n1"))

        assertTrue("n1" in reduction.state.nestedTree.expanded)
        val entry = reduction.state.nestedTree.children.getValue("n1")
        assertTrue(entry.loading)
        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedChildren>().single()
        assertEquals("n1", effect.postId)
        assertEquals(2L, effect.postNumber)
        assertEquals(1, effect.depth)
        assertEquals("old", effect.sort)
        assertNull(effect.token)
        assertFalse(effect.append)
    }

    @Test
    fun anUnknownChildCountStillExpandsButAConfirmedZeroDoesNot() {
        val unknown = discourse(roots = listOf(node("n1", 2, childCount = null)))
        val expanded = ThreadReducerV2.reduce(unknown, ThreadEventV2.ExpandNestedNode("n1"))
        assertEquals(1, expanded.effects.size, "null means unknown, so the server is asked")

        val zero = discourse(roots = listOf(node("n1", 2, childCount = 0)))
        val ignored = ThreadReducerV2.reduce(zero, ThreadEventV2.ExpandNestedNode("n1"))
        assertTrue(ignored.effects.isEmpty())
        assertFalse("n1" in ignored.state.nestedTree.expanded)
    }

    @Test
    fun aChildrenPageIsKeptAndLoadMorePassesItsOpaqueTokenUnchanged() {
        val expanded = ThreadReducerV2.reduce(
            discourse(roots = listOf(node("n1", 2, childCount = 2))),
            ThreadEventV2.ExpandNestedNode("n1"),
        ).state
        val childrenToken = PageToken("opaque-children-page")

        val loaded = ThreadReducerV2.reduce(
            expanded,
            ThreadEventV2.NestedChildrenLoaded(
                postId = "n1",
                page = NestedChildrenPageV2(
                    nodes = listOf(node("c1", 4), node("c2", 5)),
                    nextToken = childrenToken,
                ),
            ),
        )

        val entry = loaded.state.nestedTree.children.getValue("n1")
        assertEquals(listOf("c1", "c2"), entry.nodes.map { it.postId })
        assertEquals(childrenToken, entry.nextToken)
        assertFalse(entry.loading)

        val more = ThreadReducerV2.reduce(
            loaded.state,
            ThreadEventV2.LoadMoreNestedChildren("n1"),
        )
        val effect = more.effects.filterIsInstance<ThreadEffectV2.LoadNestedChildren>().single()
        assertEquals(childrenToken, effect.token)
        assertTrue(effect.append)
        assertTrue(more.state.nestedTree.children.getValue("n1").loading)
    }

    @Test
    fun anAppendedChildrenPageMergesByPostId() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2, childCount = 3)),
                expanded = setOf("n1"),
                children = mapOf(
                    "n1" to NestedChildrenStateV2(
                        nodes = listOf(node("c1", 4), node("c2", 5)),
                        nextToken = PageToken("page-two"),
                    ),
                ),
            ),
        )

        val reduction = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.NestedChildrenLoaded(
                postId = "n1",
                page = NestedChildrenPageV2(
                    // The page boundary repeated c2 and delivered a new c3.
                    nodes = listOf(node("c2", 5), node("c3", 6)),
                    nextToken = null,
                ),
                append = true,
            ),
        )

        val entry = reduction.state.nestedTree.children.getValue("n1")
        assertEquals(listOf("c1", "c2", "c3"), entry.nodes.map { it.postId })
        assertNull(entry.nextToken)
    }

    @Test
    fun collapsingDropsTheWholeLoadedSubtree() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2, childCount = 1)),
                expanded = setOf("n1", "c1"),
                children = mapOf(
                    "n1" to NestedChildrenStateV2(nodes = listOf(node("c1", 4, childCount = 1))),
                    "c1" to NestedChildrenStateV2(nodes = listOf(node("c2", 7))),
                ),
            ),
        )

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.CollapseNestedNode("n1"))

        assertTrue(reduction.state.nestedTree.expanded.isEmpty())
        assertTrue(reduction.state.nestedTree.children.isEmpty())
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aFailedChildrenPageKeepsLoadedRowsAndOnlyThatNodeShowsTheError() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2), node("n2", 3)),
                expanded = setOf("n1", "n2"),
                children = mapOf(
                    "n1" to NestedChildrenStateV2(
                        nodes = listOf(node("c1", 4)),
                        nextToken = PageToken("n1-next"),
                        loading = true,
                    ),
                    "n2" to NestedChildrenStateV2(
                        nodes = listOf(node("c2", 5)),
                        loading = false,
                    ),
                ),
            ),
        )

        val reduction = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.NestedChildrenFailed("n1", "服务器拒绝了这一页"),
        )

        val failed = reduction.state.nestedTree.children.getValue("n1")
        assertEquals(listOf("c1"), failed.nodes.map { it.postId })
        assertFalse(failed.loading)
        assertEquals("服务器拒绝了这一页", failed.error)
        assertNull(reduction.state.nestedTree.error, "a node failure is never a page-level error")

        val sibling = reduction.state.nestedTree.children.getValue("n2")
        assertNull(sibling.error)
        assertEquals(listOf("c2"), sibling.nodes.map { it.postId })
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun retryingAFailedContinuationReusesTheSameToken() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2)),
                expanded = setOf("n1"),
                children = mapOf(
                    "n1" to NestedChildrenStateV2(
                        nodes = listOf(node("c1", 4)),
                        nextToken = PageToken("n1-next"),
                        error = "网络错误",
                    ),
                ),
            ),
        )

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.RetryNestedChildren("n1"))

        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedChildren>().single()
        assertEquals(PageToken("n1-next"), effect.token)
        assertTrue(effect.append)
        assertTrue(reduction.state.nestedTree.children.getValue("n1").loading)
        assertNull(reduction.state.nestedTree.children.getValue("n1").error)
    }

    @Test
    fun rootsPaginationUsesTheReturnedTokenAndKeepsTheLoadedRoots() {
        val state = discourse(
            roots = listOf(node("n1", 2)),
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2)),
                nextToken = PageToken("roots-two"),
            ),
        )

        val more = ThreadReducerV2.reduce(state, ThreadEventV2.LoadMoreNestedRoots)
        val effect = more.effects.filterIsInstance<ThreadEffectV2.LoadNestedRoots>().single()
        assertEquals(PageToken("roots-two"), effect.token)
        assertTrue(effect.append)

        val loaded = ThreadReducerV2.reduce(
            more.state,
            ThreadEventV2.NestedRootsLoaded(
                page = NestedRootsPageV2(roots = listOf(node("n2", 8)), nextToken = null),
                append = true,
            ),
        )
        assertEquals(listOf("n1", "n2"), loaded.state.nestedTree.roots.map { it.postId })
        assertNull(loaded.state.nestedTree.nextToken)
        assertFalse(loaded.state.nestedTree.loading)
    }

    @Test
    fun aFailedRootsPageKeepsLoadedRootsForAnInlineRetry() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2)),
                nextToken = PageToken("roots-two"),
            ),
        )

        val failure = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.NestedRootsFailed("下一页失败"),
        )
        assertEquals(listOf("n1"), failure.state.nestedTree.roots.map { it.postId })
        assertEquals("下一页失败", failure.state.nestedTree.error)
        assertFalse(failure.state.nestedTree.loading)

        val retry = ThreadReducerV2.reduce(failure.state, ThreadEventV2.RetryNestedRoots)
        val effect = retry.effects.filterIsInstance<ThreadEffectV2.LoadNestedRoots>().single()
        assertEquals(PageToken("roots-two"), effect.token)
        assertTrue(effect.append)
    }

    @Test
    fun aLoadedContextCarriesTheServersTruncationFlag() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2)),
                contextLoading = true,
                contextPostNumber = 2,
            ),
        )

        val loaded = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.NestedContextLoaded(
                NestedContextPageV2(
                    ancestors = listOf(node("a1", 9, parent = null), node("a2", 3)),
                    target = node("n1", 2),
                    ancestorsTruncated = true,
                ),
            ),
        )

        val context = assertNotNull(loaded.state.nestedTree.context)
        assertEquals(listOf("a1", "a2"), context.ancestors.map { it.postId })
        assertEquals("n1", context.target.postId)
        assertTrue(context.ancestorsTruncated)
        assertFalse(loaded.state.nestedTree.contextLoading)
    }

    @Test
    fun aFailedContextClearsTheOldChainButKeepsTheFloorForRetry() {
        val state = discourse(
            tree = NestedTreeStateV2(
                roots = listOf(node("n1", 2)),
                context = NestedContextV2(
                    ancestors = listOf(node("old", 9)),
                    target = node("n1", 2),
                ),
                contextPostNumber = 2,
                contextLoading = true,
            ),
        )

        val failed = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.NestedContextFailed("没有这条链"),
        )

        assertNull(failed.state.nestedTree.context)
        assertEquals(2L, failed.state.nestedTree.contextPostNumber)
        assertEquals("没有这条链", failed.state.nestedTree.contextError)
        assertFalse(failed.state.nestedTree.contextLoading)
    }

    @Test
    fun expandingWithoutAutoLoadMarksTheNodeOpenWithoutARequest() {
        val state = discourse(roots = listOf(node("n1", 2, childCount = 3)))

        val reduction = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.ExpandNestedNode("n1", loadChildren = false),
        )

        assertTrue("n1" in reduction.state.nestedTree.expanded)
        assertNull(reduction.state.nestedTree.children["n1"])
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun readingRepliesAfterAManualExpandRequestsTheFirstPage() {
        val expanded = ThreadReducerV2.reduce(
            discourse(roots = listOf(node("n1", 2, childCount = 3))),
            ThreadEventV2.ExpandNestedNode("n1", loadChildren = false),
        ).state

        val reduction = ThreadReducerV2.reduce(
            expanded,
            ThreadEventV2.ExpandNestedNode("n1", loadChildren = true),
        )

        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedChildren>().single()
        assertEquals("n1", effect.postId)
        assertNull(effect.token)
        assertFalse(effect.append)
        assertTrue(reduction.state.nestedTree.children["n1"]?.loading == true)
    }

    @Test
    fun autoLoadStillRequestsOnExpand() {
        val reduction = ThreadReducerV2.reduce(
            discourse(roots = listOf(node("n1", 2, childCount = 3))),
            ThreadEventV2.ExpandNestedNode("n1"),
        )

        assertTrue(
            reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedChildren>().isNotEmpty(),
        )
        assertTrue("n1" in reduction.state.nestedTree.expanded)
    }

    @Test
    fun anUnsupportedSourceNeverGetsATree() {
        // A capability alone is not enough: `threadDialectV2` must carry it into the page.
        val withoutPlugin = SourceCapabilities(supportsTopicWindow = true, hasSubComments = true)
        val dialect = threadDialectV2(withoutPlugin)
        assertFalse(dialect.supportsNestedTree)
        assertFalse(dialect.supportsTopicSearch)
        val state = ThreadStateV2(
            header = previewHeader(withoutPlugin),
            dialect = dialect,
            posts = previewPosts(),
            phase = ThreadPhaseV2.Ready,
        )
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SetViewMode(ThreadViewModeV2.Tree))
        assertTrue(reduction.effects.isEmpty())
    }
}