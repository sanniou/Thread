package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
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
class ThreadReducerReactionTest {

    private fun state(
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        post: ThreadPost = post(),
        reactions: List<String> = listOf("heart", "+1"),
    ) = ThreadState(
        header = previewHeader(capabilities),
        dialect = threadDialect(capabilities),
        posts = listOf(post),
        phase = ThreadPhase.Ready,
        availableReactions = reactions,
    )

    private fun post(
        downvoted: Boolean = false,
        downvoteCount: Long = 3,
    ) = ThreadPost(
        id = "p2",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 2,
        authorName = "bob",
        downvoted = downvoted,
        downvoteCount = downvoteCount,
    )

    private fun ThreadState.post() = post("p2")!!

    @Test
    fun compactCountUsesWanAndYiWithoutRoundingUp() {
        assertEquals("9999", compactPostCount(9_999))
        assertEquals("1万", compactPostCount(10_000))
        assertEquals("1.2万", compactPostCount(12_345))
        assertEquals("9.9万", compactPostCount(99_999))
        assertEquals("1亿", compactPostCount(100_000_000))
        assertEquals("1.2亿", compactPostCount(123_456_789))
    }

    @Test
    fun downvoteMarksTheActionAndSendsOneEffectWithoutBumpingTheCount() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.DownvotePost("p2"))

        assertTrue(reduction.state.post().downvoted)
        // The ack carries no count; the last server-reported `disagreeCount` stays untouched.
        assertEquals(3L, reduction.state.post().downvoteCount)
        val effect = reduction.effects.single() as ThreadEffect.SetPostDownvote
        assertEquals("1001", effect.topicId)
        assertEquals("p2", effect.postId)
    }

    @Test
    fun aFailedDownvoteUnmarksTheActionAndShowsTheServersText() {
        val voted = ThreadReducer.reduce(state(), ThreadEvent.DownvotePost("p2"))
        val failed = ThreadReducer.reduce(
            voted.state,
            ThreadEvent.PostDownvoteFailed("p2", "操作太频繁"),
        )

        assertEquals(false, failed.state.post().downvoted)
        assertEquals(
            "操作太频繁",
            failed.effects.filterIsInstance<ThreadEffect.Notify>().single().message,
        )
    }

    @Test
    fun aSourceWithoutDownvoteNeverFiresTheEffect() {
        val discourse = state(capabilities = PreviewDiscourseCapabilities)

        val reduction = ThreadReducer.reduce(discourse, ThreadEvent.DownvotePost("p2"))

        assertTrue(reduction.effects.isEmpty())
        assertEquals(false, reduction.state.post().downvoted)
    }

    @Test
    fun anAlreadyDownvotedFloorIsNotSentTwice() {
        val reduction = ThreadReducer.reduce(
            state(post = post(downvoted = true)),
            ThreadEvent.DownvotePost("p2"),
        )

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun thePaletteOpensOnlyWhenTheSiteAdvertisedReactions() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.OpenReactionPalette("p2"))
        assertEquals("p2", opened.state.reactionPalettePostId)
        assertTrue(opened.effects.isEmpty())

        val closed = ThreadReducer.reduce(opened.state, ThreadEvent.DismissReactionPalette)
        assertNull(closed.state.reactionPalettePostId)

        val noPalette = state(reactions = emptyList())
        val ignored = ThreadReducer.reduce(noPalette, ThreadEvent.OpenReactionPalette("p2"))
        assertNull(ignored.state.reactionPalettePostId)
    }

    @Test
    fun openingWhoReactedLoadsTheServersGroups() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.OpenReactionUsers("p2"))

        assertEquals("p2", opened.state.reactionUsers.targetPostId)
        assertTrue(opened.state.reactionUsers.loading)
        val effect = opened.effects.single() as ThreadEffect.LoadReactionUsers
        assertEquals("p2", effect.postId)

        val groups = listOf(
            ThreadReactionUsersGroup(
                id = "heart",
                count = 9,
                users = listOf(ThreadReactionUser("alice", "Alice")),
            ),
        )
        val loaded = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.ReactionUsersLoaded("p2", groups),
        )

        assertEquals(groups, loaded.state.reactionUsers.groups)
        assertEquals(false, loaded.state.reactionUsers.loading)
    }

    @Test
    fun aLateWhoReactedResponseForAClosedPanelIsDropped() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.OpenReactionUsers("p2"))
        val closed = ThreadReducer.reduce(opened.state, ThreadEvent.DismissReactionUsers)

        val late = ThreadReducer.reduce(
            closed.state,
            ThreadEvent.ReactionUsersLoaded(
                "p2",
                listOf(ThreadReactionUsersGroup("heart", 1)),
            ),
        )

        assertNull(late.state.reactionUsers.targetPostId)
        assertTrue(late.state.reactionUsers.groups.isEmpty())
    }

    @Test
    fun aFailedWhoReactedPanelKeepsTheTargetAndShowsTheError() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.OpenReactionUsers("p2"))
        val failed = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.ReactionUsersFailed("p2", "回应人加载失败"),
        )

        assertEquals("p2", failed.state.reactionUsers.targetPostId)
        assertEquals("回应人加载失败", failed.state.reactionUsers.error)
        assertEquals(false, failed.state.reactionUsers.loading)
    }
}
