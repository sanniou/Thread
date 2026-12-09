package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.NestedContext
import ai.saniou.thread.domain.source.NestedNode as DomainNestedNode
import ai.saniou.thread.domain.source.NestedThreadConnector
import ai.saniou.thread.domain.source.TopicSearchConnector
import ai.saniou.thread.domain.source.TopicSearchHit as DomainTopicSearchHit
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 插件端口的接线：令牌原样透传、页大小来自来源自己的分页档案、缺少连接器时是诚实失败
 * （不是空页），以及领域节点到展示节点的映射（null 数量/时间都不能被编造）。
 */
class DomainThreadNestedDependenciesTest {

    private val now = 1_700_000_000_000L

    private fun dependencies(
        nested: NestedThreadConnector? = null,
        search: TopicSearchConnector? = null,
    ): DomainThreadNestedDependencies {
        val registry: ConnectorRegistry = DefaultConnectorRegistry(
            sources = emptySet(),
            nestedThreadConnectors = setOfNotNull(nested),
            topicSearchConnectors = setOfNotNull(search),
        )
        return DomainThreadNestedDependencies(
            registry = registry,
            sourceIdFor = { SOURCE },
            profileFor = { sourceId, surface ->
                PagingProfileRegistry.pagingProfile(sourceId, surface)
            },
            nowMs = { now },
        )
    }

    @Test
    fun aMissingNestedConnectorIsAHonestFailureNotAnEmptyTree() = runTest {
        val result = dependencies().loadNestedRoots("t1", "old")

        assertTrue(result.isFailure)
        assertNull(result.getOrNull())
        val error = assertNotNull(result.exceptionOrNull())
        assertTrue(error is UnsupportedOperationException)
        assertTrue(error.message.orEmpty().contains("该来源未接入"))
    }

    @Test
    fun aMissingChildrenConnectorIsAlsoAHonestFailure() = runTest {
        val result = dependencies().loadNestedChildren("t1", 2, 1, "old")

        assertTrue(result.isFailure)
        assertNull(result.getOrNull())
        val error = assertNotNull(result.exceptionOrNull())
        assertTrue(error is UnsupportedOperationException)
    }

    @Test
    fun aMissingTopicSearchConnectorNeverReturnsAnEmptySearch() = runTest {
        val result = dependencies(nested = FakeNestedThreadConnector()).searchInTopic("t1", "宽")

        assertTrue(result.isFailure)
        assertNull(result.getOrNull())
        val error = assertNotNull(result.exceptionOrNull())
        assertTrue(error is UnsupportedOperationException)
        assertTrue(error.message.orEmpty().contains("话题内搜索"))
    }

    @Test
    fun rootsPassTheOpaqueTokenThroughUnchanged() = runTest {
        val connector = FakeNestedThreadConnector()
        val dependencies = dependencies(nested = connector)

        val page = dependencies
            .loadNestedRoots("t1", "old", PageToken("opaque-roots-token"))
            .getOrThrow()

        val request = assertNotNull(connector.rootsRequest)
        assertEquals(PageAnchor.After(PageToken("opaque-roots-token")), request.anchor)
        assertEquals(
            PagingProfileRegistry.pagingProfile(SOURCE, PagingSurfaces.NESTED).pageSize,
            request.limit,
        )
        assertEquals(PageToken("opaque-roots-next"), page.nextToken)
        assertEquals(listOf("n1"), page.roots.map { it.postId })
    }

    @Test
    fun childrenPassTheTokenAndThePluginDepth() = runTest {
        val connector = FakeNestedThreadConnector()
        val dependencies = dependencies(nested = connector)

        val page = dependencies
            .loadNestedChildren("t1", 7, 1, "old", PageToken("opaque-children-token"))
            .getOrThrow()

        val request = assertNotNull(connector.childrenRequest)
        assertEquals(PageAnchor.After(PageToken("opaque-children-token")), request.anchor)
        assertEquals(7L, connector.childrenPostNumber)
        assertEquals(1, connector.childrenDepth)
        assertEquals(PageToken("opaque-children-next"), page.nextToken)
        assertEquals(listOf("c1"), page.nodes.map { it.postId })
    }

    @Test
    fun contextKeepsTheServersTruncationFlagAndOrder() = runTest {
        val connector = FakeNestedThreadConnector()
        val dependencies = dependencies(nested = connector)

        val context = dependencies.loadNestedContext("t1", 42, "old").getOrThrow()

        assertEquals(42L, connector.contextPostNumber)
        assertEquals(listOf("a1", "a2"), context.ancestors.map { it.postId })
        assertEquals("n42", context.target.postId)
        assertTrue(context.ancestorsTruncated)
    }

    @Test
    fun topicSearchPassesTheTokenAndTrimsTheTerm() = runTest {
        val connector = FakeTopicSearchConnector()
        val dependencies = dependencies(search = connector)

        val page = dependencies.searchInTopic("t1", "  阅读宽度  ", PageToken("opaque-search-token"))
            .getOrThrow()

        val request = assertNotNull(connector.request)
        assertEquals(PageAnchor.After(PageToken("opaque-search-token")), request.anchor)
        assertEquals("阅读宽度", connector.term)
        assertEquals("t1", connector.topicId)
        assertEquals(PageToken("opaque-search-next"), page.nextToken)
        assertEquals(listOf(2L), page.hits.map { it.postNumber })
        assertNull(page.hits.single().authorName, "a blank username is not a name")
    }

