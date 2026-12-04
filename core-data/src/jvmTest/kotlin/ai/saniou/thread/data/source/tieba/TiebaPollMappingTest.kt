package ai.saniou.thread.data.source.tieba

import com.huanchengfly.tieba.post.api.models.protos.PollInfo
import com.huanchengfly.tieba.post.api.models.protos.PollOption
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tieba poll reading (`thread.poll_info` / `thread.origin_thread_info.poll_info`).
 *
 * The payload shapes come from the official client protos (12.51.7.1):
 * `PollInfo`/`PollOption` field numbers as vendored in `core-data/src/commonMain/proto`,
 * `ThreadInfo.poll_info = 74` and `OriginThreadInfo.poll_info = 21`. The wire test below
 * encodes those tag numbers by hand, so a wrong field number fails instead of silently
 * decoding an empty poll.
 */
class TiebaPollMappingTest {

    private val now = 1_700_000_000L

    @Test
    fun mapsAMultiSelectPollWithRealTotals() {
        val poll = TiebaMapper.mapPollInfoToPoll(
            pollInfo = PollInfo(
                title = "周末去哪",
                is_multi = 1,
                total_num = 3,
                total_poll = 5,
                options = listOf(
                    PollOption(id = 11, num = 3, text = "爬山"),
                    PollOption(id = 12, num = 2, text = "看电影"),
                ),
            ),
            threadId = "500",
            nowEpochSeconds = now,
        )

        assertNotNull(poll)
        assertEquals("tieba:thread:500:poll", poll.id)
        assertEquals("周末去哪", poll.title)
        assertEquals(listOf("11", "12"), poll.options.map { it.id })
        assertEquals(listOf("爬山", "看电影"), poll.options.map { it.text })
        assertEquals(listOf(3L, 2L), poll.options.map { it.votes })
        // Percent is measured against total votes (5), not participants (3).
        assertEquals(60f, poll.options[0].percent)
        assertEquals(40f, poll.options[1].percent)
        assertEquals(5L, poll.totalVotes)
        assertTrue(poll.isMultiSelect)
        assertFalse(poll.isExpired)
        assertTrue(poll.userVotedOptions.isEmpty())
    }

    @Test
    fun mapsASingleSelectPollAndFallsBackToParticipantsWhenNoVoteTotal() {
        val poll = TiebaMapper.mapPollInfoToPoll(
            pollInfo = PollInfo(
                title = "选一个",
                is_multi = 0,
                total_num = 4,
                total_poll = 0,
                options = listOf(
                    PollOption(id = 1, num = 3, text = "A"),
                    PollOption(id = 2, num = 1, text = "B"),
                ),
            ),
            threadId = "501",
            nowEpochSeconds = now,
        )

        assertNotNull(poll)
        assertEquals(4L, poll.totalVotes)
        assertEquals(75f, poll.options[0].percent)
        assertEquals(25f, poll.options[1].percent)
        assertFalse(poll.isMultiSelect)
    }

    @Test
    fun aPollWithoutAnyVotesKeepsZeroPercentInsteadOfFakeProgress() {
        val poll = TiebaMapper.mapPollInfoToPoll(
            pollInfo = PollInfo(
                title = "刚发的投票",
                total_num = 0,
                total_poll = 0,
                options = listOf(
                    PollOption(id = 1, num = 0, text = "A"),
                    PollOption(id = 2, num = 0, text = "B"),
                ),
            ),
            threadId = "502",
            nowEpochSeconds = now,
        )

        assertNotNull(poll)
        assertEquals(0L, poll.totalVotes)
        assertEquals(listOf(0f, 0f), poll.options.map { it.percent })
    }

    @Test
    fun anEndedDeadlineMarksThePollExpiredAndNoDeadlineDoesNot() {
        fun expired(endTime: Int) = TiebaMapper.mapPollInfoToPoll(
            pollInfo = PollInfo(
                title = "截止",
                end_time = endTime,
                options = listOf(PollOption(id = 1, num = 1, text = "A")),
            ),
            threadId = "503",
            nowEpochSeconds = now,
        )?.isExpired

        assertEquals(true, expired((now - 1).toInt()))
        assertEquals(false, expired((now + 60).toInt()))
        // -1 is "no deadline" in the payload; 0 is the protobuf default.
        assertEquals(false, expired(-1))
        assertEquals(false, expired(0))
    }

