package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Family 1.7 reaction extras: compact counts, Tieba 踩, palette trigger and who-reacted.
 *
 * The reducer is the contract here: a control the source did not advertise must produce no
 * effect, and the who-reacted panel must only take rows the server really returned.
 */
class ThreadReducerReactionV2Test {

    private fun state(
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        post: ThreadPostV2 = post(),
        reactions: List<String> = listOf("heart", "+1"),
    ) = ThreadStateV2(
        header = previewHeader(capabilities),
        dialect = threadDialectV2(capabilities),
        posts = listOf(post),
        phase = ThreadPhaseV2.Ready,
        availableReactions = reactions,
    )

    private fun post(
        downvoted: Boolean = false,
        downvoteCount: Long = 3,
    ) = ThreadPostV2(
        id = "p2",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 2,
        authorName = "bob",
        downvoted = downvoted,
        downvoteCount = downvoteCount,
    )

    private fun ThreadStateV2.post() = post("p2")!!

    @Test
    fun compactCountUsesWanAndYiWithoutRoundingUp() {
        assertEquals("9999", compactPostCountV2(9_999))
        assertEquals("1万", compactPostCountV2(10_000))
        assertEquals("1.2万", compactPostCountV2(12_345))
        assertEquals("9.9万", compactPostCountV2(99_999))
        assertEquals("1亿", compactPostCountV2(100_000_000))
        assertEquals("1.2亿", compactPostCountV2(123_456_789))
    }

    @Test
    fun downvoteMarksTheActionAndSendsOneEffectWithoutBumpingTheCount() {
        val reduction = ThreadReducerV2.reduce(state(), ThreadEventV2.DownvotePost("p2"))

        assertTrue(reduction.state.post().downvoted)
        // The ack carries no count; the last server-reported `disagreeCount` stays untouched.
        assertEquals(3L, reduction.state.post().downvoteCount)
        val effect = reduction.effects.single() as ThreadEffectV2.SetPostDownvote
        assertEquals("1001", effect.topicId)
        assertEquals("p2", effect.postId)
    }

    @Test
    fun aFailedDownvoteUnmarksTheActionAndShowsTheServersText() {
        val voted = ThreadReducerV2.reduce(state(), ThreadEventV2.DownvotePost("p2"))
        val failed = ThreadReducerV2.reduce(
            voted.state,
            ThreadEventV2.PostDownvoteFailed("p2", "操作太频繁"),
        )

        assertEquals(false, failed.state.post().downvoted)
        assertEquals(
            "操作太频繁",
            failed.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message,
        )
    }

    @Test
    fun aSourceWithoutDownvoteNeverFiresTheEffect() {
        val discourse = state(capabilities = PreviewDiscourseCapabilities)

        val reduction = ThreadReducerV2.reduce(discourse, ThreadEventV2.DownvotePost("p2"))

        assertTrue(reduction.effects.isEmpty())
        assertEquals(false, reduction.state.post().downvoted)
    }

    @Test
    fun anAlreadyDownvotedFloorIsNotSentTwice() {
        val reduction = ThreadReducerV2.reduce(
            state(post = post(downvoted = true)),
            ThreadEventV2.DownvotePost("p2"),
        )

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun thePaletteOpensOnlyWhenTheSiteAdvertisedReactions() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.OpenReactionPalette("p2"))
        assertEquals("p2", opened.state.reactionPalettePostId)
        assertTrue(opened.effects.isEmpty())

        val closed = ThreadReducerV2.reduce(opened.state, ThreadEventV2.DismissReactionPalette)
        assertNull(closed.state.reactionPalettePostId)

        val noPalette = state(reactions = emptyList())
        val ignored = ThreadReducerV2.reduce(noPalette, ThreadEventV2.OpenReactionPalette("p2"))
        assertNull(ignored.state.reactionPalettePostId)
    }

    @Test
    fun openingWhoReactedLoadsTheServersGroups() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.OpenReactionUsers("p2"))

        assertEquals("p2", opened.state.reactionUsers.targetPostId)
        assertTrue(opened.state.reactionUsers.loading)
        val effect = opened.effects.single() as ThreadEffectV2.LoadReactionUsers
        assertEquals("p2", effect.postId)

        val groups = listOf(
            ThreadReactionUsersGroupV2(
                id = "heart",
                count = 9,
                users = listOf(ThreadReactionUserV2("alice", "Alice")),
            ),
        )
        val loaded = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.ReactionUsersLoaded("p2", groups),
        )

        assertEquals(groups, loaded.state.reactionUsers.groups)
        assertEquals(false, loaded.state.reactionUsers.loading)
    }

    @Test
    fun aLateWhoReactedResponseForAClosedPanelIsDropped() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.OpenReactionUsers("p2"))
        val closed = ThreadReducerV2.reduce(opened.state, ThreadEventV2.DismissReactionUsers)

        val late = ThreadReducerV2.reduce(
            closed.state,
            ThreadEventV2.ReactionUsersLoaded(
                "p2",
                listOf(ThreadReactionUsersGroupV2("heart", 1)),
            ),
        )

        assertNull(late.state.reactionUsers.targetPostId)
        assertTrue(late.state.reactionUsers.groups.isEmpty())
    }

    @Test
    fun aFailedWhoReactedPanelKeepsTheTargetAndShowsTheError() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.OpenReactionUsers("p2"))
        val failed = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.ReactionUsersFailed("p2", "回应人加载失败"),
        )

        assertEquals("p2", failed.state.reactionUsers.targetPostId)
        assertEquals("回应人加载失败", failed.state.reactionUsers.error)
        assertEquals(false, failed.state.reactionUsers.loading)
    }
}
