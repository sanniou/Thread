package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.wiring.toReplyPost
import ai.saniou.thread.ui.pages.channels.railTickDescription
import ai.saniou.thread.ui.pages.channels.readerCounterDescription
import ai.saniou.thread.ui.pages.channels.readerCounterLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * NMB has post ids, not floors. The id stays the identity (`No.<id>`) but must never be
 * exposed as an ordinal: the gutter, the rail, the counter and the jump validation all read
 * separate facts, or the 8-digit id leaks into each of them in a different way.
 */
class ThreadFloorIdentityTest {

    private val nmbCapabilities = SourceCapabilities(
        commentPageSize = 19,
        supportsPagination = true,
        hasPageJump = true,
    )

    private fun nmbComment(id: Long, label: String = "No.$id") = Comment(
        id = id.toString(),
        topicId = "1001",
        author = Author(id = "hash-$id", name = "无名氏", sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = "回复 $id",
        isAdmin = false,
        floor = 0,
        sourceId = "nmb",
        postLabel = label,
    )

    private fun comment(
        id: String,
        floor: Long,
        postLabel: String? = null,
        capabilities: SourceCapabilities,
    ): ThreadPost = Comment(
        id = id,
        topicId = "1001",
        author = Author(id = "hash-$id", name = "用户", sourceName = "tieba"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = "内容",
        isAdmin = false,
        floor = floor,
        postLabel = postLabel,
    ).toReplyPost(
        topic = null,
        capabilities = capabilities,
        now = 0,
        byId = emptyMap(),
        currentUserId = null,
    )

    @Test
    fun nmbIdentityIsTheFullPostReferenceAndNeverTheFloor() {
        val post = nmbComment(69920996).toReplyPost(
            topic = null,
            capabilities = nmbCapabilities,
            now = 0,
            byId = emptyMap(),
            currentUserId = null,
        )
        val state = ThreadState(
            dialect = threadDialect(nmbCapabilities),
            posts = listOf(post),
            pageIndex = 3,
            totalPages = 52,
        )

        assertEquals(0L, post.floor, "NMB replies carry no ordinal floor")
        assertEquals("No.69920996", state.identityLabel(post))
        assertTrue(state.identityLabel(post)!!.contains("69920996"), "the full id survives")
        assertNull(state.totalFloors, "a reply count is not a floor total")
        // The pill slot is ~36dp: the compact form fits, the full wording stays in talkback.
        assertEquals("3/52", readerCounterLabel(state, post))
        assertEquals("第 3 页，共 52 页", readerCounterDescription(state, post))
    }

    @Test
    fun tiebaIdentityStaysTheFloorAndTheCounterStaysFloors() {
        val post = comment("r2", floor = 2, capabilities = PreviewTiebaCapabilities)
        val state = ThreadState(
            dialect = threadDialect(PreviewTiebaCapabilities),
            posts = listOf(post),
            totalItems = 38,
            pageIndex = 1,
        )

        assertEquals("#2", state.identityLabel(post))
        assertEquals("2 / 39", readerCounterLabel(state, post))
    }

    @Test
    fun nmbPagesAppendInServerOrderWithoutInventingFloors() {
        val first = nmbComment(69920996).toReplyPost(
            topic = null,
            capabilities = nmbCapabilities,
            now = 0,
            byId = emptyMap(),
            currentUserId = null,
        )
        val second = nmbComment(69920997).toReplyPost(
            topic = null,
            capabilities = nmbCapabilities,
            now = 0,
            byId = emptyMap(),
            currentUserId = null,
        )
        val state = threadState(capabilities = nmbCapabilities, posts = listOf(first))

        val appended = ThreadReducer.reduce(
            state,
            ThreadEvent.Loaded(
                ThreadPageData(
                    header = state.header!!,
                    capabilities = nmbCapabilities,
                    posts = listOf(second),
                    pageIndex = 2,
                    totalPages = 3,
                    totalItems = 40,
                    hasNext = true,
                ),
                ThreadPageLoad.Next,
            ),
        )

        assertEquals(listOf(first.id, second.id), appended.state.posts.map { it.id })
        assertEquals(listOf(0L, 0L), appended.state.posts.map { it.floor })
        assertEquals(3, appended.state.totalPages)
        assertEquals(2, appended.state.pageIndex)
        assertEquals(40L, appended.state.totalItems)
        assertNull(appended.state.totalFloors)
    }

    @Test
    fun theRailLabelComesFromTheIndexWhenThereIsNoFloorAndNoLabel() {
        val nmb = nmbComment(69920996)
        val nmbPost = nmb.toReplyPost(
            topic = null,
            capabilities = nmbCapabilities,
            now = 0,
            byId = emptyMap(),
            currentUserId = null,
        )

        assertEquals("跳到 No.69920996", railTickDescription(nmbPost, 0))
        assertTrue(
            "#699" !in railTickDescription(nmbPost, 0),
            "an id must never be truncated into a floor chip",
        )

        // No floor and no source label: the talkback name is the loaded row's position,
        // never a numeric floor derived from an id.
        val unlabelled = ThreadPost(
            id = "opaque",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 0,
        )
        assertEquals("跳到第 5 条", railTickDescription(unlabelled, 4))
    }
}
