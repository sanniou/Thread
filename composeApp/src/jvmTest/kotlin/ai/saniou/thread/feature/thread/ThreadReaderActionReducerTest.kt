package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Event → effect seams for the nested reply, 屏蔽单楼 and topic-link actions.
 *
 * The reducer is where a painted control becomes a real port call; these tests assert the
 * exact effect (including the id the connector receives) and the optimistic state.
 */
class ThreadReaderActionReducerTest {

    private val capabilities = PreviewTiebaCapabilities.copy(
        hasUpvote = true,
        hasSubComments = true,
        supportsNestedReplyActions = true,
        supportsReport = true,
        supportsBookmarks = true,
    )

    private fun state(): ThreadState {
        val base = previewThreadState(capabilities)
        val parent = ThreadPost(
            id = "r2",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 2,
            authorId = "u2",
            authorName = "bob",
            body = "正文",
            nestedReplies = listOf(
                ThreadNestedReply(id = "r2-1", authorName = "alice", body = "楼中楼", likeCount = 3),
            ),
        )
        return base.copy(
            header = base.header?.copy(link = "https://example.test/t/1001"),
            dialect = threadDialect(capabilities),
            posts = listOf(parent),
        )
    }

    @Test
    fun togglingANestedLikeEmitsTheSubPostEffectAndCountsOnce() {
        val reduction = ThreadReducer.reduce(
            state(),
            ThreadEvent.ToggleNestedLike(postId = "r2", replyId = "r2-1"),
        )

        assertEquals(
            listOf(ThreadEffect.SetNestedLike(topicId = "1001", replyId = "r2-1", liked = true)),
            reduction.effects,
        )
        val reply = reduction.state.post("r2")!!.nestedReplies.single()
        assertTrue(reply.liked)
        assertEquals(4L, reply.likeCount)
    }

    @Test
    fun aFailedNestedLikeIsReversedWithANotice() {
        val liked = ThreadReducer.reduce(
            state(),
            ThreadEvent.ToggleNestedLike(postId = "r2", replyId = "r2-1"),
        ).state
        val reduction = ThreadReducer.reduce(
            liked,
            ThreadEvent.NestedLikeFailed(postId = "r2", replyId = "r2-1", message = "网络错误"),
        )

        val reply = reduction.state.post("r2")!!.nestedReplies.single()
        assertFalse(reply.liked)
        assertEquals(3L, reply.likeCount)
        assertEquals("网络错误", (reduction.effects.single() as ThreadEffect.Notify).message)
    }

    @Test
    fun aSourceWithoutNestedActionsCannotToggle() {
        val reduction = ThreadReducer.reduce(
            state().copy(dialect = threadDialect(capabilities.copy(supportsNestedReplyActions = false))),
            ThreadEvent.ToggleNestedLike(postId = "r2", replyId = "r2-1"),
        )
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun reportingANestedReplyUsesThatReplyId() {
        val reduction = ThreadReducer.reduce(
            state(),
            ThreadEvent.ReportNestedReply(postId = "r2", replyId = "r2-1"),
        )
        assertEquals(listOf(ThreadEffect.ReportPost("r2-1")), reduction.effects)
    }

    @Test
    fun blockingOneFloorWritesASourceScopedPostRule() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.BlockPost("r2"))
        assertEquals(
            listOf(ThreadEffect.BlockPost(sourceId = "tieba", postId = "r2")),
            reduction.effects,
        )
    }

    @Test
    fun copyingTheTopicLinkUsesTheSourceReportedUrl() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.CopyThreadLink)
        assertEquals(
            listOf(ThreadEffect.CopyText("https://example.test/t/1001")),
            reduction.effects,
        )
    }

    @Test
    fun aTopicWithoutALinkRefusesToCopy() {
        val base = state()
        val reduction = ThreadReducer.reduce(
            base.copy(header = base.header?.copy(link = "")),
            ThreadEvent.CopyThreadLink,
        )
        assertTrue(reduction.effects.single() is ThreadEffect.Notify)
    }
}