    @Test
    fun nodeMappingNeverInventsACountOrATimeLabel() = runTest {
        val connector = FakeNestedThreadConnector().apply {
            rootsResult = Result.success(
                Page(
                    items = listOf(
                        DomainNestedNode(
                            postId = "n1",
                            postNumber = 2,
                            parentPostNumber = null,
                            depth = 0,
                            authorName = "alice",
                            createdAtMillis = null,
                            cooked = "<p>正文</p>",
                            childCount = null,
                        ),
                        DomainNestedNode(
                            postId = "n2",
                            postNumber = 3,
                            parentPostNumber = 2,
                            depth = 1,
                            authorName = "bob",
                            createdAtMillis = now - 3_600_000,
                            cooked = "<p>子回复</p>",
                            childCount = 0,
                        ),
                    ),
                ),
            )
        }
        val roots = dependencies(nested = connector).loadNestedRoots("t1", "old").getOrThrow().roots

        assertNull(roots[0].childCount)
        assertEquals("", roots[0].timeLabel)
        assertEquals(0, roots[1].childCount)
        assertTrue(roots[1].timeLabel.isNotBlank())
        assertEquals(2L, roots[1].parentPostNumber)
        assertEquals("<p>子回复</p>", roots[1].body)
    }

    @Test
    fun aConnectorErrorKeepsTheServersMessage() = runTest {
        val connector = FakeNestedThreadConnector().apply {
            rootsResult = Result.failure(IllegalStateException("该站点未启用嵌套视图"))
        }

        val result = dependencies(nested = connector).loadNestedRoots("t1", "old")

        assertTrue(result.isFailure)
        assertEquals("该站点未启用嵌套视图", result.exceptionOrNull()?.message)
        assertFalse(result.isSuccess)
    }

    private companion object {
        const val SOURCE = "discourse"
    }
}

private class FakeNestedThreadConnector(
    override val sourceId: String = "discourse",
) : NestedThreadConnector {
    var rootsRequest: PageRequest? = null
    var childrenRequest: PageRequest? = null
    var childrenPostNumber: Long? = null
    var childrenDepth: Int? = null
    var contextPostNumber: Long? = null
    var rootsResult: Result<Page<DomainNestedNode>> = Result.success(
        Page(
            items = listOf(
                DomainNestedNode(
                    postId = "n1",
                    postNumber = 1,
                    authorName = "alice",
                    createdAtMillis = 1_700_000_000_000,
                    cooked = "<p>根</p>",
                    childCount = 2,
                ),
            ),
            next = PageToken("opaque-roots-next"),
        ),
    )

    override suspend fun getNestedRoots(
        topicId: String,
        sort: String,
        request: PageRequest,
    ): Result<Page<DomainNestedNode>> {
        rootsRequest = request
        return rootsResult
    }

    override suspend fun getNestedContext(
        topicId: String,
        postNumber: Long,
        sort: String,
    ): Result<NestedContext> {
        contextPostNumber = postNumber
        val target = DomainNestedNode(
            postId = "n42",
            postNumber = postNumber,
            parentPostNumber = 2,
            depth = 0,
            authorName = "deep",
            cooked = "<p>深楼层</p>",
        )
        return Result.success(
            NestedContext(
                ancestors = listOf(
                    DomainNestedNode("a1", 1, null, 1, "root", null, "<p>一</p>"),
                    DomainNestedNode("a2", 2, 1, 2, "parent", null, "<p>二</p>"),
                ),
                target = target,
                ancestorsTruncated = true,
            ),
        )
    }

    override suspend fun getNestedChildren(
        topicId: String,
        postNumber: Long,
        sort: String,
        depth: Int,
        request: PageRequest,
    ): Result<Page<DomainNestedNode>> {
        childrenRequest = request
        childrenPostNumber = postNumber
        childrenDepth = depth
        return Result.success(
            Page(
                items = listOf(
                    DomainNestedNode(
                        postId = "c1",
                        postNumber = 8,
                        parentPostNumber = postNumber,
                        depth = depth,
                        authorName = "child",
                        cooked = "<p>子</p>",
                    ),
                ),
                next = PageToken("opaque-children-next"),
            ),
        )
    }
}

private class FakeTopicSearchConnector(
    override val sourceId: String = "discourse",
) : TopicSearchConnector {
    var request: PageRequest? = null
    var topicId: String? = null
    var term: String? = null

    override suspend fun searchInTopic(
        topicId: String,
        term: String,
        request: PageRequest,
    ): Result<Page<DomainTopicSearchHit>> {
        this.request = request
        this.topicId = topicId
        this.term = term
        return Result.success(
            Page(
                items = listOf(
                    DomainTopicSearchHit(
                        postNumber = 2,
                        postId = "p2",
                        blurb = "命中 <b>阅读宽度</b>",
                        username = " ",
                    ),
                ),
                next = PageToken("opaque-search-next"),
            ),
        )
    }
}