    @Test
    fun readsTheVotedOptionsFromTheCommaSeparatedPolledValue() {
        val poll = TiebaMapper.mapPollInfoToPoll(
            pollInfo = PollInfo(
                title = "已投",
                is_multi = 1,
                is_polled = 1,
                polled_value = "12, 13",
                total_num = 2,
                total_poll = 2,
                options = listOf(
                    PollOption(id = 11, num = 1, text = "A"),
                    PollOption(id = 12, num = 1, text = "B"),
                    PollOption(id = 13, num = 1, text = "C"),
                ),
            ),
            threadId = "504",
            nowEpochSeconds = now,
        )

        assertNotNull(poll)
        assertEquals(listOf("12", "13"), poll.userVotedOptions)
    }

    @Test
    fun unparsableOrUnknownPolledValuesLeaveNoVotedState() {
        fun voted(raw: String) = TiebaMapper.mapPollInfoToPoll(
            pollInfo = PollInfo(
                title = "已投?",
                is_polled = 1,
                polled_value = raw,
                options = listOf(
                    PollOption(id = 11, num = 1, text = "A"),
                    PollOption(id = 12, num = 1, text = "B"),
                ),
            ),
            threadId = "505",
            nowEpochSeconds = now,
        )?.userVotedOptions

        assertEquals(emptyList(), voted(""))
        assertEquals(emptyList(), voted("garbage"))
        assertEquals(emptyList(), voted("999"))
        // A real encoding mixed with junk keeps only the ids that exist.
        assertEquals(listOf("11"), voted("11,junk,0,-1"))
    }

    @Test
    fun aPayloadWithoutOptionsIsNotAPoll() {
        assertNull(
            TiebaMapper.mapPollInfoToPoll(
                pollInfo = PollInfo(title = "空"),
                threadId = "506",
                nowEpochSeconds = now,
            ),
        )
        assertNull(TiebaMapper.mapPollInfoToPoll(null, "506", now))
    }

    @Test
    fun theTopicPollComesFromTheOriginThreadInfoField21() {
        val response = decodeResponse(
            field(2, field(8, field(141, field(21, pollBytes())))),
        )

        val topic = TiebaMapper.mapPbPageResponseToTopic(response, "promo")

        assertNotNull(topic)
        val poll = assertNotNull(topic.poll)
        assertEquals("tieba:thread:promo:poll", poll.id)
        assertEquals("服务端投票", poll.title)
        assertEquals(listOf("10", "11"), poll.options.map { it.id })
        assertEquals(7L, poll.totalVotes)
    }

    @Test
    fun theTopicPollFallsBackToTheThreadPollInfoField74() {
        val response = decodeResponse(
            field(2, field(8, field(74, pollBytes()))),
        )

        val topic = TiebaMapper.mapPbPageResponseToTopic(response, "promo")

        val poll = assertNotNull(topic?.poll)
        assertEquals("服务端投票", poll.title)
    }

    @Test
    fun aThreadWithoutPollDataHasNoPoll() {
        val response = decodeResponse(field(2, field(8, ByteArray(0))))

        val topic = TiebaMapper.mapPbPageResponseToTopic(response, "plain")

        assertNotNull(topic)
        assertNull(topic.poll)
    }

    private fun pollBytes(): ByteArray = PollInfo.ADAPTER.encode(
        PollInfo(
            title = "服务端投票",
            is_multi = 1,
            total_num = 4,
            total_poll = 7,
            end_time = (now + 3_600).toInt(),
            options = listOf(
                PollOption(id = 10, num = 5, text = "选项一"),
                PollOption(id = 11, num = 2, text = "选项二"),
            ),
        ),
    )

    private fun decodeResponse(bytes: ByteArray): PbPageResponse =
        PbPageResponse.ADAPTER.decode(bytes)

    /** Protobuf length-delimited field, encoded by hand so the tag numbers are the test. */
    private fun field(number: Int, payload: ByteArray): ByteArray =
        varint((number shl 3) or 2) + varint(payload.size) + payload

    private fun varint(value: Int): ByteArray {
        var remaining = value
        val out = ArrayList<Byte>()
        while (true) {
            if (remaining and 0x7f.inv() == 0) {
                out.add(remaining.toByte())
                return out.toByteArray()
            }
            out.add(((remaining and 0x7f) or 0x80).toByte())
            remaining = remaining ushr 7
        }
    }
}
