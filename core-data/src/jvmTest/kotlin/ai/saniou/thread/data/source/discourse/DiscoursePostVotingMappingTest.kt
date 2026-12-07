package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePost
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicDetailResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicDetails
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostStream
import ai.saniou.thread.data.source.discourse.remote.dto.PostVotingContext
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainVoting
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainWindow
import ai.saniou.thread.data.source.discourse.remote.dto.toVotingAfterMutation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Post-voting payload mapping (`discourse-post-voting`).
 *
 * The permission is **derived**, not read: the plugin serializes no per-post `can_vote`, so the
 * mapper reproduces `PostVoting::GuardianExtension#can_vote_on_post?` from fields the payload
 * really has. Every case below is one of that method's early returns, so a regression in the
 * derivation shows up as a control that would 403 on a live site.
 */
class DiscoursePostVotingMappingTest {

    private fun post(
        id: Long = 102,
        postNumber: Int = 2,
        replyToPostNumber: Int? = null,
        yours: Boolean = false,
        voteCount: Long? = 7,
        votedDirection: String? = null,
    ) = DiscoursePost(
        id = id,
        username = "alice",
        cooked = "<p>answer</p>",
        createdAt = "2026-01-01T00:00:00Z",
        postNumber = postNumber,
        replyToPostNumber = replyToPostNumber,
        yours = yours,
        postVotingVoteCount = voteCount,
        postVotingUserVotedDirection = votedDirection,
    )

    private fun topic(
        isQa: Boolean? = true,
        closed: Boolean = false,
        archived: Boolean = false,
        canCreatePost: Boolean = true,
        posts: List<DiscoursePost> = listOf(post()),
        voteCount: Long? = null,
        canVote: Boolean? = null,
        userVoted: Boolean? = null,
    ) = DiscourseTopicDetailResponse(
        id = 9,
        title = "问答",
        postStream = DiscoursePostStream(
            posts = posts,
            stream = posts.map { it.id },
        ),
        closed = closed,
        archived = archived,
        details = DiscourseTopicDetails(canCreatePost = canCreatePost),
        isPostVoting = isQa,
        voteCount = voteCount,
        canVote = canVote,
        userVoted = userVoted,
    )

    @Test
    fun theCountAndTheReadersOwnDirectionComeFromThePayload() {
        val comment = post(votedDirection = "up").toDomainComment(
            sourceId = "forum",
            sourceName = "Forum",
            threadId = "9",
            // A payload with no topic-level flags at all: the count alone proves the plugin is
            // live, but no affordance is claimed because no gate could be checked.
            voting = PostVotingContext(),
        )

        // No gate proven: no control, even though the count is real.
        val voting = assertNotNull(comment.voting)
        assertEquals(7, voting.voteCount)
        assertEquals(1, voting.voteDirection)
        assertFalse(voting.canVote)
    }

    @Test
    fun aQaTopicWithASignedInReaderGrantsTheVote() {
        val window = topic().toDomainWindow("forum", "Forum", "https://forum.example")

        val voting = assertNotNull(window.posts.single().voting)
        assertEquals(7, voting.voteCount)
        assertEquals(true, voting.canVote)
        // The topic payload's own Q&A flag becomes the topic-level vote state.
        assertEquals(true, window.topic?.voting?.isQa)
    }

    @Test
    fun anAnonymousReaderGetsTheCountButNoControl() {
        // `Guardian#can_vote_on_post?` starts with `return false if !user`; `can_create_post` is
        // the payload's own proof of a signed-in reader.
        val window = topic(canCreatePost = false).toDomainWindow("forum", "Forum", "https://f.test")

        val voting = assertNotNull(window.posts.single().voting)
        assertEquals(7, voting.voteCount)
        assertFalse(voting.canVote, "an anonymous reader would 403")
    }

    @Test
    fun aClosedTopicKeepsTheCountAndLosesTheControl() {
        val window = topic(closed = true).toDomainWindow("forum", "Forum", "https://f.test")

        assertFalse(assertNotNull(window.posts.single().voting).canVote)
    }

    @Test
    fun anArchivedTopicKeepsTheCountAndLosesTheControl() {
        val window = topic(archived = true).toDomainWindow("forum", "Forum", "https://f.test")

        assertFalse(assertNotNull(window.posts.single().voting).canVote)
    }

    @Test
    fun theReadersOwnPostIsNotVotable() {
        val window = topic(posts = listOf(post(yours = true)))
            .toDomainWindow("forum", "Forum", "https://f.test")

        assertFalse(assertNotNull(window.posts.single().voting).canVote)
    }

