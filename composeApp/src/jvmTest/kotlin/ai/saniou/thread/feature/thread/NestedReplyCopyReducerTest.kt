package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 复制 on a sub-post reads the body from the same list the reader saw.
 *
 * A stale menu must not copy a row the newer server page replaced, and it must not copy the body
 * of a row that is hidden behind the block placeholder: both cases answer with a notice instead
 * of writing to the clipboard.
 */
class NestedReplyCopyReducerTest {

    private fun state(
        preview: List<ThreadNestedReply> = listOf(ThreadNestedReply("p0", "a", "preview body")),
        page: NestedRepliesState? = null,
    ): ThreadState {
        val base = previewThreadState(PreviewTiebaCapabilities)
        val parent = base.posts.first().copy(
            id = "r-nested",
            kind = PostKind.Reply,
            floor = 7,
            nestedTotal = 40,
            nestedTotalKnown = true,
            nestedReplies = preview,
        )
        return base.copy(
            posts = listOf(parent),
            nestedPages = page?.let { mapOf("r-nested" to it) } ?: emptyMap(),
        )
    }

    @Test
    fun thePreviewBodyIsCopied() {
        val reduction = ThreadReducer.reduce(
            state(),
            ThreadEvent.CopyNestedReplyText("r-nested", "p0"),
        )

        assertEquals(
            ThreadEffect.CopyText("preview body"),
            reduction.effects.filterIsInstance<ThreadEffect.CopyText>().single(),
        )
    }

    @Test
    fun aLoadedServerPageIsTheSourceOfTruth() {
        // The preview row is gone from the reader's view; copying it would hand back content the
        // page no longer shows.
        val reduction = ThreadReducer.reduce(
            state(
                page = NestedRepliesState(
                    replies = listOf(ThreadNestedReply("s1", "b", "  server body  ")),
                ),
            ),
            ThreadEvent.CopyNestedReplyText("r-nested", "p0"),
        )

        assertTrue(reduction.effects.none { it is ThreadEffect.CopyText }, "the replaced preview row must not be copied")
        assertEquals("这条楼中楼已不在已加载范围内", reduction.effects.filterIsInstance<ThreadEffect.Notify>().single().message)
    }

    @Test
    fun theServerBodyIsTrimmedBeforeItReachesTheClipboard() {
        val reduction = ThreadReducer.reduce(
            state(page = NestedRepliesState(replies = listOf(ThreadNestedReply("s1", "b", "  x  ")))),
            ThreadEvent.CopyNestedReplyText("r-nested", "s1"),
        )

        assertEquals(
            ThreadEffect.CopyText("x"),
            reduction.effects.filterIsInstance<ThreadEffect.CopyText>().single(),
        )
    }

    @Test
    fun aBlockedSubPostIsNeverCopied() {
        val reduction = ThreadReducer.reduce(
            state(
                preview = listOf(
                    ThreadNestedReply("b1", "a", "spam body", blockedReason = "关键词 spam"),
                ),
            ),
            ThreadEvent.CopyNestedReplyText("r-nested", "b1"),
        )

        assertTrue(reduction.effects.none { it is ThreadEffect.CopyText })
        assertEquals(
            "这条楼中楼已被屏蔽，展开后才能复制",
            reduction.effects.filterIsInstance<ThreadEffect.Notify>().single().message,
        )
    }
}
