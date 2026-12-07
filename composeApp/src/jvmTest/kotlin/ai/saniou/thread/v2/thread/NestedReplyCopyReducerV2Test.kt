package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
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
class NestedReplyCopyReducerV2Test {

    private fun state(
        preview: List<ThreadNestedReplyV2> = listOf(ThreadNestedReplyV2("p0", "a", "preview body")),
        page: NestedRepliesStateV2? = null,
    ): ThreadStateV2 {
        val base = previewThreadState(PreviewTiebaCapabilities)
        val parent = base.posts.first().copy(
            id = "r-nested",
            kind = PostKindV2.Reply,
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
        val reduction = ThreadReducerV2.reduce(
            state(),
            ThreadEventV2.CopyNestedReplyText("r-nested", "p0"),
        )

        assertEquals(
            ThreadEffectV2.CopyText("preview body"),
            reduction.effects.filterIsInstance<ThreadEffectV2.CopyText>().single(),
        )
    }

    @Test
    fun aLoadedServerPageIsTheSourceOfTruth() {
        // The preview row is gone from the reader's view; copying it would hand back content the
        // page no longer shows.
        val reduction = ThreadReducerV2.reduce(
            state(
                page = NestedRepliesStateV2(
                    replies = listOf(ThreadNestedReplyV2("s1", "b", "  server body  ")),
                ),
            ),
            ThreadEventV2.CopyNestedReplyText("r-nested", "p0"),
        )

        assertTrue(reduction.effects.none { it is ThreadEffectV2.CopyText }, "the replaced preview row must not be copied")
        assertEquals("这条楼中楼已不在已加载范围内", reduction.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message)
    }

    @Test
    fun theServerBodyIsTrimmedBeforeItReachesTheClipboard() {
        val reduction = ThreadReducerV2.reduce(
            state(page = NestedRepliesStateV2(replies = listOf(ThreadNestedReplyV2("s1", "b", "  x  ")))),
            ThreadEventV2.CopyNestedReplyText("r-nested", "s1"),
        )

        assertEquals(
            ThreadEffectV2.CopyText("x"),
            reduction.effects.filterIsInstance<ThreadEffectV2.CopyText>().single(),
        )
    }

    @Test
    fun aBlockedSubPostIsNeverCopied() {
        val reduction = ThreadReducerV2.reduce(
            state(
                preview = listOf(
                    ThreadNestedReplyV2("b1", "a", "spam body", blockedReason = "关键词 spam"),
                ),
            ),
            ThreadEventV2.CopyNestedReplyText("r-nested", "b1"),
        )

        assertTrue(reduction.effects.none { it is ThreadEffectV2.CopyText })
        assertEquals(
            "这条楼中楼已被屏蔽，展开后才能复制",
            reduction.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message,
        )
    }
}