    @Test
    fun theQuestionItselfIsNotAVotableAnswer() {
        // `PostVoting::TopicExtension#answers` is `reply_to_post_number: nil` **and
        // `post_number != 1`**: the question carries a count but never a control.
        val window = topic(posts = listOf(post(postNumber = 1, voteCount = 0)))
            .toDomainWindow("forum", "Forum", "https://f.test")

        assertFalse(assertNotNull(window.posts.single().voting).canVote)
    }

    @Test
    fun aNestedReplyIsNotAVotableAnswer() {
        // The plugin's own read scope is `reply_to_post_number: nil`: only top-level answers are
        // votable, so a nested reply keeps its count (if the server sent one) and no control.
        val window = topic(posts = listOf(post(postNumber = 3, replyToPostNumber = 2)))
            .toDomainWindow("forum", "Forum", "https://f.test")

        assertFalse(assertNotNull(window.posts.single().voting).canVote)
    }

    @Test
    fun aNonQaTopicReportsNoVotingAtAll() {
        // No `is_post_voting` and no `post_voting_vote_count`: nothing proves the plugin is on,
        // so neither the post nor the topic claims a vote state.
        val window = topic(isQa = null, posts = listOf(post(voteCount = null)))
            .toDomainWindow("forum", "Forum", "https://f.test")

        assertNull(window.posts.single().voting)
        assertNull(window.topic?.voting)
    }

    @Test
    fun aCountWithoutTheQaFlagStillProvesThePluginIsLive() {
        // `post_voting_vote_count` is serialized only on a Q&A topic, so its presence is itself
        // proof; the missing flag only costs the topic-level `isQa`.
        val window = topic(isQa = null).toDomainWindow("forum", "Forum", "https://f.test")

        assertEquals(7, assertNotNull(window.posts.single().voting).voteCount)
        assertNull(window.topic?.voting)
    }

    @Test
    fun aPayloadWithoutACountReportsNoVoting() {
        // `null` is "the plugin did not report a count", never "zero votes": a fabricated zero
        // would be worse than a hidden metric.
        val voting = post(voteCount = null).toDomainVoting(
            context = PostVotingContext(
                isQa = true,
                topicOpenForVoting = true,
                readerSignedIn = true,
            ),
            votedDirection = null,
        )

        assertNull(voting)
    }

    @Test
    fun thePostsWindowCannotClaimAPermission() {
        val window = DiscourseTopicPostsResponse(
            id = 9,
            postStream = DiscoursePostStream(posts = listOf(post(voteCount = 4))),
            highestPostNumber = 2,
        ).toDomainWindow("forum", "Forum", "https://f.test")

        // `/t/{id}/posts.json` serializes `TopicViewPostsSerializer`: no `is_post_voting`, no
        // topic gates, no login proof. The count survives; the affordance does not.
        val voting = assertNotNull(window.posts.single().voting)
        assertEquals(4, voting.voteCount)
        assertFalse(voting.canVote)
    }

    @Test
    fun aPostMutationKeepsTheAcceptedDirectionAndTheRereadCount() {
        // `GET /posts/{id}.json` builds no topic view, so it cannot report the reader's
        // direction; the mutation that just succeeded is the only source for it.
        val after = assertNotNull(post(voteCount = 8).toVotingAfterMutation(votedDirection = 1))

        assertEquals(8, after.voteCount)
        assertEquals(1, after.voteDirection)
        assertTrue(after.canVote)

        val withdrawn = assertNotNull(
            post(voteCount = 6).toVotingAfterMutation(votedDirection = null),
        )
        assertEquals(6, withdrawn.voteCount)
        assertNull(withdrawn.voteDirection)
    }

    @Test
    fun aRereadWithoutThePluginCountDoesNotBecomeZeroVotes() {
        // 服务端没有回 `post_voting_vote_count` 时，把 0 当成真实票数会把阅读端里
        // 本来有票的答案刷成 0 票。此时必须返回 null，由调用方失败并回滚。
        assertNull(post(voteCount = null).toVotingAfterMutation(votedDirection = 1))
    }

    @Test
    fun topicVotingFieldsAreMappedSeparatelyFromQa() {
        // A plain topic (not Q&A) on a site with discourse-topic-voting: the topic vote is
        // real even though `is_post_voting` is absent.
        val topic = topic(isQa = null, voteCount = 31, canVote = true, userVoted = true)
            .toDomainWindow("forum", "Forum", "https://forum.test", emptyMap()).topic

        val voting = assertNotNull(topic?.voting)
        assertEquals(false, voting.isQa)
        assertEquals(31L, voting.voteCount)
        assertTrue(voting.canVote)
        assertTrue(voting.userVoted)
    }

    @Test
    fun aTopicWithNeitherPluginReportsNoVotingState() {
        val topic = topic(isQa = null)
            .toDomainWindow("forum", "Forum", "https://forum.test", emptyMap()).topic

        assertNull(topic?.voting)
    }
}
