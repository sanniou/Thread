package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Tieba's read-only poll reaches the reading surface through the real mapping.
 *
 * `hasPoll` is a reading capability; `supportsPollVoting` stays false, so the poll block is
 * results-only. A topic without a poll payload must not grow an empty block.
 */
class TiebaPollPresentationTest {

    private val tiebaWithPolls = PreviewTiebaCapabilities.copy(
        hasPoll = true,
        supportsPollVoting = false,
    )

    @Test
    fun aTiebaTopicPollBecomesAReadOnlyPollBlock() {
        val post = topic(poll = tiebaPoll())
            .toOriginalPost(
                metadata = null,
                capabilities = tiebaWithPolls,
                now = 1_700_000_000_000,
                currentUserId = null,
            )

        val poll = assertNotNull(post.poll)
        assertEquals("tieba:thread:100:poll", poll.name)
        assertEquals("周末去哪", poll.question)
        assertEquals(listOf("爬山", "看电影"), poll.options.map { it.label })
        assertEquals(5L, poll.totalVotes)
        assertEquals(0.6f, poll.options[0].percent, 0.0001f)
        assertEquals(0.4f, poll.options[1].percent, 0.0001f)
        assertTrue(poll.multiSelect)
        assertFalse(poll.closed)
        assertTrue(poll.resultsVisible)

        val dialect = threadDialect(tiebaWithPolls)
        assertTrue(dialect.supportsPoll)
        assertFalse(dialect.supportsPollVoting)
    }

    @Test
    fun aTopicWithoutAPollPayloadHasNoBlock() {
        val post = topic(poll = null).toOriginalPost(
            metadata = null,
            capabilities = tiebaWithPolls,
            now = 1_700_000_000_000,
            currentUserId = null,
        )

        assertNull(post.poll)
    }

    @Test
    fun aSourceWithoutThePollCapabilityDropsThePayload() {
        val post = topic(poll = tiebaPoll()).toOriginalPost(
            metadata = null,
            capabilities = PreviewTiebaCapabilities,
            now = 1_700_000_000_000,
            currentUserId = null,
        )

        assertNull(post.poll)
    }

    @Test
    fun anUnvotedPollShowsResultsButKeepsTheClosedState() {
        val poll = tiebaPoll(isExpired = true).toThreadPoll()

        assertTrue(poll.closed)
        assertFalse(poll.voted)
        assertTrue(poll.votedOptionIds.isEmpty())
        assertTrue(poll.resultsVisible)
    }

    private fun tiebaPoll(isExpired: Boolean = false) = Poll(
        id = "tieba:thread:100:poll",
        title = "周末去哪",
        options = listOf(
            PollOption(id = "11", text = "爬山", votes = 3, percent = 60f),
            PollOption(id = "12", text = "看电影", votes = 2, percent = 40f),
        ),
        totalVotes = 5,
        isMultiSelect = true,
        isExpired = isExpired,
        userVotedOptions = emptyList(),
    )

    private fun topic(poll: Poll?) = Topic(
        id = "100",
        channelId = "42",
        channelName = "测试吧",
        title = "投票帖",
        content = "正文",
        summary = null,
        author = Author(id = "7", name = "作者", sourceName = "tieba"),
        createdAt = Instant.fromEpochSeconds(1_700_000_000),
        commentCount = 1,
        sourceId = "tieba",
        sourceName = "Tieba",
        sourceUrl = "https://tieba.baidu.com/p/100",
        poll = poll,
    )
}
